package com.puncturepro.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        BusinessEntity::class,
        ProfileEntity::class,
        ServiceEntity::class,
        ProductEntity::class,
        CustomerEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PaymentEntity::class,
        ExpenseEntity::class,
        InventoryMovementEntity::class,
        AuditLogEntity::class,
        NotificationEntity::class,
        OutboxEntity::class,
        MetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class ProDatabase : RoomDatabase() {
    abstract fun businessDao(): BusinessDao
    abstract fun profileDao(): ProfileDao
    abstract fun serviceDao(): ServiceDao
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun salesDao(): SalesDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun movementDao(): MovementDao
    abstract fun auditDao(): AuditDao
    abstract fun notificationDao(): NotificationDao
    abstract fun outboxDao(): OutboxDao
    abstract fun metaDao(): MetaDao

    companion object {
        const val NAME = "puncturepro.db"
    }
}
