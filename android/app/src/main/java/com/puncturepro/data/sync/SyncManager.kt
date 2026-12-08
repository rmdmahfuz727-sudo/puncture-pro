package com.puncturepro.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.puncturepro.core.Dates
import com.puncturepro.data.local.NotificationEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.remote.AuditDto
import com.puncturepro.data.remote.BusinessDto
import com.puncturepro.data.remote.CustomerDto
import com.puncturepro.data.remote.ExpenseDto
import com.puncturepro.data.remote.MovementDto
import com.puncturepro.data.remote.NetworkException
import com.puncturepro.data.remote.NotificationDto
import com.puncturepro.data.remote.PaymentDto
import com.puncturepro.data.remote.ProductDto
import com.puncturepro.data.remote.ProfileDto
import com.puncturepro.data.remote.SaleDto
import com.puncturepro.data.remote.SaleItemDto
import com.puncturepro.data.remote.ServiceDto
import com.puncturepro.data.remote.SupabaseClient
import com.puncturepro.data.remote.SupabaseException
import com.puncturepro.data.repository.AuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class SyncPhase { Idle, Syncing, Offline, Error, NeedsSetup }

data class SyncUiState(
    val phase: SyncPhase = SyncPhase.Idle,
    val message: String? = null,
    val lastSyncedMs: Long? = null,
    val pending: Int = 0,
    val failed: Int = 0,
)

class SyncInterrupted(message: String, val authFailure: Boolean) : Exception(message)

@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: ProDatabase,
    private val api: SupabaseClient,
    private val json: Json,
    private val auth: AuthRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    val currentUserId: String? get() = api.session()?.userId

    fun schedulePeriodic() {
        if (!api.isConfigured) return
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "puncturepro-periodic-sync",
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun requestImmediate() {
        if (!api.isConfigured || !api.hasSession()) return
        scope.launch { runCatching { syncNow() } }
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "puncturepro-now-sync",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    suspend fun syncNow() {
        if (!api.isConfigured) {
            _state.value = SyncUiState(phase = SyncPhase.NeedsSetup, message = "No server configured.")
            return
        }
        if (!api.hasSession()) return
        mutex.withLock {
            _state.value = _state.value.copy(phase = SyncPhase.Syncing, message = null)
            try {
                api.ensureFreshSession()
                pushOutbox()
                pullAll()
                val now = System.currentTimeMillis()
                db.metaDao().put(com.puncturepro.data.local.MetaEntity("last_sync", Dates.toIso(now)))
                runCatching { auth.refreshProfile() }
                refreshCounts(now)
                _state.value = _state.value.copy(
                    phase = SyncPhase.Idle,
                    message = null,
                    lastSyncedMs = now,
                )
            } catch (e: NetworkException) {
                refreshCounts()
                _state.value = _state.value.copy(phase = SyncPhase.Offline, message = "Offline — changes are saved on this device.")
            } catch (e: SyncInterrupted) {
                refreshCounts()
                _state.value = _state.value.copy(
                    phase = if (e.authFailure) SyncPhase.Error else SyncPhase.Offline,
                    message = e.message,
                )
            } catch (e: SupabaseException) {
                refreshCounts()
                _state.value = _state.value.copy(
                    phase = if (e.isAuth) SyncPhase.Error else SyncPhase.Offline,
                    message = e.message,
                )
            } catch (e: Exception) {
                refreshCounts()
                _state.value = _state.value.copy(
                    phase = SyncPhase.Error,
                    message = e.message ?: "Sync failed. Pull to refresh to retry.",
                )
            }
        }
    }

    private suspend fun refreshCounts(lastSynced: Long? = null) {
        val pending = db.outboxDao().totalPending()
        val failed = db.outboxDao().failedCount()
        _state.value = _state.value.copy(
            pending = pending,
            failed = failed,
            lastSyncedMs = lastSynced ?: _state.value.lastSyncedMs,
        )
    }

    /** Wipe the local cache and re-download everything from the cloud. */
    suspend fun restoreFromCloud() {
        if (!api.isConfigured || !api.hasSession()) return
        val businessId = db.businessDao().get()?.id ?: return
        mutex.withLock {
            _state.value = _state.value.copy(phase = SyncPhase.Syncing, message = null)
            try {
                db.clearAllTables()
                pullAll(businessId)
                val now = System.currentTimeMillis()
                _state.value = _state.value.copy(phase = SyncPhase.Idle, lastSyncedMs = now)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    phase = SyncPhase.Error,
                    message = e.message ?: "Restore failed.",
                )
            }
        }
    }

    // --------------------------------------------------------------- outbox
    private suspend fun pushOutbox() {
        val now = System.currentTimeMillis()
        val batch = db.outboxDao().nextBatch(now)
        for (item in batch) {
            try {
                dispatch(item.entityType, item.operation, item.payload)
                db.outboxDao().delete(item.id)
            } catch (e: NetworkException) {
                db.outboxDao().markFailure(
                    item.id, "pending", e.message, System.currentTimeMillis() + 30_000,
                )
                throw e
            } catch (e: SupabaseException) {
                if (e.isAuth) {
                    db.outboxDao().markFailure(
                        item.id, "pending", e.message, System.currentTimeMillis() + 60_000,
                    )
                    throw SyncInterrupted(e.message, authFailure = true)
                }
                if (e.status in 400..499) {
                    db.outboxDao().markFailure(
                        item.id, "failed", e.message, Long.MAX_VALUE / 4,
                    )
                } else {
                    db.outboxDao().markFailure(
                        item.id, "pending", e.message, System.currentTimeMillis() + 5 * 60_000,
                    )
                }
            } catch (e: Exception) {
                db.outboxDao().markFailure(
                    item.id, "pending", e.message, System.currentTimeMillis() + 60_000,
                )
            }
        }
    }

    private suspend fun dispatch(type: String, operation: String, payload: String) {
        val body = json.parseToJsonElement(payload).jsonObject
        when (type) {
            "sale" -> {
                if (operation == "void") {
                    api.rpc("void_sale", body)
                    return
                }
                val result = api.rpc("create_sale", body)?.jsonObject ?: return
                val saleId = body["p_id"]?.jsonPrimitive?.contentOrNull ?: return
                val receipt = result["receipt_no"]?.jsonPrimitive?.contentOrNull
                val updated = result["updated_at"]?.jsonPrimitive?.contentOrNull
                db.salesDao().markReceipt(saleId, receipt, updated ?: Dates.toIso(System.currentTimeMillis()))
                // Server generated the line ids; they arrive with the next pull.
                db.salesDao().deleteItems(saleId)
            }
            "payment" -> {
                if (operation == "void") {
                    api.rpc("void_payment", body)
                } else {
                    api.rpc("record_payment", body)
                    body["p_id"]?.jsonPrimitive?.contentOrNull?.let {
                        db.salesDao().markPaymentSynced(it)
                    }
                }
            }
            "expense" -> {
                if (operation == "void") {
                    api.rpc("void_expense", body)
                } else {
                    api.rpc("create_expense", body)
                    body["p_id"]?.jsonPrimitive?.contentOrNull?.let {
                        db.expenseDao().setSync(it, "synced", null)
                    }
                }
            }
            "stock" -> {
                if (operation == "purchase") api.rpc("purchase_stock", body)
                else api.rpc("adjust_stock", body)
            }
            "customer" -> {
                if (operation == "create") {
                    api.post(
                        "/rest/v1/customers",
                        payload,
                        prefer = "return=minimal",
                    )
                } else {
                    val id = body["id"]?.jsonPrimitive?.contentOrNull ?: return
                    val update = kotlinx.serialization.json.buildJsonObject {
                        listOf("name", "phone", "vehicle_type", "vehicle_plate", "notes").forEach { key ->
                            body[key]?.let { put(key, it) }
                        }
                    }
                    api.patch("/rest/v1/customers?id=eq.$id", update.toString(), prefer = "return=minimal")
                }
                body["id"]?.jsonPrimitive?.contentOrNull?.let {
                    db.customerDao().setSync(it, "synced", null)
                }
            }
            "product" -> {
                val id = body["id"]?.jsonPrimitive?.contentOrNull ?: return
                if (operation == "create") {
                    api.post("/rest/v1/products", payload, prefer = "return=minimal")
                } else {
                    val update = kotlinx.serialization.json.buildJsonObject {
                        listOf(
                            "name", "sku", "category", "unit", "cost_price", "sell_price",
                            "low_stock_threshold", "supplier", "active",
                        ).forEach { key -> body[key]?.let { put(key, it) } }
                    }
                    api.patch("/rest/v1/products?id=eq.$id", update.toString(), prefer = "return=minimal")
                }
            }
            "service" -> {
                val id = body["id"]?.jsonPrimitive?.contentOrNull ?: return
                if (operation == "create") {
                    api.post("/rest/v1/services", payload, prefer = "return=minimal")
                } else {
                    val update = kotlinx.serialization.json.buildJsonObject {
                        listOf("name", "category", "price", "active", "sort_order").forEach { key ->
                            body[key]?.let { put(key, it) }
                        }
                    }
                    api.patch("/rest/v1/services?id=eq.$id", update.toString(), prefer = "return=minimal")
                }
            }
            "business" -> {
                val id = body["id"]?.jsonPrimitive?.contentOrNull
                    ?: db.businessDao().get()?.id ?: return
                val update = kotlinx.serialization.json.buildJsonObject {
                    listOf("name", "phone", "address", "currency", "timezone").forEach { key ->
                        body[key]?.let { put(key, it) }
                    }
                }
                api.patch("/rest/v1/businesses?id=eq.$id", update.toString(), prefer = "return=minimal")
            }
            "profile_details" -> {
                val id = api.session()?.userId ?: return
                api.patch("/rest/v1/profiles?id=eq.$id", payload, prefer = "return=minimal")
            }
            "profile_prefs" -> {
                val id = body["id"]?.jsonPrimitive?.contentOrNull
                    ?: api.session()?.userId ?: return
                api.patch("/rest/v1/profiles?id=eq.$id", payload, prefer = "return=minimal")
            }
            "notification_read" -> {
                val id = body["notification_id"]?.jsonPrimitive?.contentOrNull ?: return
                api.post(
                    "/rest/v1/notification_reads?on_conflict=notification_id,profile_id",
                    """[{"notification_id":"$id","profile_id":"${api.session()?.userId}"}]""",
                    prefer = "resolution=ignore-duplicates,return=minimal",
                )
            }
            else -> Unit
        }
    }

    // ----------------------------------------------------------------- pull
    private suspend fun pullAll() {
        val businessId = db.businessDao().get()?.id ?: return
        pullAll(businessId)
    }

    private suspend fun pullAll(businessId: String) {
        pullBusiness(businessId)
        pullProfiles()
        pullServices()
        pullProducts()
        pullCustomers()
        pullSales()
        pullPayments()
        pullExpenses()
        pullMovements()
        pullNotifications()
        pullAudit()
    }

    private suspend fun pullBusiness(businessId: String) {
        val arr = api.get("/rest/v1/businesses?select=*&id=eq.$businessId").jsonArray
        arr.firstOrNull()?.let {
            val dto = json.decodeFromJsonElement(BusinessDto.serializer(), it.jsonObject)
            db.businessDao().upsert(dto.toEntity())
        }
    }

    private suspend fun pullProfiles() {
        paged<ProfileDto>("/rest/v1/profiles?select=*&order=created_at.asc", ProfileDto.serializer()) { page ->
            db.profileDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullServices() {
        paged<ServiceDto>("/rest/v1/services?select=*&order=sort_order.asc", ServiceDto.serializer()) { page ->
            db.serviceDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullProducts() {
        paged<ProductDto>("/rest/v1/products?select=*&order=created_at.asc", ProductDto.serializer()) { page ->
            db.productDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullCustomers() {
        paged<CustomerDto>("/rest/v1/customers?select=*&order=created_at.asc", CustomerDto.serializer()) { page ->
            db.customerDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullSales() {
        paged<SaleDto>("/rest/v1/sales?select=*&order=created_at.asc", SaleDto.serializer(), maxPages = 4) { page ->
            db.salesDao().upsertAll(page.map { it.toEntity() })
        }
        paged<SaleItemDto>("/rest/v1/sale_items?select=*&order=created_at.asc", SaleItemDto.serializer(), maxPages = 8) { page ->
            db.salesDao().upsertItems(page.map { it.toEntity() })
        }
    }

    private suspend fun pullPayments() {
        paged<PaymentDto>("/rest/v1/payments?select=*&order=created_at.asc", PaymentDto.serializer(), maxPages = 4) { page ->
            db.salesDao().upsertPayments(page.map { it.toEntity() })
        }
    }

    private suspend fun pullExpenses() {
        paged<ExpenseDto>("/rest/v1/expenses?select=*&order=created_at.asc", ExpenseDto.serializer(), maxPages = 4) { page ->
            db.expenseDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullMovements() {
        paged<MovementDto>("/rest/v1/inventory_movements?select=*&order=created_at.asc", MovementDto.serializer(), maxPages = 4) { page ->
            db.movementDao().upsertAll(page.map { it.toEntity() })
        }
    }

    private suspend fun pullNotifications() {
        val arr = api.get("/rest/v1/notifications?select=*&order=created_at.desc&limit=200").jsonArray
        val read = db.notificationDao().readIds().toSet()
        val rows = arr.mapNotNull { element ->
            val dto = json.decodeFromJsonElement(NotificationDto.serializer(), element.jsonObject)
            dto.toEntity(readAtMs = if (dto.id in read) 1L else null)
        }
        if (rows.isNotEmpty()) db.notificationDao().upsertAll(rows)
    }

    private suspend fun pullAudit() {
        val arr = runCatching {
            api.get("/rest/v1/audit_logs?select=*&order=created_at.desc&limit=200").jsonArray
        }.getOrNull() ?: return
        val rows = arr.mapNotNull { element ->
            runCatching {
                json.decodeFromJsonElement(AuditDto.serializer(), element.jsonObject).toEntity()
            }.getOrNull()
        }
        if (rows.isNotEmpty()) db.auditDao().upsertAll(rows)
    }

    private suspend fun <T> paged(
        basePath: String,
        deserializer: KSerializer<T>,
        pageSize: Int = 500,
        maxPages: Int = 4,
        handle: suspend (List<T>) -> Unit,
    ) {
        var offset = 0
        repeat(maxPages) {
            val separator = if (basePath.contains('?')) '&' else '?'
            val arr: JsonArray = api.get("$basePath${separator}limit=$pageSize&offset=$offset").jsonArray
            if (arr.isEmpty()) return
            val page = arr.map { json.decodeFromJsonElement(deserializer, it.jsonObject) }
            handle(page)
            if (page.size < pageSize) return
            offset += pageSize
        }
    }
}
