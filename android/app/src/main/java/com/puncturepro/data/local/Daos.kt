package com.puncturepro.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Core lookups
// ---------------------------------------------------------------------------
@Dao
interface BusinessDao {
    @Query("select * from businesses limit 1")
    fun observe(): Flow<BusinessEntity?>

    @Query("select * from businesses limit 1")
    suspend fun get(): BusinessEntity?

    @Upsert
    suspend fun upsert(entity: BusinessEntity)

    @Query("update businesses set name = :name, phone = :phone, address = :address, currency = :currency, timezone = :timezone, updatedAt = :updatedAt where id = :id")
    suspend fun updateProfile(id: String, name: String, phone: String?, address: String?, currency: String, timezone: String, updatedAt: String)
}

@Dao
interface ProfileDao {
    @Query("select * from profiles where businessId = :businessId order by role asc, fullName asc")
    fun observeTeam(businessId: String): Flow<List<ProfileEntity>>

    @Query("select * from profiles where id = :id")
    fun observe(id: String): Flow<ProfileEntity?>

    @Query("select * from profiles where id = :id")
    suspend fun get(id: String): ProfileEntity?

    @Query("select * from profiles where businessId = :businessId and active = 1")
    suspend fun active(businessId: String): List<ProfileEntity>

    @Upsert
    suspend fun upsert(entity: ProfileEntity)

    @Upsert
    suspend fun upsertAll(entities: List<ProfileEntity>)

    @Query("select * from profiles where businessId = :businessId and role = 'owner' limit 1")
    suspend fun owner(businessId: String): ProfileEntity?
}

@Dao
interface ServiceDao {
    @Query("select * from services where businessId = :businessId and active = 1 order by sortOrder, name")
    fun observeActive(businessId: String): Flow<List<ServiceEntity>>

    @Query("select * from services where businessId = :businessId order by sortOrder, name")
    fun observeAll(businessId: String): Flow<List<ServiceEntity>>

    @Query("select * from services where id = :id")
    suspend fun get(id: String): ServiceEntity?

    @Upsert
    suspend fun upsertAll(entities: List<ServiceEntity>)

    @Upsert
    suspend fun upsert(entity: ServiceEntity)
}

@Dao
interface ProductDao {
    @Query("select * from products where businessId = :businessId and active = 1 order by name")
    fun observeActive(businessId: String): Flow<List<ProductEntity>>

    @Query("select * from products where businessId = :businessId order by name")
    fun observeAll(businessId: String): Flow<List<ProductEntity>>

    @Query("select * from products where businessId = :businessId and active = 1 and stockQty <= lowStockThreshold order by stockQty asc, name")
    fun observeLowStock(businessId: String): Flow<List<ProductEntity>>

    @Query("select * from products where businessId = :businessId and stockQty <= lowStockThreshold and active = 1")
    suspend fun lowStock(businessId: String): List<ProductEntity>

    @Query("select * from products where id = :id")
    suspend fun get(id: String): ProductEntity?

    @Query("select * from products where businessId = :businessId")
    suspend fun all(businessId: String): List<ProductEntity>

    @Upsert
    suspend fun upsertAll(entities: List<ProductEntity>)

    @Upsert
    suspend fun upsert(entity: ProductEntity)

    @Query("update products set stockQty = :stock where id = :id")
    suspend fun setStock(id: String, stock: Int)

    @Query("update products set stockQty = stockQty + :delta where id = :id")
    suspend fun addStock(id: String, delta: Int)
}

// ---------------------------------------------------------------------------
// Customers
// ---------------------------------------------------------------------------
data class CustomerWithStats(
    @Embedded val customer: CustomerEntity,
    val outstanding: Long = 0,
    val visits: Int = 0,
    val lastVisitMs: Long? = null,
)

@Dao
interface CustomerDao {
    @Query(
        """
        select c.*,
          coalesce((select sum(s.balance) from sales s where s.customerId = c.id and s.voidedAt is null), 0) as outstanding,
          (select count(*) from sales s where s.customerId = c.id and s.voidedAt is null) as visits,
          (select max(s.createdAtMs) from sales s where s.customerId = c.id) as lastVisitMs
        from customers c
        where c.businessId = :businessId
          and (:q = '' or c.name like '%' || :q || '%' or coalesce(c.phone, '') like '%' || :q || '%'
               or coalesce(c.vehiclePlate, '') like '%' || :q || '%')
        order by c.name collate nocase
        """
    )
    fun observe(businessId: String, q: String): Flow<List<CustomerWithStats>>

    @Query("select * from customers where id = :id")
    fun observe(id: String): Flow<CustomerEntity?>

    @Query("select * from customers where id = :id")
    suspend fun get(id: String): CustomerEntity?

    @Query("select * from customers where businessId = :businessId order by name")
    suspend fun all(businessId: String): List<CustomerEntity>

    @Upsert
    suspend fun upsert(entity: CustomerEntity)

    @Upsert
    suspend fun upsertAll(entities: List<CustomerEntity>)

    @Query("update customers set syncState = :state, syncError = :error where id = :id")
    suspend fun setSync(id: String, state: String, error: String?)
}

// ---------------------------------------------------------------------------
// Sales / payments
// ---------------------------------------------------------------------------
data class SaleRow(
    @Embedded val sale: SaleEntity,
    val employeeName: String? = null,
    val itemCount: Int = 0,
)

data class PaymentRow(
    @Embedded val payment: PaymentEntity,
    val saleNo: String? = null,
    val customerName: String? = null,
    val employeeName: String? = null,
)

data class DashboardTotals(
    val sales: Long = 0,
    val discounts: Long = 0,
    val txCount: Int = 0,
    val collected: Long = 0,
    val cash: Long = 0,
    val card: Long = 0,
    val digital: Long = 0,
    val bank: Long = 0,
    val other: Long = 0,
    val expenses: Long = 0,
    val cogs: Long = 0,
    val outstanding: Long = 0,
    val customers: Int = 0,
    val walkins: Int = 0,
    val servicesQty: Long = 0,
    val productsQty: Long = 0,
)

data class DailySeriesRow(
    val day: String,
    val revenue: Long = 0,
    val collected: Long = 0,
    val expenses: Long = 0,
    val cogs: Long = 0,
)

data class EmployeeActivity(
    val employeeId: String? = null,
    val name: String = "",
    val salesCount: Int = 0,
    val total: Long = 0,
    val collected: Long = 0,
)

@Dao
interface SalesDao {
    @Query(
        """
        select s.*, p.fullName as employeeName,
          (select count(*) from sale_items i where i.saleId = s.id) as itemCount
        from sales s left join profiles p on p.id = s.employeeId
        where s.businessId = :businessId
          and (:q = '' or coalesce(s.customerName, '') like '%' || :q || '%'
               or coalesce(s.receiptNo, '') like '%' || :q || '%'
               or coalesce(s.vehicleType, '') like '%' || :q || '%')
          and (:fromMs = 0 or s.createdAtMs >= :fromMs)
          and (:toMs = 0 or s.createdAtMs < :toMs)
        order by s.createdAtMs desc
        limit :limit
        """
    )
    fun observe(businessId: String, q: String, fromMs: Long, toMs: Long, limit: Int = 300): Flow<List<SaleRow>>

    @Query(
        """
        select s.*, p.fullName as employeeName,
          (select count(*) from sale_items i where i.saleId = s.id) as itemCount
        from sales s left join profiles p on p.id = s.employeeId
        where s.customerId = :customerId order by s.createdAtMs desc
        """
    )
    fun observeForCustomer(customerId: String): Flow<List<SaleRow>>

    @Query("select * from sales where id = :id")
    fun observe(id: String): Flow<SaleEntity?>

    @Query("select * from sales where id = :id")
    suspend fun get(id: String): SaleEntity?

    @Query("select * from sales where businessId = :businessId")
    fun observeAll(businessId: String): Flow<List<SaleEntity>>

    @Query("select * from sales where businessId = :businessId and createdAtMs >= :fromMs and createdAtMs < :toMs order by createdAtMs desc")
    suspend fun range(businessId: String, fromMs: Long, toMs: Long): List<SaleEntity>

    @Query(
        """
        select s.*, p.fullName as employeeName,
          (select count(*) from sale_items i where i.saleId = s.id) as itemCount
        from sales s left join profiles p on p.id = s.employeeId
        where s.businessId = :businessId and s.createdAtMs >= :fromMs and s.createdAtMs < :toMs
        order by s.createdAtMs desc
        """
    )
    suspend fun rows(businessId: String, fromMs: Long, toMs: Long): List<SaleRow>

    @Query("select coalesce(sum(balance),0) from sales where customerId = :customerId and voidedAt is null")
    fun observeCustomerBalance(customerId: String): Flow<Long>

    @Query("select coalesce(sum(balance),0) from sales where businessId = :businessId and voidedAt is null and balance > 0")
    fun observeOutstanding(businessId: String): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: SaleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(items: List<SaleItemEntity>)

    @Query("update sales set amountPaid = :paid, balance = :balance, status = :status, updatedAt = :updatedAt where id = :id")
    suspend fun updateAfterPayment(id: String, paid: Long, balance: Long, status: String, updatedAt: String)

    @Query("update sales set status = 'void', voidedAt = :at, voidedBy = :by, voidReason = :reason, balance = 0 where id = :id")
    suspend fun markVoided(id: String, at: String, by: String?, reason: String?)

    @Query("update sales set syncState = :state, syncError = :error where id = :id")
    suspend fun setSync(id: String, state: String, error: String?)

    @Query("update sales set receiptNo = :receiptNo, updatedAt = :updatedAt, syncState = 'synced' where id = :id")
    suspend fun markReceipt(id: String, receiptNo: String?, updatedAt: String)

    @Upsert
    suspend fun upsertAll(entities: List<SaleEntity>)

    @Upsert
    suspend fun upsert(entity: SaleEntity)

    @Query("select * from sale_items where saleId = :saleId order by createdAtMs, name")
    fun observeItems(saleId: String): Flow<List<SaleItemEntity>>

    @Query("select * from sale_items where saleId = :saleId")
    suspend fun items(saleId: String): List<SaleItemEntity>

    @Upsert
    suspend fun upsertItems(items: List<SaleItemEntity>)

    @Query("delete from sale_items where saleId = :saleId")
    suspend fun deleteItems(saleId: String)

    @Query("select * from sale_items where businessId = :businessId")
    suspend fun allItems(businessId: String): List<SaleItemEntity>

    @Query("select * from payments where saleId = :saleId order by createdAtMs desc")
    fun observePayments(saleId: String): Flow<List<PaymentEntity>>

    @Query("select * from payments where customerId = :customerId order by createdAtMs desc")
    fun observePaymentsForCustomer(customerId: String): Flow<List<PaymentEntity>>

    @Query("select * from payments where saleId = :saleId order by createdAtMs desc")
    suspend fun payments(saleId: String): List<PaymentEntity>

    @Query("select * from payments where id = :id")
    suspend fun getPayment(id: String): PaymentEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPayment(payment: PaymentEntity): Long

    @Query("update payments set voided = 1, voidedAt = :at, voidedBy = :by, voidReason = :reason where id = :id")
    suspend fun markPaymentVoided(id: String, at: String, by: String?, reason: String?)

    @Query("update payments set syncState = 'synced', syncError = null where id = :id")
    suspend fun markPaymentSynced(id: String)

    @Query("update payments set syncState = :state, syncError = :error where id = :id")
    suspend fun setPaymentSync(id: String, state: String, error: String?)

    @Query("select * from payments where businessId = :businessId and createdAtMs >= :fromMs and createdAtMs < :toMs order by createdAtMs desc")
    suspend fun paymentsInRange(businessId: String, fromMs: Long, toMs: Long): List<PaymentEntity>

    @Query(
        """
        select p.*, s.receiptNo as saleNo, s.customerName, e.fullName as employeeName
        from payments p
        join sales s on s.id = p.saleId
        left join profiles e on e.id = p.employeeId
        where p.businessId = :businessId
        order by p.createdAtMs desc limit :limit
        """
    )
    fun observeRecentPayments(businessId: String, limit: Int = 8): Flow<List<PaymentRow>>

    @Query(
        """
        select p.*, s.receiptNo as saleNo, s.customerName, e.fullName as employeeName
        from payments p
        join sales s on s.id = p.saleId
        left join profiles e on e.id = p.employeeId
        where p.businessId = :businessId and p.createdAtMs >= :fromMs and p.createdAtMs < :toMs
        order by p.createdAtMs desc
        """
    )
    suspend fun paymentRows(businessId: String, fromMs: Long, toMs: Long): List<PaymentRow>

    @Upsert
    suspend fun upsertPayments(payments: List<PaymentEntity>)

    @Query("select * from payments where voided = 0 and saleId = :saleId")
    suspend fun livePayments(saleId: String): List<PaymentEntity>

    // Dashboard aggregates -----------------------------------------------------
    @Query(
        """
        select
          (select coalesce(sum(total),0) from sales where businessId = :b and voidedAt is null and createdAtMs >= :from and createdAtMs < :to) as sales,
          (select coalesce(sum(discount),0) from sales where businessId = :b and voidedAt is null and createdAtMs >= :from and createdAtMs < :to) as discounts,
          (select count(*) from sales where businessId = :b and voidedAt is null and createdAtMs >= :from and createdAtMs < :to) as txCount,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.createdAtMs >= :from and p.createdAtMs < :to) as collected,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.method = 'cash' and p.createdAtMs >= :from and p.createdAtMs < :to) as cash,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.method = 'card' and p.createdAtMs >= :from and p.createdAtMs < :to) as card,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.method = 'digital' and p.createdAtMs >= :from and p.createdAtMs < :to) as digital,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.method = 'bank_transfer' and p.createdAtMs >= :from and p.createdAtMs < :to) as bank,
          (select coalesce(sum(p.amount),0) from payments p join sales s on s.id = p.saleId
             where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.method not in ('cash','card','digital','bank_transfer') and p.createdAtMs >= :from and p.createdAtMs < :to) as other,
          (select coalesce(sum(amount),0) from expenses
             where businessId = :b and voided = 0 and capitalized = 0 and expenseDateMs >= :from and expenseDateMs < :to) as expenses,
          (select coalesce(sum(i.unitCost * i.qty),0) from sale_items i join sales s on s.id = i.saleId
             where s.businessId = :b and s.voidedAt is null and s.createdAtMs >= :from and s.createdAtMs < :to) as cogs,
          (select coalesce(sum(balance),0) from sales where businessId = :b and voidedAt is null and balance > 0) as outstanding,
          (select count(distinct customerId) from sales where businessId = :b and voidedAt is null and customerId is not null and createdAtMs >= :from and createdAtMs < :to) as customers,
          (select count(*) from sales where businessId = :b and voidedAt is null and customerId is null and createdAtMs >= :from and createdAtMs < :to) as walkins,
          (select coalesce(sum(i.qty),0) from sale_items i join sales s on s.id = i.saleId
             where s.businessId = :b and s.voidedAt is null and i.kind = 'service' and s.createdAtMs >= :from and s.createdAtMs < :to) as servicesQty,
          (select coalesce(sum(i.qty),0) from sale_items i join sales s on s.id = i.saleId
             where s.businessId = :b and s.voidedAt is null and i.kind = 'product' and s.createdAtMs >= :from and s.createdAtMs < :to) as productsQty
        """
    )
    fun observeTotals(b: String, from: Long, to: Long): Flow<DashboardTotals>

    @Query(
        """
        select day, sum(rev) as revenue, sum(col) as collected, sum(exp) as expenses, sum(cogs) as cogs from (
          select strftime('%Y-%m-%d', (s.createdAtMs + :offset) / 1000, 'unixepoch') as day, s.total as rev, 0 as col, 0 as exp, 0 as cogs
            from sales s where s.businessId = :b and s.voidedAt is null and s.createdAtMs >= :from and s.createdAtMs < :to
          union all
          select strftime('%Y-%m-%d', (p.createdAtMs + :offset) / 1000, 'unixepoch'), 0, p.amount, 0, 0
            from payments p join sales s on s.id = p.saleId
            where p.businessId = :b and p.voided = 0 and s.voidedAt is null and p.createdAtMs >= :from and p.createdAtMs < :to
          union all
          select strftime('%Y-%m-%d', (e.expenseDateMs + :offset) / 1000, 'unixepoch'), 0, 0, e.amount, 0
            from expenses e where e.businessId = :b and e.voided = 0 and e.capitalized = 0
              and e.expenseDateMs >= :from and e.expenseDateMs < :to
          union all
          select strftime('%Y-%m-%d', (s.createdAtMs + :offset) / 1000, 'unixepoch'), 0, 0, 0, i.unitCost * i.qty
            from sale_items i join sales s on s.id = i.saleId
            where s.businessId = :b and s.voidedAt is null and s.createdAtMs >= :from and s.createdAtMs < :to
        ) group by day order by day
        """
    )
    fun observeSeries(b: String, from: Long, to: Long, offset: Long): Flow<List<DailySeriesRow>>

    @Query(
        """
        select s.employeeId as employeeId, coalesce(p.fullName, 'Unassigned') as name,
          count(*) as salesCount, coalesce(sum(s.total),0) as total,
          coalesce((select sum(pay.amount) from payments pay where pay.employeeId = s.employeeId
                    and pay.voided = 0 and pay.createdAtMs >= :from and pay.createdAtMs < :to), 0) as collected
        from sales s left join profiles p on p.id = s.employeeId
        where s.businessId = :b and s.voidedAt is null and s.createdAtMs >= :from and s.createdAtMs < :to
        group by s.employeeId, p.fullName order by total desc
        """
    )
    fun observeEmployeeActivity(b: String, from: Long, to: Long): Flow<List<EmployeeActivity>>
}

// ---------------------------------------------------------------------------
// Expenses, inventory, audit, notifications
// ---------------------------------------------------------------------------
@Dao
interface ExpenseDao {
    @Query(
        """
        select e.*, p.fullName as employeeName from expenses e left join profiles p on p.id = e.employeeId
        where e.businessId = :businessId and (:fromMs = 0 or e.expenseDateMs >= :fromMs) and (:toMs = 0 or e.expenseDateMs < :toMs)
        order by e.expenseDateMs desc, e.createdAtMs desc limit 400
        """
    )
    fun observe(businessId: String, fromMs: Long, toMs: Long): Flow<List<ExpenseRow>>

    @Query("select * from expenses where id = :id")
    suspend fun get(id: String): ExpenseEntity?

    @Query("select * from expenses where businessId = :businessId and expenseDateMs >= :fromMs and expenseDateMs < :toMs order by expenseDateMs desc")
    suspend fun range(businessId: String, fromMs: Long, toMs: Long): List<ExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: ExpenseEntity): Long

    @Query("update expenses set voided = 1, voidedAt = :at, voidedBy = :by, voidReason = :reason where id = :id")
    suspend fun markVoided(id: String, at: String, by: String?, reason: String?)

    @Query("update expenses set syncState = :state, syncError = :error where id = :id")
    suspend fun setSync(id: String, state: String, error: String?)

    @Upsert
    suspend fun upsertAll(entities: List<ExpenseEntity>)
}

data class ExpenseRow(
    @Embedded val expense: ExpenseEntity,
    val employeeName: String? = null,
)

@Dao
interface MovementDao {
    @Query("select * from inventory_movements where productId = :productId order by createdAtMs desc limit 100")
    fun observeForProduct(productId: String): Flow<List<InventoryMovementEntity>>

    @Upsert
    suspend fun upsertAll(entities: List<InventoryMovementEntity>)
}

@Dao
interface AuditDao {
    @Query("select * from audit_logs where businessId = :businessId order by createdAtMs desc limit 200")
    fun observe(businessId: String): Flow<List<AuditLogEntity>>

    @Upsert
    suspend fun upsertAll(entities: List<AuditLogEntity>)
}

data class NotificationRow(
    @Embedded val notification: NotificationEntity,
    val read: Boolean = false,
)

@Dao
interface NotificationDao {
    @Query(
        """
        select n.*, case when n.readAtMs is not null then 1 else 0 end as read
        from notifications n
        where n.businessId = :businessId
        order by n.createdAtMs desc limit 200
        """
    )
    fun observe(businessId: String): Flow<List<NotificationRow>>

    @Query("select count(*) from notifications where businessId = :businessId and readAtMs is null")
    fun observeUnread(businessId: String): Flow<Int>

    @Upsert
    suspend fun upsertAll(entities: List<NotificationEntity>)

    @Query("update notifications set readAtMs = :readAt where id = :id")
    suspend fun markRead(id: String, readAt: Long)

    @Query("update notifications set readAtMs = :readAt where readAtMs is null")
    suspend fun markAllRead(readAt: Long)

    @Query("select id from notifications where readAtMs is not null")
    suspend fun readIds(): List<String>

    @Query("select id from notifications where readAtMs is null")
    suspend fun unreadIds(): List<String>

    @Query("select * from notifications where id = :id")
    suspend fun get(id: String): NotificationEntity?
}

@Dao
interface OutboxDao {
    @Insert
    suspend fun insert(entity: OutboxEntity): Long

    @Query("select * from outbox where status in ('pending','failed') and nextAttemptMs <= :now order by id asc limit 50")
    suspend fun nextBatch(now: Long): List<OutboxEntity>

    @Query("select count(*) from outbox where status != 'done'")
    fun observePendingCount(): Flow<Int>

    @Query("select count(*) from outbox where status = 'failed'")
    fun observeFailedCount(): Flow<Int>

    @Query("select * from outbox order by id desc limit 100")
    fun observeAll(): Flow<List<OutboxEntity>>

    @Query("update outbox set attempts = attempts + 1, status = :status, lastError = :error, nextAttemptMs = :nextAttempt where id = :id")
    suspend fun markFailure(id: Long, status: String, error: String?, nextAttempt: Long)

    @Query("delete from outbox where id = :id")
    suspend fun delete(id: Long)

    @Query("update outbox set status = 'pending', nextAttemptMs = 0, lastError = null where status = 'failed'")
    suspend fun retryFailed()

    @Query("delete from outbox where status = 'failed'")
    suspend fun clearFailed()

    @Query("select * from outbox where entityId = :entityId and entityType = :type limit 1")
    suspend fun find(entityId: String, type: String): OutboxEntity?

    @Query("select * from outbox where entityId = :entityId and entityType = :type and status != 'done'")
    suspend fun pendingFor(entityId: String, type: String): List<OutboxEntity>

    @Query("select count(*) from outbox where entityType = :type and status != 'done'")
    suspend fun pendingCount(type: String): Int

    @Query("select count(*) from outbox where status != 'done'")
    suspend fun totalPending(): Int

    @Query("select count(*) from outbox where status = 'failed'")
    suspend fun failedCount(): Int
}

@Dao
interface MetaDao {
    @Query("select value from meta where key = :key")
    suspend fun get(key: String): String?

    @Upsert
    suspend fun put(entity: MetaEntity)

    @Query("delete from meta where key = :key")
    suspend fun remove(key: String)
}
