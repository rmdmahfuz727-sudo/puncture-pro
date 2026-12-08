package com.puncturepro.data.repository

import androidx.room.withTransaction
import com.puncturepro.core.Dates
import com.puncturepro.core.Ids
import com.puncturepro.data.local.ExpenseEntity
import com.puncturepro.data.local.OutboxEntity
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.Roles
import com.puncturepro.data.local.SyncState
import com.puncturepro.data.sync.SyncManager
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExpenseRepository @Inject constructor(
    private val db: ProDatabase,
    private val sync: SyncManager,
) {
    suspend fun create(
        category: String,
        amount: Long,
        description: String,
        method: String = "cash",
        dateMs: Long = System.currentTimeMillis(),
    ): String {
        if (category == "inventory_purchase") {
            throw DomainException("Record stock purchases from Inventory so cost and stock stay linked.")
        }
        if (amount <= 0) throw DomainException("Expense amount must be greater than zero.")
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER && !profile.canRecordExpense) {
            throw DomainException("You do not have permission to record expenses.")
        }
        val id = Ids.new()
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        val day = Dates.isoDay(Dates.day(dateMs))
        val expense = ExpenseEntity(
            id = id,
            businessId = profile.businessId,
            category = category,
            amount = amount,
            description = description.trim(),
            method = method,
            expenseDate = day,
            capitalized = false,
            employeeId = uid,
            createdAt = iso,
            updatedAt = iso,
            expenseDateMs = dateMs,
            createdAtMs = now,
            syncState = SyncState.PENDING,
        )
        db.withTransaction {
            db.expenseDao().insert(expense)
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "expense",
                    entityId = id,
                    operation = "create",
                    payload = buildJsonObject {
                        put("p_id", id)
                        put("p_category", category)
                        put("p_amount", amount)
                        put("p_description", description.trim())
                        put("p_method", method)
                        put("p_expense_date", day)
                        put("p_created_at", iso)
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
        return id
    }

    suspend fun void(id: String, reason: String) {
        if (reason.isBlank()) throw DomainException("Give a reason for the correction.")
        val uid = sync.currentUserId ?: throw DomainException("Sign in again.")
        val profile = db.profileDao().get(uid) ?: throw DomainException("Your profile is missing.")
        if (profile.role != Roles.OWNER) throw DomainException("Only the owner can void an expense.")
        val now = System.currentTimeMillis()
        val iso = Dates.toIso(now)
        db.withTransaction {
            val expense = db.expenseDao().get(id) ?: throw DomainException("Expense not found.")
            if (expense.voided) return@withTransaction
            if (expense.capitalized) throw DomainException("Stock purchases cannot be voided.")
            db.expenseDao().markVoided(id, iso, uid, reason.trim())
            db.outboxDao().insert(
                OutboxEntity(
                    entityType = "expense",
                    entityId = id,
                    operation = "void",
                    payload = buildJsonObject {
                        put("p_expense_id", id)
                        put("p_reason", reason.trim())
                    }.toString(),
                ),
            )
        }
        sync.requestImmediate()
    }
}
