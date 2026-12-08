package com.puncturepro.data.remote

import com.puncturepro.core.Dates
import com.puncturepro.data.local.AuditLogEntity
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.CustomerEntity
import com.puncturepro.data.local.ExpenseEntity
import com.puncturepro.data.local.InventoryMovementEntity
import com.puncturepro.data.local.NotificationEntity
import com.puncturepro.data.local.PaymentEntity
import com.puncturepro.data.local.ProductEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.SaleEntity
import com.puncturepro.data.local.SaleItemEntity
import com.puncturepro.data.local.ServiceEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BusinessDto(
    val id: String,
    val name: String,
    val currency: String = "QAR",
    val timezone: String = "Asia/Qatar",
    val phone: String? = null,
    val address: String? = null,
    @SerialName("receipt_prefix") val receiptPrefix: String = "INV",
    @SerialName("receipt_seq") val receiptSeq: Long = 0,
    @SerialName("owner_id") val ownerId: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = BusinessEntity(
        id, name, currency, timezone, phone, address, receiptPrefix, receiptSeq, ownerId, createdAt, updatedAt
    )
}

@Serializable
data class ProfileDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    @SerialName("full_name") val fullName: String,
    val role: String,
    val active: Boolean = true,
    val phone: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("can_view_reports") val canViewReports: Boolean = false,
    @SerialName("can_view_all_sales") val canViewAllSales: Boolean = true,
    @SerialName("can_void_payment") val canVoidPayment: Boolean = false,
    @SerialName("can_record_expense") val canRecordExpense: Boolean = true,
    @SerialName("can_manage_inventory") val canManageInventory: Boolean = false,
    @SerialName("can_manage_customers") val canManageCustomers: Boolean = true,
    @SerialName("can_apply_discount") val canApplyDiscount: Boolean = false,
    @SerialName("max_discount_percent") val maxDiscountPercent: Int = 0,
    @SerialName("can_view_costs") val canViewCosts: Boolean = false,
    @SerialName("notify_new_sale") val notifyNewSale: Boolean = true,
    @SerialName("notify_payment") val notifyPayment: Boolean = true,
    @SerialName("notify_expense") val notifyExpense: Boolean = true,
    @SerialName("notify_low_stock") val notifyLowStock: Boolean = true,
    @SerialName("notify_sync_errors") val notifySyncErrors: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = ProfileEntity(
        id, businessId, fullName, role, active, phone, jobTitle,
        canViewReports, canViewAllSales, canVoidPayment, canRecordExpense, canManageInventory,
        canManageCustomers, canApplyDiscount, maxDiscountPercent, canViewCosts,
        notifyNewSale, notifyPayment, notifyExpense, notifyLowStock, notifySyncErrors,
        createdAt, updatedAt
    )
}

@Serializable
data class ServiceDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    val name: String,
    val category: String = "repair",
    val price: Long = 0,
    val active: Boolean = true,
    @SerialName("sort_order") val sortOrder: Int = 100,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = ServiceEntity(id, businessId, name, category, price, active, sortOrder, createdAt, updatedAt)
}

@Serializable
data class ProductDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    val name: String,
    val sku: String? = null,
    val category: String = "tyres",
    val unit: String = "pcs",
    @SerialName("cost_price") val costPrice: Long = 0,
    @SerialName("sell_price") val sellPrice: Long = 0,
    @SerialName("stock_qty") val stockQty: Int = 0,
    @SerialName("low_stock_threshold") val lowStockThreshold: Int = 5,
    val supplier: String? = null,
    val active: Boolean = true,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = ProductEntity(
        id, businessId, name, sku, category, unit, costPrice, sellPrice, stockQty,
        lowStockThreshold, supplier, active, createdAt, updatedAt
    )
}

@Serializable
data class CustomerDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    val name: String,
    val phone: String? = null,
    @SerialName("vehicle_type") val vehicleType: String? = null,
    @SerialName("vehicle_plate") val vehiclePlate: String? = null,
    val notes: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = CustomerEntity(
        id, businessId, name, phone, vehicleType, vehiclePlate, notes, createdBy, createdAt, updatedAt
    )
}

@Serializable
data class SaleDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    @SerialName("receipt_no") val receiptNo: String? = null,
    @SerialName("customer_id") val customerId: String? = null,
    @SerialName("customer_name") val customerName: String? = null,
    @SerialName("vehicle_type") val vehicleType: String? = null,
    val subtotal: Long = 0,
    val discount: Long = 0,
    val total: Long = 0,
    @SerialName("cost_total") val costTotal: Long = 0,
    @SerialName("amount_paid") val amountPaid: Long = 0,
    val balance: Long = 0,
    val status: String = "unpaid",
    @SerialName("payment_method") val paymentMethod: String? = "cash",
    @SerialName("employee_id") val employeeId: String? = null,
    val note: String? = null,
    @SerialName("voided_at") val voidedAt: String? = null,
    @SerialName("voided_by") val voidedBy: String? = null,
    @SerialName("void_reason") val voidReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = SaleEntity(
        id, businessId, receiptNo, customerId, customerName, vehicleType, subtotal, discount, total,
        costTotal, amountPaid, balance, status, paymentMethod, employeeId, note, voidedAt, voidedBy,
        voidReason, createdAt, updatedAt, createdAtMs = Dates.parseIso(createdAt) ?: 0L
    )
}

@Serializable
data class SaleItemDto(
    val id: String,
    @SerialName("sale_id") val saleId: String,
    @SerialName("business_id") val businessId: String,
    val kind: String,
    @SerialName("item_id") val itemId: String? = null,
    val name: String,
    val qty: Int,
    @SerialName("unit_price") val unitPrice: Long,
    @SerialName("unit_cost") val unitCost: Long = 0,
    val discount: Long = 0,
    @SerialName("line_total") val lineTotal: Long,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toEntity() = SaleItemEntity(
        id, saleId, businessId, kind, itemId, name, qty, unitPrice, unitCost, discount, lineTotal,
        createdAt, Dates.parseIso(createdAt) ?: 0L
    )
}

@Serializable
data class PaymentDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    @SerialName("sale_id") val saleId: String,
    @SerialName("customer_id") val customerId: String? = null,
    val amount: Long,
    val method: String = "cash",
    val reference: String? = null,
    val note: String? = null,
    @SerialName("employee_id") val employeeId: String? = null,
    val voided: Boolean = false,
    @SerialName("voided_by") val voidedBy: String? = null,
    @SerialName("voided_at") val voidedAt: String? = null,
    @SerialName("void_reason") val voidReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity() = PaymentEntity(
        id, businessId, saleId, customerId, amount, method, reference, note, employeeId, voided,
        voidedBy, voidedAt, voidReason, createdAt, updatedAt, Dates.parseIso(createdAt) ?: 0L
    )
}

@Serializable
data class ExpenseDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    val category: String,
    val amount: Long,
    val description: String = "",
    val method: String = "cash",
    @SerialName("expense_date") val expenseDate: String? = null,
    val capitalized: Boolean = false,
    @SerialName("employee_id") val employeeId: String? = null,
    val voided: Boolean = false,
    @SerialName("voided_by") val voidedBy: String? = null,
    @SerialName("voided_at") val voidedAt: String? = null,
    @SerialName("void_reason") val voidReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    fun toEntity(): ExpenseEntity {
        val dateMs = Dates.parseDay(expenseDate ?: "")?.let { Dates.startOfDay(it) } ?: 0L
        return ExpenseEntity(
            id, businessId, category, amount, description, method, expenseDate, capitalized, employeeId,
            voided, voidedBy, voidedAt, voidReason, createdAt, updatedAt, dateMs,
            Dates.parseIso(createdAt) ?: 0L
        )
    }
}

@Serializable
data class MovementDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    @SerialName("product_id") val productId: String,
    val kind: String,
    @SerialName("qty_delta") val qtyDelta: Int,
    @SerialName("unit_cost") val unitCost: Long = 0,
    @SerialName("reference_id") val referenceId: String? = null,
    val note: String? = null,
    @SerialName("employee_id") val employeeId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toEntity() = InventoryMovementEntity(
        id, businessId, productId, kind, qtyDelta, unitCost, referenceId, note, employeeId,
        createdAt, Dates.parseIso(createdAt) ?: 0L
    )
}

@Serializable
data class AuditDto(
    val id: Long,
    @SerialName("business_id") val businessId: String,
    @SerialName("actor_id") val actorId: String? = null,
    @SerialName("actor_name") val actorName: String? = null,
    val action: String,
    val entity: String,
    @SerialName("entity_id") val entityId: String? = null,
    val summary: String? = null,
    @SerialName("before_data") val beforeData: String? = null,
    @SerialName("after_data") val afterData: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toEntity() = AuditLogEntity(
        id, businessId, actorId, actorName, action, entity, entityId, summary, beforeData, afterData,
        createdAt, Dates.parseIso(createdAt) ?: 0L
    )
}

@Serializable
data class NotificationDto(
    val id: String,
    @SerialName("business_id") val businessId: String,
    val audience: String = "owner",
    val type: String,
    val title: String,
    val body: String = "",
    @SerialName("entity_type") val entityType: String? = null,
    @SerialName("entity_id") val entityId: String? = null,
    val amount: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
) {
    fun toEntity(readAtMs: Long? = null) = NotificationEntity(
        id, businessId, audience, type, title, body, entityType, entityId, amount, createdAt,
        Dates.parseIso(createdAt) ?: 0L, readAtMs
    )
}

@Serializable
data class NotificationReadDto(
    @SerialName("notification_id") val notificationId: String,
    @SerialName("profile_id") val profileId: String,
    @SerialName("read_at") val readAt: String? = null,
)

@Serializable
data class AuthUserDto(
    val id: String,
    val email: String? = null,
)

@Serializable
data class AuthSessionDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: AuthUserDto,
)

@Serializable
data class SignUpResponseDto(
    val id: String? = null,
    val email: String? = null,
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: AuthUserDto? = null,
)

@Serializable
data class RealtimeConfigDto(
    val schema: String,
    val table: String,
    val event: String = "*",
)

fun String?.orEmptyIfNull(): String = this ?: ""
