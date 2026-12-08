package com.puncturepro.data.repository

import androidx.room.withTransaction
import com.puncturepro.core.Dates
import com.puncturepro.core.Ids
import com.puncturepro.data.local.CustomerEntity
import com.puncturepro.data.local.OutboxEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.data.local.ServiceEntity
import com.puncturepro.data.local.SyncState
import com.puncturepro.data.remote.SupabaseClient
import com.puncturepro.data.sync.SyncManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

data class EmployeeInvitation(
    val id: String,
    val email: String,
    val fullName: String?,
    val jobTitle: String?,
    val status: String,
    val createdAt: String?,
    val expiresAt: String?,
)

data class EmployeePermissions(
    val viewReports: Boolean? = null,
    val viewAllSales: Boolean? = null,
    val voidPayment: Boolean? = null,
    val recordExpense: Boolean? = null,
    val manageInventory: Boolean? = null,
    val manageCustomers: Boolean? = null,
    val applyDiscount: Boolean? = null,
    val maxDiscountPercent: Int? = null,
    val viewCosts: Boolean? = null,
)

@Singleton
class CatalogRepository @Inject constructor(
    private val db: ProDatabase,
    private val sync: SyncManager,
    private val api: SupabaseClient,
) {
    suspend fun saveCustomer(customer: CustomerEntity): String {
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER && !profile.canManageCustomers) {
            throw DomainException("You do not have permission to manage customers.")
        }
        if (customer.name.isBlank()) throw DomainException("Customer name is required.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val isNew = customer.id.isBlank()
        val entity = customer.copy(
            id = if (isNew) Ids.new() else customer.id,
            businessId = profile.businessId,
            name = customer.name.trim(),
            phone = customer.phone?.trim()?.ifBlank { null },
            vehicleType = customer.vehicleType?.trim()?.ifBlank { null },
            vehiclePlate = customer.vehiclePlate?.trim()?.ifBlank { null },
            notes = customer.notes?.trim()?.ifBlank { null },
            createdBy = customer.createdBy ?: uid,
            createdAt = customer.createdAt ?: iso,
            updatedAt = iso,
            syncState = SyncState.PENDING,
            syncError = null,
        )
        db.withTransaction {
            db.customerDao().upsert(entity)
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "customer",
                    entityId = entity.id,
                    operation = if (isNew) "create" else "update",
                    payload = buildJsonObject {
                        put("id", entity.id)
                        put("business_id", entity.businessId)
                        put("name", entity.name)
                        put("phone", entity.phone)
                        put("vehicle_type", entity.vehicleType)
                        put("vehicle_plate", entity.vehiclePlate)
                        put("notes", entity.notes)
                        put("created_by", entity.createdBy)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
        return entity.id
    }

    suspend fun saveService(service: ServiceEntity) {
        val profile = requireOwner()
        if (service.name.isBlank()) throw DomainException("Service name is required.")
        if (service.price < 0) throw DomainException("Price cannot be negative.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val isNew = service.id.isBlank()
        val entity = service.copy(
            id = if (isNew) Ids.new() else service.id,
            businessId = profile.businessId,
            name = service.name.trim(),
            createdAt = service.createdAt ?: iso,
            updatedAt = iso,
        )
        db.withTransaction {
            db.serviceDao().upsert(entity)
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "service",
                    entityId = entity.id,
                    operation = if (isNew) "create" else "update",
                    payload = buildJsonObject {
                        put("id", entity.id)
                        put("business_id", entity.businessId)
                        put("name", entity.name)
                        put("category", entity.category)
                        put("price", entity.price)
                        put("active", entity.active)
                        put("sort_order", entity.sortOrder)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    suspend fun updateBusiness(
        name: String,
        phone: String?,
        address: String?,
        currency: String,
        timezone: String,
    ) {
        requireOwner()
        if (name.isBlank()) throw DomainException("Shop name is required.")
        val business = db.businessDao().get() ?: throw DomainException("Shop record is missing.")
        val iso = Dates.toIso(System.currentTimeMillis())
        db.withTransaction {
            db.businessDao().updateProfile(
                business.id, name.trim(), phone?.trim()?.ifBlank { null },
                address?.trim()?.ifBlank { null }, currency.uppercase(), timezone, iso,
            )
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "business",
                    entityId = business.id,
                    operation = "update",
                    payload = buildJsonObject {
                        put("name", name.trim())
                        put("phone", phone?.trim()?.ifBlank { null })
                        put("address", address?.trim()?.ifBlank { null })
                        put("currency", currency.uppercase())
                        put("timezone", timezone)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    suspend fun updateProfileSelf(profile: ProfileEntity) {
        val current = db.profileDao().get(profile.id) ?: throw DomainException("Profile not found.")
        val iso = Dates.toIso(System.currentTimeMillis())
        val updated = current.copy(
            fullName = profile.fullName.trim().ifBlank { current.fullName },
            phone = profile.phone?.trim()?.ifBlank { null },
            jobTitle = profile.jobTitle?.trim()?.ifBlank { null },
            updatedAt = iso,
        )
        db.profileDao().upsert(updated)
        db.outboxDao().insert(
            OutboxEntity(
                entityType = "profile_details",
                entityId = updated.id,
                operation = "update",
                payload = buildJsonObject {
                    put("full_name", updated.fullName)
                    put("phone", updated.phone)
                    put("job_title", updated.jobTitle)
                }.toString(),
            ),
        )
        sync.requestImmediate()
    }

    suspend fun updateNotificationPrefs(profile: ProfileEntity) {
        val iso = Dates.toIso(System.currentTimeMillis())
        db.profileDao().upsert(profile.copy(updatedAt = iso))
        db.outboxDao().insert(
            OutboxEntity(
                entityType = "profile_prefs",
                entityId = profile.id,
                operation = "update",
                payload = buildJsonObject {
                    put("notify_new_sale", profile.notifyNewSale)
                    put("notify_payment", profile.notifyPayment)
                    put("notify_expense", profile.notifyExpense)
                    put("notify_low_stock", profile.notifyLowStock)
                    put("notify_sync_errors", profile.notifySyncErrors)
                }.toString(),
            ),
        )
        sync.requestImmediate()
    }

    suspend fun createEmployee(
        email: String,
        password: String,
        fullName: String,
        phone: String?,
        jobTitle: String?,
        permissions: EmployeePermissions,
    ): String {
        requireOwner()
        if (email.isBlank() || !email.contains('@')) throw DomainException("Enter a valid email address.")
        if (password.length < 8) throw DomainException("Password must be at least 8 characters.")
        if (fullName.isBlank()) throw DomainException("Employee name is required.")
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
            put("full_name", fullName.trim())
            put("phone", phone?.trim()?.ifBlank { null })
            put("job_title", jobTitle?.trim()?.ifBlank { null })
            put("permissions", permissions.toJson())
        }
        val result = api.function("admin-create-employee", body)
            ?: throw DomainException("The employee service did not respond. Is the Edge Function deployed?")
        val message = result.toString()
        sync.requestImmediate()
        return message
    }

    suspend fun createEmployeeInvitation(
        email: String,
        fullName: String,
        phone: String?,
        jobTitle: String?,
        permissions: EmployeePermissions,
    ): String {
        requireOwner()
        val trimmedEmail = email.trim().lowercase()
        if (trimmedEmail.isBlank() || !trimmedEmail.contains('@')) throw DomainException("Enter a valid Google account email.")
        if (fullName.isBlank()) throw DomainException("Employee name is required.")
        val params = buildJsonObject {
            put("p_id", Ids.new())
            put("p_email", trimmedEmail)
            put("p_full_name", fullName.trim())
            put("p_phone", phone?.trim()?.ifBlank { null })
            put("p_job_title", jobTitle?.trim()?.ifBlank { null })
            permissions.viewReports?.let { put("p_can_view_reports", it) }
            permissions.viewAllSales?.let { put("p_can_view_all_sales", it) }
            permissions.voidPayment?.let { put("p_can_void_payment", it) }
            permissions.recordExpense?.let { put("p_can_record_expense", it) }
            permissions.manageInventory?.let { put("p_can_manage_inventory", it) }
            permissions.manageCustomers?.let { put("p_can_manage_customers", it) }
            permissions.applyDiscount?.let { put("p_can_apply_discount", it) }
            permissions.maxDiscountPercent?.let { put("p_max_discount_percent", it) }
            permissions.viewCosts?.let { put("p_can_view_costs", it) }
        }
        val result = api.rpc("create_employee_invitation", params)
            ?: throw DomainException("The server did not create an invitation.")
        val id = result.let { runCatching { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
            ?: throw DomainException("Invitation created, but no invitation code was returned.")
        sync.requestImmediate()
        return id
    }

    suspend fun listEmployeeInvitations(): List<EmployeeInvitation> {
        requireOwner()
        val result = api.rpc("list_employee_invitations") ?: return emptyList()
        return result.jsonArray.mapNotNull { element ->
            runCatching {
                val obj = element.jsonObject
                fun string(name: String): String? = obj[name]?.jsonPrimitive?.contentOrNull
                EmployeeInvitation(
                    id = string("id") ?: return@mapNotNull null,
                    email = string("email") ?: "",
                    fullName = string("full_name"),
                    jobTitle = string("job_title"),
                    status = string("status") ?: "pending",
                    createdAt = string("created_at"),
                    expiresAt = string("expires_at"),
                )
            }.getOrNull()
        }
    }

    suspend fun revokeEmployeeInvitation(invitationId: String) {
        requireOwner()
        api.rpc("revoke_employee_invitation", buildJsonObject { put("p_invitation_id", invitationId) })
        sync.requestImmediate()
    }

    suspend fun updateEmployee(profileId: String, permissions: EmployeePermissions) {
        requireOwner()
        val params = buildJsonObject {
            put("p_profile_id", profileId)
            permissions.viewReports?.let { put("p_can_view_reports", it) }
            permissions.viewAllSales?.let { put("p_can_view_all_sales", it) }
            permissions.voidPayment?.let { put("p_can_void_payment", it) }
            permissions.recordExpense?.let { put("p_can_record_expense", it) }
            permissions.manageInventory?.let { put("p_can_manage_inventory", it) }
            permissions.manageCustomers?.let { put("p_can_manage_customers", it) }
            permissions.applyDiscount?.let { put("p_can_apply_discount", it) }
            permissions.maxDiscountPercent?.let { put("p_max_discount_percent", it) }
            permissions.viewCosts?.let { put("p_can_view_costs", it) }
        }
        api.rpc("admin_update_employee", params)
        sync.requestImmediate()
    }

    suspend fun setEmployeeActive(profileId: String, active: Boolean) {
        requireOwner()
        api.rpc(
            "admin_update_employee",
            buildJsonObject {
                put("p_profile_id", profileId)
                put("p_active", active)
            },
        )
        sync.requestImmediate()
    }

    suspend fun markNotificationRead(notificationId: String) {
        val uid = sync.currentUserId ?: return
        val now = System.currentTimeMillis()
        db.notificationDao().markRead(notificationId, now)
        db.outboxDao().insert(
            OutboxEntity(
                entityType = "notification_read",
                entityId = notificationId,
                operation = "create",
                payload = buildJsonObject {
                    put("notification_id", notificationId)
                    put("profile_id", uid)
                }.toString(),
            ),
        )
        sync.requestImmediate()
    }

    suspend fun markAllNotificationsRead() {
        val uid = sync.currentUserId ?: return
        val now = System.currentTimeMillis()
        val unread = db.notificationDao().unreadIds()
        db.notificationDao().markAllRead(now)
        if (unread.isEmpty()) return
        val rows = kotlinx.serialization.json.buildJsonArray {
            unread.forEach { id ->
                add(buildJsonObject {
                    put("notification_id", id)
                    put("profile_id", uid)
                })
            }
        }
        runCatching {
            api.post(
                "/rest/v1/notification_reads?on_conflict=notification_id,profile_id",
                rows.toString(),
                prefer = "resolution=ignore-duplicates,return=minimal",
            )
        }
    }

    private suspend fun requireOwner(): ProfileEntity {
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER) throw DomainException("Only the owner can change shop settings.")
        return profile
    }
}

private fun EmployeePermissions.toJson(): JsonObject = buildJsonObject {
    viewReports?.let { put("can_view_reports", it) }
    viewAllSales?.let { put("can_view_all_sales", it) }
    voidPayment?.let { put("can_void_payment", it) }
    recordExpense?.let { put("can_record_expense", it) }
    manageInventory?.let { put("can_manage_inventory", it) }
    manageCustomers?.let { put("can_manage_customers", it) }
    applyDiscount?.let { put("can_apply_discount", it) }
    maxDiscountPercent?.let { put("max_discount_percent", it) }
    viewCosts?.let { put("can_view_costs", it) }
}
