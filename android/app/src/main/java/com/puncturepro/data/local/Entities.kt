package com.puncturepro.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object SyncState {
    const val SYNCED = "synced"
    const val PENDING = "pending"
    const val FAILED = "failed"
}

object Roles {
    const val OWNER = "owner"
    const val EMPLOYEE = "employee"
}

object SaleStatus {
    const val PAID = "paid"
    const val PARTIAL = "partial"
    const val UNPAID = "unpaid"
    const val VOID = "void"
}

object Methods {
    val all = listOf("cash", "card", "digital", "bank_transfer", "other")
    fun label(method: String?): String = when (method) {
        "cash" -> "Cash"
        "card" -> "Card"
        "digital" -> "Digital"
        "bank_transfer" -> "Bank transfer"
        "other" -> "Other"
        else -> "Unspecified"
    }
}

object ExpenseCategories {
    val all = listOf("rent", "electricity", "water", "salaries", "equipment", "repairs", "inventory_purchase", "other")
    fun label(category: String?): String = when (category) {
        "rent" -> "Shop rent"
        "electricity" -> "Electricity"
        "water" -> "Water"
        "salaries" -> "Salaries"
        "equipment" -> "Equipment"
        "repairs" -> "Repairs"
        "inventory_purchase" -> "Stock purchase"
        "other" -> "Other"
        else -> "Other"
    }
}

@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey val id: String,
    val name: String,
    val currency: String = "QAR",
    val timezone: String = "Asia/Qatar",
    val phone: String? = null,
    val address: String? = null,
    val receiptPrefix: String = "INV",
    val receiptSeq: Long = 0,
    val ownerId: String,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Entity(tableName = "profiles", indices = [Index("businessId")])
data class ProfileEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val fullName: String,
    val role: String,
    val active: Boolean = true,
    val phone: String? = null,
    val jobTitle: String? = null,
    val canViewReports: Boolean = false,
    val canViewAllSales: Boolean = true,
    val canVoidPayment: Boolean = false,
    val canRecordExpense: Boolean = true,
    val canManageInventory: Boolean = false,
    val canManageCustomers: Boolean = true,
    val canApplyDiscount: Boolean = false,
    val maxDiscountPercent: Int = 0,
    val canViewCosts: Boolean = false,
    val notifyNewSale: Boolean = true,
    val notifyPayment: Boolean = true,
    val notifyExpense: Boolean = true,
    val notifyLowStock: Boolean = true,
    val notifySyncErrors: Boolean = true,
    val createdAt: String? = null,
    val updatedAt: String? = null,
) {
    val isOwner: Boolean get() = role == Roles.OWNER
}

@Entity(tableName = "services", indices = [Index("businessId")])
data class ServiceEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val category: String = "repair",
    val price: Long = 0,
    val active: Boolean = true,
    val sortOrder: Int = 100,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Entity(tableName = "products", indices = [Index("businessId"), Index(value = ["businessId", "stockQty"])])
data class ProductEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val sku: String? = null,
    val category: String = "tyres",
    val unit: String = "pcs",
    val costPrice: Long = 0,
    val sellPrice: Long = 0,
    val stockQty: Int = 0,
    val lowStockThreshold: Int = 5,
    val supplier: String? = null,
    val active: Boolean = true,
    val createdAt: String? = null,
    val updatedAt: String? = null,
) {
    val isLowStock: Boolean get() = stockQty <= lowStockThreshold
}

@Entity(tableName = "customers", indices = [Index("businessId"), Index(value = ["businessId", "phone"])])
data class CustomerEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val phone: String? = null,
    val vehicleType: String? = null,
    val vehiclePlate: String? = null,
    val notes: String? = null,
    val createdBy: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val syncState: String = SyncState.SYNCED,
    val syncError: String? = null,
)

@Entity(
    tableName = "sales",
    indices = [
        Index(value = ["businessId", "createdAtMs"]),
        Index("customerId"),
        Index("employeeId"),
        Index(value = ["businessId", "balance"]),
    ],
)
data class SaleEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val receiptNo: String? = null,
    val customerId: String? = null,
    val customerName: String? = null,
    val vehicleType: String? = null,
    val subtotal: Long = 0,
    val discount: Long = 0,
    val total: Long = 0,
    val costTotal: Long = 0,
    val amountPaid: Long = 0,
    val balance: Long = 0,
    val status: String = SaleStatus.UNPAID,
    val paymentMethod: String? = "cash",
    val employeeId: String? = null,
    val note: String? = null,
    val voidedAt: String? = null,
    val voidedBy: String? = null,
    val voidReason: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val createdAtMs: Long = 0,
    val syncState: String = SyncState.SYNCED,
    val syncError: String? = null,
) {
    val isVoid: Boolean get() = status == SaleStatus.VOID || voidedAt != null
    val displayNo: String get() = receiptNo ?: "TMP-${id.take(6).uppercase()}"
}

@Entity(tableName = "sale_items", indices = [Index("saleId"), Index("businessId"), Index("itemId")])
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val businessId: String,
    val kind: String,
    val itemId: String? = null,
    val name: String,
    val qty: Int,
    val unitPrice: Long,
    val unitCost: Long = 0,
    val discount: Long = 0,
    val lineTotal: Long,
    val createdAt: String? = null,
    val createdAtMs: Long = 0,
)

@Entity(
    tableName = "payments",
    indices = [Index("saleId"), Index(value = ["businessId", "createdAtMs"]), Index("customerId")],
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val saleId: String,
    val customerId: String? = null,
    val amount: Long,
    val method: String = "cash",
    val reference: String? = null,
    val note: String? = null,
    val employeeId: String? = null,
    val voided: Boolean = false,
    val voidedBy: String? = null,
    val voidedAt: String? = null,
    val voidReason: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val createdAtMs: Long = 0,
    val syncState: String = SyncState.SYNCED,
    val syncError: String? = null,
) {
    val isVoid: Boolean get() = voided
}

@Entity(tableName = "expenses", indices = [Index(value = ["businessId", "expenseDateMs"]), Index("employeeId")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val category: String,
    val amount: Long,
    val description: String = "",
    val method: String = "cash",
    val expenseDate: String? = null,
    val capitalized: Boolean = false,
    val employeeId: String? = null,
    val voided: Boolean = false,
    val voidedBy: String? = null,
    val voidedAt: String? = null,
    val voidReason: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val expenseDateMs: Long = 0,
    val createdAtMs: Long = 0,
    val syncState: String = SyncState.SYNCED,
    val syncError: String? = null,
)

@Entity(tableName = "inventory_movements", indices = [Index("productId"), Index(value = ["businessId", "createdAtMs"])])
data class InventoryMovementEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val productId: String,
    val kind: String,
    val qtyDelta: Int,
    val unitCost: Long = 0,
    val referenceId: String? = null,
    val note: String? = null,
    val employeeId: String? = null,
    val createdAt: String? = null,
    val createdAtMs: Long = 0,
)

@Entity(tableName = "audit_logs", indices = [Index(value = ["businessId", "createdAtMs"])])
data class AuditLogEntity(
    @PrimaryKey val id: Long,
    val businessId: String,
    val actorId: String? = null,
    val actorName: String? = null,
    val action: String,
    val entity: String,
    val entityId: String? = null,
    val summary: String? = null,
    val beforeData: String? = null,
    val afterData: String? = null,
    val createdAt: String? = null,
    val createdAtMs: Long = 0,
)

@Entity(tableName = "notifications", indices = [Index(value = ["businessId", "createdAtMs"])])
data class NotificationEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val audience: String = "owner",
    val type: String,
    val title: String,
    val body: String = "",
    val entityType: String? = null,
    val entityId: String? = null,
    val amount: Long? = null,
    val createdAt: String? = null,
    val createdAtMs: Long = 0,
    val readAtMs: Long? = null,
)

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payload: String,
    val attempts: Int = 0,
    val lastError: String? = null,
    val status: String = "pending",
    val createdAtMs: Long = System.currentTimeMillis(),
    val nextAttemptMs: Long = 0,
)

@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String?,
)
