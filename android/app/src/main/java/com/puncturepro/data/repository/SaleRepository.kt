package com.puncturepro.data.repository

import androidx.room.withTransaction
import com.puncturepro.core.Dates
import com.puncturepro.core.Ids
import com.puncturepro.data.local.InventoryMovementEntity
import com.puncturepro.data.local.OutboxEntity
import com.puncturepro.data.local.PaymentEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.data.local.SaleEntity
import com.puncturepro.data.local.SaleItemEntity
import com.puncturepro.data.local.SaleStatus
import com.puncturepro.data.local.SyncState
import com.puncturepro.data.sync.SyncManager
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SaleRepository @Inject constructor(
    private val db: ProDatabase,
    private val sync: SyncManager,
) {
    suspend fun createSale(input: NewSale): String {
        if (input.lines.isEmpty()) throw DomainException("Add at least one service or product.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val uid = sync.currentUserId ?: throw DomainException("Sign in again to record a sale.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing. Sync and try again.")

        val subtotal = input.lines.sumOf { it.unitPrice * it.qty }
        if (subtotal <= 0) throw DomainException("The sale total must be greater than zero.")
        if (input.discount < 0) throw DomainException("Discount cannot be negative.")
        if (input.discount > subtotal) throw DomainException("Discount is larger than the subtotal.")
        if (input.amountPaid < 0) throw DomainException("Amount paid cannot be negative.")
        val total = subtotal - input.discount
        if (input.amountPaid > total) throw DomainException("Amount paid is more than the total.")

        if (input.discount > 0 && profile.role != Roles.OWNER) {
            if (!profile.canApplyDiscount) throw DomainException("You do not have permission to give discounts.")
            val pct = (input.discount * 100.0 / subtotal).toInt()
            if (pct > profile.maxDiscountPercent) {
                throw DomainException("The maximum discount you can give is ${profile.maxDiscountPercent}%.")
            }
        }

        val saleId = Ids.new()
        val paymentId = if (input.amountPaid > 0) Ids.new() else null
        var costTotal = 0L

        db.withTransaction {
            // Validate stock and capture costs from the local catalog.
            val prepared = input.lines.map { line ->
                when (line.kind) {
                    "product" -> {
                        val product = db.productDao().get(line.itemId)
                            ?: throw DomainException("${line.name} is no longer in the catalog.")
                        if (!product.active) throw DomainException("${line.name} is inactive.")
                        if (product.stockQty < line.qty) {
                            throw DomainException("Only ${product.stockQty} × ${product.name} left in stock.")
                        }
                        line.copy(unitPrice = product.sellPrice, unitCost = product.costPrice)
                    }
                    else -> {
                        val service = db.serviceDao().get(line.itemId)
                            ?: throw DomainException("${line.name} is no longer available.")
                        line.copy(unitPrice = service.price, unitCost = 0)
                    }
                }
            }
            costTotal = prepared.sumOf { it.unitCost * it.qty }

            // Re-derive totals from catalog-verified prices inside the transaction.
            val actualSubtotal = prepared.sumOf { it.unitPrice * it.qty }
            if (actualSubtotal <= 0) throw DomainException("The sale total must be greater than zero.")
            if (input.discount > actualSubtotal) throw DomainException("Discount is larger than the subtotal.")
            val actualTotal = actualSubtotal - input.discount
            if (input.amountPaid > actualTotal) throw DomainException("Amount paid is more than the total.")
            if (input.discount > 0 && profile.role != Roles.OWNER) {
                val pct = (input.discount * 100.0 / actualSubtotal).toInt()
                if (pct > profile.maxDiscountPercent) throw DomainException("Discount not permitted.")
            }

            val sale = SaleEntity(
                id = saleId,
                businessId = profile.businessId,
                customerId = input.customerId,
                customerName = input.customerName?.trim()?.ifBlank { null },
                vehicleType = input.vehicleType?.trim()?.ifBlank { null },
                subtotal = actualSubtotal,
                discount = input.discount,
                total = actualTotal,
                costTotal = costTotal,
                amountPaid = input.amountPaid,
                balance = actualTotal - input.amountPaid,
                status = statusFor(actualTotal, input.amountPaid),
                paymentMethod = input.paymentMethod,
                employeeId = uid,
                note = input.note?.trim()?.ifBlank { null },
                createdAt = iso,
                updatedAt = iso,
                createdAtMs = now,
                syncState = SyncState.PENDING,
            )
            db.salesDao().insert(sale)

            val items = prepared.map { line ->
                SaleItemEntity(
                    id = Ids.new(),
                    saleId = saleId,
                    businessId = profile.businessId,
                    kind = line.kind,
                    itemId = line.itemId,
                    name = line.name,
                    qty = line.qty,
                    unitPrice = line.unitPrice,
                    unitCost = line.unitCost,
                    lineTotal = line.unitPrice * line.qty,
                    createdAt = iso,
                    createdAtMs = now,
                )
            }
            db.salesDao().upsertItems(items)

            prepared.filter { it.kind == "product" }.forEach { line ->
                db.productDao().addStock(line.itemId, -line.qty)
                db.movementDao().upsertAll(
                    listOf(
                        InventoryMovementEntity(
                            id = Ids.new(),
                            businessId = profile.businessId,
                            productId = line.itemId,
                            kind = "sale",
                            qtyDelta = -line.qty,
                            unitCost = line.unitCost,
                            referenceId = saleId,
                            note = line.name,
                            employeeId = uid,
                            createdAt = iso,
                            createdAtMs = now,
                        ),
                    ),
                )
            }

            if (paymentId != null) {
                db.salesDao().insertPayment(
                    PaymentEntity(
                        id = paymentId,
                        businessId = profile.businessId,
                        saleId = saleId,
                        customerId = input.customerId,
                        amount = input.amountPaid,
                        method = input.paymentMethod,
                        employeeId = uid,
                        createdAt = iso,
                        updatedAt = iso,
                        createdAtMs = now,
                        syncState = SyncState.PENDING,
                    ),
                )
            }

            val payload = buildJsonObject {
                put("p_id", saleId)
                put("p_items", buildJsonArray {
                    prepared.forEach { line ->
                        add(buildJsonObject {
                            put("kind", line.kind)
                            put("item_id", line.itemId)
                            put("qty", line.qty)
                            if (profile.role == Roles.OWNER || profile.canApplyDiscount) {
                                put("unit_price", line.unitPrice)
                            }
                        })
                    }
                })
                put("p_discount", input.discount)
                put("p_customer_id", input.customerId)
                put("p_customer_name", input.customerName)
                put("p_vehicle_type", input.vehicleType)
                put("p_payment_method", input.paymentMethod)
                put("p_amount_paid", input.amountPaid)
                put("p_payment_id", paymentId)
                put("p_note", input.note)
                put("p_created_at", iso)
            }
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "sale",
                    entityId = saleId,
                    operation = "create",
                    payload = payload.toString(),
                ),
            )
        }
        sync.requestImmediate()
        return saleId
    }

    suspend fun recordPayment(
        saleId: String,
        amount: Long,
        method: String,
        reference: String? = null,
        note: String? = null,
    ): String {
        if (amount <= 0) throw DomainException("Payment must be greater than zero.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val uid = sync.currentUserId ?: throw DomainException("Sign in again to record a payment.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        val paymentId = Ids.new()

        db.withTransaction {
            val sale = db.salesDao().get(saleId) ?: throw DomainException("Sale not found.")
            if (sale.isVoid) throw DomainException("This sale has been voided.")
            if (amount > sale.balance) {
                throw DomainException("Payment is more than the remaining balance.")
            }
            val livePaid = db.salesDao().livePayments(saleId).sumOf { it.amount }
            val newPaid = livePaid + amount
            val newBalance = sale.total - newPaid

            db.salesDao().insertPayment(
                PaymentEntity(
                    id = paymentId,
                    businessId = profile.businessId,
                    saleId = saleId,
                    customerId = sale.customerId,
                    amount = amount,
                    method = method,
                    reference = reference?.trim()?.ifBlank { null },
                    note = note?.trim()?.ifBlank { null },
                    employeeId = uid,
                    createdAt = iso,
                    updatedAt = iso,
                    createdAtMs = now,
                    syncState = SyncState.PENDING,
                ),
            )
            db.salesDao().updateAfterPayment(
                saleId,
                newPaid,
                newBalance.coerceAtLeast(0),
                statusFor(sale.total, newPaid),
                iso,
            )
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "payment",
                    entityId = paymentId,
                    operation = "create",
                    payload = buildJsonObject {
                        put("p_id", paymentId)
                        put("p_sale_id", saleId)
                        put("p_amount", amount)
                        put("p_method", method)
                        put("p_reference", reference)
                        put("p_note", note)
                        put("p_created_at", iso)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
        return paymentId
    }

    suspend fun voidPayment(paymentId: String, reason: String) {
        if (reason.isBlank()) throw DomainException("Give a reason for the correction.")
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER && !profile.canVoidPayment) {
            throw DomainException("You do not have permission to void payments.")
        }
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)

        db.withTransaction {
            val payment = db.salesDao().getPayment(paymentId)
                ?: throw DomainException("Payment not found.")
            if (payment.voided) return@withTransaction
            db.salesDao().markPaymentVoided(paymentId, iso, uid, reason.trim())
            val sale = db.salesDao().get(payment.saleId) ?: return@withTransaction
            val livePaid = db.salesDao().livePayments(payment.saleId).sumOf { it.amount }
            val balance = (sale.total - livePaid).coerceAtLeast(0)
            db.salesDao().updateAfterPayment(
                sale.id,
                livePaid,
                balance,
                statusFor(sale.total, livePaid),
                iso,
            )
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "payment",
                    entityId = paymentId,
                    operation = "void",
                    payload = buildJsonObject {
                        put("p_payment_id", paymentId)
                        put("p_reason", reason.trim())
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    suspend fun voidSale(saleId: String, reason: String) {
        if (reason.isBlank()) throw DomainException("Give a reason for the correction.")
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER) throw DomainException("Only the owner can void a sale.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)

        db.withTransaction {
            val sale = db.salesDao().get(saleId) ?: throw DomainException("Sale not found.")
            if (sale.isVoid) return@withTransaction
            if (db.salesDao().livePayments(saleId).isNotEmpty()) {
                throw DomainException("Void the payments on this sale first, then void the sale.")
            }
            db.salesDao().markVoided(saleId, iso, uid, reason.trim())
            db.salesDao().items(saleId).filter { it.kind == "product" && it.itemId != null }.forEach { item ->
                val productId = item.itemId ?: return@forEach
                db.productDao().addStock(productId, item.qty)
                db.movementDao().upsertAll(
                    listOf(
                        InventoryMovementEntity(
                            id = Ids.new(),
                            businessId = sale.businessId,
                            productId = productId,
                            kind = "void",
                            qtyDelta = item.qty,
                            unitCost = item.unitCost,
                            referenceId = saleId,
                            note = "Sale voided",
                            employeeId = uid,
                            createdAt = iso,
                            createdAtMs = now,
                        ),
                    ),
                )
            }
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "sale",
                    entityId = saleId,
                    operation = "void",
                    payload = buildJsonObject {
                        put("p_sale_id", saleId)
                        put("p_reason", reason.trim())
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }

    suspend fun markSynced(saleId: String, receiptNo: String?, serverIso: String?) {
        db.salesDao().markReceipt(saleId, receiptNo, serverIso ?: Dates.toIso(System.currentTimeMillis()))
    }
}
