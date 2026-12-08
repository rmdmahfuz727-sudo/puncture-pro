package com.puncturepro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.puncturepro.BuildConfig
import com.puncturepro.core.Dates
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.CustomerEntity
import com.puncturepro.data.local.DailySeriesRow
import com.puncturepro.data.local.DashboardTotals
import com.puncturepro.data.local.EmployeeActivity
import com.puncturepro.data.local.ExpenseEntity
import com.puncturepro.data.local.ExpenseRow
import com.puncturepro.data.local.InventoryMovementEntity
import com.puncturepro.data.local.NotificationRow
import com.puncturepro.data.local.OutboxEntity
import com.puncturepro.data.local.PaymentEntity
import com.puncturepro.data.local.PaymentRow
import com.puncturepro.data.local.ProDatabase
import com.puncturepro.data.local.ProductEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.SaleEntity
import com.puncturepro.data.local.SaleItemEntity
import com.puncturepro.data.local.SaleRow
import com.puncturepro.data.local.ServiceEntity
import com.puncturepro.data.local.SyncState
import com.puncturepro.data.repository.AuthRepository
import com.puncturepro.data.repository.AuthState
import com.puncturepro.data.repository.CatalogRepository
import com.puncturepro.data.repository.CartLine
import com.puncturepro.data.repository.EmployeePermissions
import com.puncturepro.data.repository.ExpenseRepository
import com.puncturepro.data.repository.InventoryRepository
import com.puncturepro.data.repository.NewSale
import com.puncturepro.data.repository.SaleRepository
import com.puncturepro.data.sync.SyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.LocalDate
import javax.inject.Inject

data class UiMessage(val text: String, val isError: Boolean = false)

@HiltViewModel
class AppViewModel @Inject constructor(
    val auth: AuthRepository,
    private val sales: SaleRepository,
    private val expenses: ExpenseRepository,
    private val inventory: InventoryRepository,
    private val catalog: CatalogRepository,
    val sync: SyncManager,
    private val realtime: com.puncturepro.data.sync.RealtimeService,
    private val db: ProDatabase,
    val json: Json,
) : ViewModel() {

    private val _events = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val authState: StateFlow<AuthState> = auth.state

    val business: StateFlow<BusinessEntity?> = db.businessDao().observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val syncState = sync.state

    val edition: String = BuildConfig.EDITION
    val appName: String = BuildConfig.APPLICATION_ID

    init {
        viewModelScope.launch { auth.initialize() }
        sync.schedulePeriodic()
        viewModelScope.launch {
            auth.state.collect { state ->
                if (state is AuthState.Ready) { sync.requestImmediate(); realtime.start() } else realtime.stop()
            }
        }
    }

    // --------------------------------------------------------------- session
    fun signInWithGoogle(activityContext: android.content.Context, forceAccountSelection: Boolean = false) = launchResult(
        success = "Welcome back!",
    ) { auth.signInWithGoogle(activityContext, forceAccountSelection) }

    fun switchGoogleAccount(activityContext: android.content.Context) = launchResult(
        success = "Account switched.",
    ) { auth.switchGoogleAccount(activityContext) }

    fun claimInvitation(invitationId: String, fullName: String) = launchResult(
        success = "You're in. Welcome to the shop.",
    ) { auth.claimInvitation(invitationId, fullName) }

    fun createMyShop(shopName: String, ownerName: String, phone: String?, address: String?) = launchResult(
        success = "Shop created!",
    ) { auth.bootstrapBusiness(shopName, ownerName, phone = phone, address = address) }

    fun bootstrapBusiness(name: String, ownerName: String, currency: String, timezone: String) = launchResult(
        success = "Shop created!",
    ) { auth.bootstrapBusiness(name, ownerName, currency, timezone) }

    // Legacy password login retained internally; ordinary UI uses Google.
    fun signIn(email: String, password: String) = launchResult(success = "Welcome back!") { auth.signIn(email, password) }
    fun signUp(email: String, password: String) = launchResult(success = "Account created.") { auth.signUp(email, password) }

    fun signOut() = launchResult(success = null) { auth.signOut() }

    fun syncNow() = launchResult(success = "Up to date.", successOnFailureSilent = true) { sync.syncNow() }

    fun retryFailedSync() = launchResult(success = "Retrying…") {
        db.outboxDao().retryFailed()
        sync.syncNow()
    }

    fun restoreFromCloud() = launchResult(success = "Restored from cloud.") { sync.restoreFromCloud() }

    // ------------------------------------------------------------ dashboard
    fun dashboardTotals(businessId: String, fromMs: Long, toMs: Long): Flow<DashboardTotals> =
        db.salesDao().observeTotals(businessId, fromMs, toMs)

    fun dashboardSeries(businessId: String, fromMs: Long, toMs: Long): Flow<List<DailySeriesRow>> =
        db.salesDao().observeSeries(businessId, fromMs, toMs, java.time.ZonedDateTime.now(Dates.zone).offset.totalSeconds * 1000L)

    fun recentSales(businessId: String, limit: Int = 8): Flow<List<SaleRow>> =
        db.salesDao().observe(businessId, "", 0, 0, limit)

    fun recentPayments(businessId: String, limit: Int = 8): Flow<List<PaymentRow>> =
        db.salesDao().observeRecentPayments(businessId, limit)

    fun lowStock(businessId: String): Flow<List<ProductEntity>> = db.productDao().observeLowStock(businessId)

    fun unreadCount(businessId: String): Flow<Int> = db.notificationDao().observeUnread(businessId)

    fun employeeActivity(businessId: String, fromMs: Long, toMs: Long): Flow<List<EmployeeActivity>> =
        db.salesDao().observeEmployeeActivity(businessId, fromMs, toMs)

    // ----------------------------------------------------------------- sales
    fun sales(businessId: String, query: String = "", fromMs: Long = 0, toMs: Long = 0, limit: Int = 300): Flow<List<SaleRow>> =
        db.salesDao().observe(businessId, query, fromMs, toMs, limit)

    fun sale(id: String): Flow<SaleEntity?> = db.salesDao().observe(id)
    fun saleItems(saleId: String): Flow<List<SaleItemEntity>> = db.salesDao().observeItems(saleId)
    fun salePayments(saleId: String): Flow<List<PaymentEntity>> = db.salesDao().observePayments(saleId)
    fun outstanding(businessId: String): Flow<Long> = db.salesDao().observeOutstanding(businessId)

    suspend fun salesSnapshot(businessId: String, fromMs: Long, toMs: Long): List<SaleEntity> =
        db.salesDao().range(businessId, fromMs, toMs)

    suspend fun salesRowsSnapshot(businessId: String, fromMs: Long, toMs: Long): List<SaleRow> =
        db.salesDao().rows(businessId, fromMs, toMs)

    suspend fun paymentsSnapshot(businessId: String, fromMs: Long, toMs: Long): List<PaymentEntity> =
        db.salesDao().paymentsInRange(businessId, fromMs, toMs)

    suspend fun paymentRowsSnapshot(businessId: String, fromMs: Long, toMs: Long): List<PaymentRow> =
        db.salesDao().paymentRows(businessId, fromMs, toMs)

    suspend fun allItemsSnapshot(businessId: String): List<SaleItemEntity> = db.salesDao().allItems(businessId)

    fun createSale(input: NewSale, onCreated: (String) -> Unit) = launchResult(success = "Sale recorded.") {
        val id = sales.createSale(input)
        onCreated(id)
    }

    fun recordPayment(saleId: String, amount: Long, method: String, reference: String?, note: String?) =
        launchResult(success = "Payment recorded.") { sales.recordPayment(saleId, amount, method, reference, note) }

    fun voidPayment(paymentId: String, reason: String) =
        launchResult(success = "Payment voided.") { sales.voidPayment(paymentId, reason) }

    fun voidSale(saleId: String, reason: String) =
        launchResult(success = "Sale voided.") { sales.voidSale(saleId, reason) }

    // --------------------------------------------------------------- catalog
    fun services(businessId: String, activeOnly: Boolean = false): Flow<List<ServiceEntity>> =
        if (activeOnly) db.serviceDao().observeActive(businessId) else db.serviceDao().observeAll(businessId)

    fun products(businessId: String, activeOnly: Boolean = false): Flow<List<ProductEntity>> =
        if (activeOnly) db.productDao().observeActive(businessId) else db.productDao().observeAll(businessId)

    fun customers(businessId: String, query: String = "") = db.customerDao().observe(businessId, query)
    fun customer(id: String): Flow<CustomerEntity?> = db.customerDao().observe(id)
    fun customerSales(customerId: String): Flow<List<SaleRow>> = db.salesDao().observeForCustomer(customerId)
    fun customerPayments(customerId: String): Flow<List<PaymentEntity>> = db.salesDao().observePaymentsForCustomer(customerId)
    fun customerBalance(customerId: String): Flow<Long> = db.salesDao().observeCustomerBalance(customerId)

    fun saveCustomer(customer: CustomerEntity, onSaved: ((String) -> Unit)? = null) = launchResult(success = "Customer saved.") {
        val id = catalog.saveCustomer(customer)
        onSaved?.invoke(id)
    }

    fun saveProduct(product: ProductEntity, isNew: Boolean, onSaved: ((String) -> Unit)? = null) =
        launchResult(success = "Product saved.") {
            inventory.saveProduct(product, isNew)
            onSaved?.invoke(product.id)
        }

    fun purchaseStock(productId: String, qty: Int, unitCost: Long, supplier: String?, note: String?) =
        launchResult(success = "Stock purchase recorded.") { inventory.purchaseStock(productId, qty, unitCost, supplier, note) }

    fun adjustStock(productId: String, delta: Int, reason: String) =
        launchResult(success = "Stock adjusted.") { inventory.adjustStock(productId, delta, reason) }

    fun productMovements(productId: String): Flow<List<InventoryMovementEntity>> = db.movementDao().observeForProduct(productId)

    fun saveService(service: ServiceEntity) = launchResult(success = "Service saved.") { catalog.saveService(service) }

    fun updateBusiness(name: String, phone: String?, address: String?, currency: String, timezone: String) =
        launchResult(success = "Shop settings saved.") { catalog.updateBusiness(name, phone, address, currency, timezone) }

    fun updateProfileSelf(profile: ProfileEntity) =
        launchResult(success = "Profile saved.") { catalog.updateProfileSelf(profile) }

    fun updateNotificationPrefs(profile: ProfileEntity) =
        launchResult(success = "Preferences saved.") { catalog.updateNotificationPrefs(profile) }

    // -------------------------------------------------------------- expenses
    fun expenses(businessId: String, fromMs: Long = 0, toMs: Long = 0): Flow<List<ExpenseRow>> =
        db.expenseDao().observe(businessId, fromMs, toMs)

    suspend fun expensesSnapshot(businessId: String, fromMs: Long, toMs: Long): List<ExpenseEntity> =
        db.expenseDao().range(businessId, fromMs, toMs)

    fun createExpense(category: String, amount: Long, description: String, method: String, dateMs: Long) =
        launchResult(success = "Expense recorded.") { expenses.create(category, amount, description, method, dateMs) }

    fun voidExpense(id: String, reason: String) = launchResult(success = "Expense voided.") { expenses.void(id, reason) }

    // --------------------------------------------------------------- reports
    fun notifications(businessId: String): Flow<List<NotificationRow>> = db.notificationDao().observe(businessId)
    fun auditLogs(businessId: String) = db.auditDao().observe(businessId)
    fun markNotificationRead(id: String) = launchResult(success = null) { catalog.markNotificationRead(id) }
    fun markAllNotificationsRead() = launchResult(success = null) { catalog.markAllNotificationsRead() }

    // --------------------------------------------------------------- team
    fun team(businessId: String): Flow<List<ProfileEntity>> = db.profileDao().observeTeam(businessId)

    suspend fun listEmployeeInvitations(): List<com.puncturepro.data.repository.EmployeeInvitation> = catalog.listEmployeeInvitations()

    fun createEmployeeInvitation(
        email: String, fullName: String, phone: String?, jobTitle: String?, permissions: EmployeePermissions, onCreated: (String) -> Unit = {},
    ) = launchResult(success = "Invitation created. Share the code with your employee.") {
        val id = catalog.createEmployeeInvitation(email, fullName, phone, jobTitle, permissions); onCreated(id)
    }

    fun revokeEmployeeInvitation(invitationId: String, onRevoked: () -> Unit = {}) =
        launchResult(success = "Invitation revoked.") { catalog.revokeEmployeeInvitation(invitationId); onRevoked() }

    // Legacy password employee creation retained server-side for backwards compatibility; ordinary UI uses invitations.
    fun createEmployee(
        email: String, password: String, fullName: String, phone: String?, jobTitle: String?, permissions: EmployeePermissions,
    ) = launchResult(success = "Employee created.") { catalog.createEmployee(email, password, fullName, phone, jobTitle, permissions) }

    fun updateEmployee(profileId: String, permissions: EmployeePermissions) =
        launchResult(success = "Permissions updated.") { catalog.updateEmployee(profileId, permissions); sync.syncNow() }

    fun setEmployeeActive(profileId: String, active: Boolean) =
        launchResult(success = if (active) "Employee reactivated." else "Employee disabled.") { catalog.setEmployeeActive(profileId, active); sync.syncNow() }

    // --------------------------------------------------------------- backup
    fun outboxItems(): Flow<List<OutboxEntity>> = db.outboxDao().observeAll()

    // --------------------------------------------------------------- backup
    suspend fun exportLocalBackup(): ByteArray {
        val businessId = db.businessDao().get()?.id
        return com.puncturepro.data.backup.BackupManager.exportLocalSnapshot(db, businessId)
    }

    // --------------------------------------------------------------- helpers
    fun launchResult(
        success: String?,
        successOnFailureSilent: Boolean = false,
        action: suspend () -> Unit,
    ) {
        viewModelScope.launch {
            _busy.value = true
            try {
                action()
                if (success != null) _events.emit(UiMessage(success))
            } catch (e: com.puncturepro.data.auth.GoogleAuthManager.GoogleAuthException.Cancelled) {
                _events.emit(UiMessage("Google sign-in cancelled."))
            } catch (e: Exception) {
                if (!successOnFailureSilent) _events.emit(UiMessage(e.message ?: "Something went wrong.", isError = true))
                else _events.emit(UiMessage("Check sync status.", isError = true))
            } finally {
                _busy.value = false
            }
        }
    }

    fun notifyError(text: String) { _events.tryEmit(UiMessage(text, isError = true)) }
    fun notify(text: String) { _events.tryEmit(UiMessage(text)) }
}

fun todayRange(): Pair<Long, Long> = Dates.todayStart() to Dates.endOfDay(LocalDate.now(Dates.zone))
fun weekRange(): Pair<Long, Long> {
    val today = LocalDate.now(Dates.zone)
    return Dates.startOfDay(today.minusDays(6)) to Dates.endOfDay(today)
}
fun monthRange(): Pair<Long, Long> {
    val today = LocalDate.now(Dates.zone)
    return Dates.startOfDay(today.withDayOfMonth(1)) to Dates.endOfDay(today)
}
fun allRange(): Pair<Long, Long> = 0L to Long.MAX_VALUE - 1000
fun last30Range(): Pair<Long, Long> {
    val today = LocalDate.now(Dates.zone)
    return Dates.startOfDay(today.minusDays(29)) to Dates.endOfDay(today)
}
