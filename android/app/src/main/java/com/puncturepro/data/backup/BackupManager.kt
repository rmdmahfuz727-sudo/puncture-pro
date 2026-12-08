package com.puncturepro.data.backup

import com.puncturepro.core.Dates
import com.puncturepro.data.local.ProDatabase
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Local JSON snapshot of the shop's core + ledger records. The cloud (Supabase)
 * remains the source of truth; cloud restore re-downloads everything, and this
 * snapshot is a portable readable backup of the local cache.
 */
object BackupManager {

    suspend fun exportLocalSnapshot(db: ProDatabase, businessId: String?): ByteArray {
        val business = db.businessDao().get()
        val products = db.productDao().all(businessId ?: business?.id ?: "")
        val customers = db.customerDao().all(businessId ?: business?.id ?: "")
        val services = db.serviceDao().observeAll(businessId ?: business?.id ?: "").first()
        val sales = db.salesDao().observeAll(businessId ?: business?.id ?: "").first()
        val items = db.salesDao().allItems(businessId ?: business?.id ?: "")
        val payments = db.salesDao().paymentsInRange(businessId ?: "", 0, Long.MAX_VALUE - 1000)
        val expenses = db.expenseDao().range(businessId ?: "", 0, Long.MAX_VALUE - 1000)

        val root = buildJsonObject {
            put("format", "puncturepro-snapshot")
            put("version", 1)
            put("exported_at", Dates.toIso(System.currentTimeMillis()))
            put("cloud_is_source_of_truth", true)
            business?.let { b ->
                put("business", buildJsonObject {
                    put("id", b.id); put("name", b.name); put("currency", b.currency); put("timezone", b.timezone)
                    put("phone", b.phone); put("address", b.address); put("receipt_prefix", b.receiptPrefix); put("owner_id", b.ownerId)
                })
            }
            put("products", buildJsonArray {
                products.forEach { p ->
                    add(buildJsonObject {
                        put("id", p.id); put("name", p.name); put("sku", p.sku); put("category", p.category); put("unit", p.unit)
                        put("cost_price", p.costPrice); put("sell_price", p.sellPrice); put("stock_qty", p.stockQty)
                        put("low_stock_threshold", p.lowStockThreshold); put("supplier", p.supplier); put("active", p.active)
                    })
                }
            })
            put("customers", buildJsonArray {
                customers.forEach { c ->
                    add(buildJsonObject {
                        put("id", c.id); put("name", c.name); put("phone", c.phone); put("vehicle_type", c.vehicleType)
                        put("vehicle_plate", c.vehiclePlate); put("notes", c.notes)
                    })
                }
            })
            put("services", buildJsonArray {
                services.forEach { s ->
                    add(buildJsonObject { put("id", s.id); put("name", s.name); put("category", s.category); put("price", s.price); put("active", s.active) })
                }
            })
            put("sales", buildJsonArray {
                sales.filter { !it.isVoid }.forEach { sale ->
                    add(buildJsonObject {
                        put("id", sale.id); put("receipt_no", sale.receiptNo); put("customer_name", sale.customerName); put("total", sale.total)
                        put("amount_paid", sale.amountPaid); put("balance", sale.balance); put("status", sale.status); put("created_at_ms", sale.createdAtMs)
                        put("cost_total", sale.costTotal); put("discount", sale.discount); put("subtotal", sale.subtotal)
                    })
                }
            })
            put("sale_items_count", items.size)
            put("sales_count", sales.size)
            put("payments_count", payments.size)
            put("expenses_count", expenses.size)
            put("payments", buildJsonArray {
                payments.filter { !it.voided }.forEach { pay ->
                    add(buildJsonObject { put("id", pay.id); put("sale_id", pay.saleId); put("amount", pay.amount); put("method", pay.method); put("created_at_ms", pay.createdAtMs) })
                }
            })
            put("expenses", buildJsonArray {
                expenses.filter { !it.voided }.forEach { e ->
                    add(buildJsonObject { put("id", e.id); put("category", e.category); put("amount", e.amount); put("description", e.description); put("expense_date", e.expenseDate); put("capitalized", e.capitalized) })
                }
            })
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }
}
