package com.puncturepro.data.repository

import androidx.room.withTransaction
import com.puncturepro.core.Dates
import com.puncturepro.core.Ids
import com.puncturepro.data.local.ExpenseEntity
import com.puncturepro.data.local.InventoryMovementEntity
import com.puncturepro.data.local.OutboxEntity
import com.puncturepro.data.local.ProductEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.Roles
import com.puncturepro.data.local.SyncState
import com.puncturepro.data.sync.SyncManager
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InventoryRepository @Inject constructor(
    private val db: ProDatabase,
    private val sync: SyncManager,
) {
    suspend fun saveProduct(product: ProductEntity, isNew: Boolean) {
        val profile = requireInventoryPermission()
        if (product.name.isBlank()) throw DomainException("Give the product a name.")
        if (product.sellPrice < 0 || product.costPrice < 0) throw DomainException("Prices cannot be negative.")
        if (product.stockQty < 0) throw DomainException("Stock cannot be negative.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val entity = product.copy(
            businessId = profile.businessId,
            name = product.name.trim(),
            sku = product.sku?.trim()?.ifBlank { null },
            supplier = product.supplier?.trim()?.ifBlank { null },
            updatedAt = iso,
            createdAt = product.createdAt ?: iso,
        )
        db.withTransaction {
            db.productDao().upsert(entity)
            val payload = buildJsonObject {
                put("id", entity.id)
                put("business_id", entity.businessId)
                put("name", entity.name)
                put("sku", entity.sku)
                put("category", entity.category)
                put("unit", entity.unit)
                put("cost_price", entity.costPrice)
                put("sell_price", entity.sellPrice)
                put("low_stock_threshold", entity.lowStockThreshold)
                put("supplier", entity.supplier)
                put("active", entity.active)
                if (isNew) put("stock_qty", entity.stockQty)
            }
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "product",
                    entityId = entity.id,
                    operation = if (isNew) "create" else "update",
                    payload = payload.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    suspend fun purchaseStock(
        productId: String,
        qty: Int,
        unitCost: Long,
        supplier: String? = null,
        note: String? = null,
    ): String {
        val profile = requireInventoryPermission()
        if (qty <= 0) throw DomainException("Quantity must be greater than zero.")
        if (unitCost < 0) throw DomainException("Unit cost cannot be negative.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val id = Ids.new()
        db.withTransaction {
            val product = db.productDao().get(productId) ?: throw DomainException("Product not found.")
            val newStock = product.stockQty + qty
            // Integer weighted-average with half-up rounding — no floating-point money.
            val numerator = product.stockQty.toLong() * product.costPrice + qty.toLong() * unitCost
            val denominator = newStock.toLong()
            val newCost = (numerator * 2 + denominator) / (denominator * 2)
            db.productDao().upsert(
                product.copy(
                    stockQty = newStock,
                    costPrice = newCost,
                    supplier = supplier?.trim()?.ifBlank { null } ?: product.supplier,
                    updatedAt = iso,
                ),
            )
            db.movementDao().upsertAll(
                listOf(
                    InventoryMovementEntity(
                        id = Ids.new(),
                        businessId = profile.businessId,
                        productId = productId,
                        kind = "purchase",
                        qtyDelta = qty,
                        unitCost = unitCost,
                        referenceId = id,
                        note = note,
                        employeeId = profile.id,
                        createdAt = iso,
                        createdAtMs = now,
                    ),
                ),
            )
            db.expenseDao().insert(
                ExpenseEntity(
                    id = id,
                    businessId = profile.businessId,
                    category = "inventory_purchase",
                    amount = qty.toLong() * unitCost,
                    description = "Stock purchase: ${product.name} ×$qty",
                    method = "cash",
                    expenseDate = Dates.isoDay(Dates.day(now)),
                    capitalized = true,
                    employeeId = profile.id,
                    createdAt = iso,
                    updatedAt = iso,
                    expenseDateMs = now,
                    createdAtMs = now,
                    syncState = SyncState.PENDING,
                ),
            )
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "stock",
                    entityId = id,
                    operation = "purchase",
                    payload = buildJsonObject {
                        put("p_id", id)
                        put("p_product_id", productId)
                        put("p_qty", qty)
                        put("p_unit_cost", unitCost)
                        put("p_supplier", supplier)
                        put("p_note", note)
                        put("p_created_at", iso)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
        return id
    }

    suspend fun adjustStock(productId: String, delta: Int, reason: String) {
        if (delta == 0) throw DomainException("Enter a stock change other than zero.")
        requireInventoryPermission()
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val id = Ids.new()
        db.withTransaction {
            val product = db.productDao().get(productId) ?: throw DomainException("Product not found.")
            if (product.stockQty + delta < 0) throw DomainException("Stock cannot go below zero.")
            db.productDao().addStock(productId, delta)
            db.movementDao().upsertAll(
                listOf(
                    InventoryMovementEntity(
                        id = Ids.new(),
                        businessId = product.businessId,
                        productId = productId,
                        kind = "adjustment",
                        qtyDelta = delta,
                        unitCost = product.costPrice,
                        referenceId = id,
                        note = reason.trim(),
                        employeeId = sync.currentUserId,
                        createdAt = iso,
                        createdAtMs = now,
                    ),
                ),
            )
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "stock",
                    entityId = id,
                    operation = "adjust",
                    payload = buildJsonObject {
                        put("p_id", id)
                        put("p_product_id", productId)
                        put("p_qty_delta", delta)
                        put("p_reason", reason.trim())
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    private suspend fun requireInventoryPermission(): com.puncturepro.data.local.ProfileEntity {
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER && !profile.canManageInventory) {
            throw DomainException("You do not have permission to manage inventory.")
        }
        return profile
    }
}
