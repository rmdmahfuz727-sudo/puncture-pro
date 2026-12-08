package com.puncturepro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.puncturepro.data.local.BusinessEntity
import com.puncturepro.data.local.ProfileEntity
import com.puncturepro.data.local.Roles
import com.puncturepro.data.repository.AuthState
import com.puncturepro.ui.screens.AuditScreen
import com.puncturepro.ui.screens.BackupScreen
import com.puncturepro.ui.screens.BootstrapScreen
import com.puncturepro.ui.screens.CustomerDetailScreen
import com.puncturepro.ui.screens.CustomerEditorScreen
import com.puncturepro.ui.screens.CustomersScreen
import com.puncturepro.ui.screens.DashboardScreen
import com.puncturepro.ui.screens.EmployeesScreen
import com.puncturepro.ui.screens.ExpensesScreen
import com.puncturepro.ui.screens.GradientBackground
import com.puncturepro.ui.screens.InventoryScreen
import com.puncturepro.ui.screens.GoogleLoginScreen
import com.puncturepro.ui.screens.ConnectionErrorScreen
import com.puncturepro.ui.screens.MoreScreen
import com.puncturepro.ui.screens.NotificationsScreen
import com.puncturepro.ui.screens.ProductEditorScreen
import com.puncturepro.ui.screens.ReportsScreen
import com.puncturepro.ui.screens.SaleComposerScreen
import com.puncturepro.ui.screens.SaleDetailScreen
import com.puncturepro.ui.screens.SalesScreen
import com.puncturepro.ui.screens.SettingsScreen
import com.puncturepro.ui.screens.SplashScreen
import com.puncturepro.ui.screens.SyncScreen
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.theme.PunctureTheme

@Composable
fun AppRoot(invitationCode: String? = null) {
    PunctureTheme {
        val vm: AppViewModel = hiltViewModel()
        val snackbar = remember { SnackbarHostState() }

        LaunchedEffect(Unit) {
            vm.events.collect { event -> snackbar.showSnackbar(event.text) }
        }

        val authState by vm.authState.collectAsStateWithLifecycle()
        Box(Modifier.fillMaxSize()) {
            when (val state = authState) {
                is AuthState.Loading -> SplashScreen()
                is AuthState.SignedOut -> {
                    if (!state.serverConfigured) {
                        val hints = listOfNotNull(
                            if (com.puncturepro.BuildConfig.SUPABASE_URL.isBlank()) "SUPABASE_URL" else null,
                            if (com.puncturepro.BuildConfig.SUPABASE_ANON_KEY.isBlank()) "SUPABASE_ANON_KEY" else null,
                            if (com.puncturepro.BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) "GOOGLE_WEB_CLIENT_ID" else null,
                            "Enable Google in Supabase authentication",
                            "Add matching Google OAuth clients + Android certificate",
                        )
                        ConnectionErrorScreen(message = state.message, developerHints = hints, onRetry = { vm.launchResult(success = null) { vm.auth.initialize() } })
                    } else GoogleLoginScreen(vm, state.message)
                }
                is AuthState.NeedsBusiness -> BootstrapScreen(vm, email = state.email, fullName = state.fullName, initialInvitationCode = invitationCode)
                is AuthState.Ready -> ReadyShell(vm, state.profile, snackbar)
            }
            SnackbarHost(
                snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp),
            )
        }
    }
}

@Composable
private fun ReadyShell(vm: AppViewModel, profile: ProfileEntity, snackbar: SnackbarHostState) {
    val business by vm.business.collectAsStateWithLifecycle()
    val b = business
    if (b == null) { SplashScreen(); return }
    MainShell(vm, profile, b, snackbar)
}

private data class NavItem(val route: String, val label: String, val icon: ImageVector)

private val navItems = listOf(
    NavItem("dashboard", "Dashboard", Icons.Filled.Dashboard),
    NavItem("sales", "Sales", Icons.Filled.Receipt),
    NavItem("customers", "Customers", Icons.Filled.People),
    NavItem("inventory", "Inventory", Icons.Filled.Inventory),
    NavItem("more", "More", Icons.Filled.MoreHoriz),
)

private val secondaryRoots = setOf("expenses", "reports", "employees", "notifications", "settings", "sync", "backup", "audit")

@Composable
fun MainShell(vm: AppViewModel, profile: ProfileEntity, business: BusinessEntity, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "dashboard"
    val currentRoot = when {
        currentRoute == "dashboard" -> "dashboard"
        currentRoute.startsWith("sales") -> "sales"
        currentRoute.startsWith("customers") -> "customers"
        currentRoute.startsWith("inventory") -> "inventory"
        else -> "more"
    }

    val backdrop = rememberLayerBackdrop()

    fun navigateRoot(route: String) {
        navController.navigate(route) {
            popUpTo("dashboard") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun navigate(route: String) { navController.navigate(route) }

    val view = LocalView.current

    Box(Modifier.fillMaxSize().background(Brand.ink)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            GradientBackground {
                Box(Modifier.fillMaxSize()) {
                    NavHost(navController, startDestination = "dashboard", modifier = Modifier.fillMaxSize()) {
                            composable("dashboard") { DashboardScreen(vm, business, profile, onNavigate = ::navigate) }
                            composable("sales") { SalesScreen(vm, business, onNavigate = ::navigate) }
                            composable("sales/new") {
                                SaleComposerScreen(
                                    vm, business, profile,
                                    onDone = { id ->
                                        navController.navigate("sales/detail/$id") { popUpTo("sales") }
                                    },
                                    onCancel = { navController.popBackStack() },
                                )
                            }
                            composable("sales/detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                                val id = entry.arguments?.getString("id") ?: return@composable
                                SaleDetailScreen(vm, business, profile, id, onBack = { navController.popBackStack() })
                            }
                            composable("customers") { CustomersScreen(vm, business, profile, onNavigate = ::navigate, onAdd = { navigate("customers/new") }) }
                            composable("customers/new") {
                                CustomerEditorScreen(vm, business, profile, onDone = { navController.popBackStack() }, onCancel = { navController.popBackStack() })
                            }
                            composable("customers/detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                                val id = entry.arguments?.getString("id") ?: return@composable
                                CustomerDetailScreen(vm, business, profile, id, onNavigate = ::navigate, onBack = { navController.popBackStack() })
                            }
                            composable("inventory") {
                                InventoryScreen(vm, business, profile, onEditProduct = { id -> navigate("inventory/editor/$id") }, onAddProduct = { navigate("inventory/editor/new") })
                            }
                            composable("inventory/editor/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                                val id = entry.arguments?.getString("id")
                                ProductEditorScreen(
                                    vm, business, profile,
                                    productId = id?.takeUnless { it == "new" },
                                    onDone = { navController.popBackStack() },
                                    onCancel = { navController.popBackStack() },
                                )
                            }
                            composable("expenses") { ExpensesScreen(vm, business, profile) }
                            composable("reports") {
                                if (profile.isOwner || profile.canViewReports) ReportsScreen(vm, business, profile)
                                else com.puncturepro.ui.EmptyState("Reports are restricted. Ask the owner for access.")
                            }
                            composable("employees") {
                                if (profile.role == Roles.OWNER) EmployeesScreen(vm, business, profile)
                                else com.puncturepro.ui.EmptyState("Only the owner can manage employees.")
                            }
                            composable("notifications") { NotificationsScreen(vm, business, onNavigate = ::navigate) }
                            composable("settings") { SettingsScreen(vm, business, profile, onNavigate = ::navigate) }
                            composable("sync") { SyncScreen(vm, business, profile) }
                            composable("backup") {
                                if (profile.isOwner) BackupScreen(vm, business, profile)
                                else com.puncturepro.ui.EmptyState("Backup is restricted to the owner.")
                            }
                            composable("audit") {
                                if (profile.isOwner) AuditScreen(vm, business, profile, onBack = { navController.popBackStack() })
                                else com.puncturepro.ui.EmptyState("Audit is restricted to the owner.")
                            }
                            composable("more") { MoreScreen(vm, business, profile, onNavigate = ::navigate) }
                    }
                }
            }
        }

        GlassBottomBar(
            backdrop = backdrop,
            selected = currentRoot,
            onSelect = { route ->
                view.tick()
                navigateRoot(route)
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
fun GlassBottomBar(backdrop: Backdrop, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = remember { Capsule() }
    Box(
        modifier
            .padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
            .navigationBarsPadding()
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .drawBackdrop(
                backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(18f)
                    lens(28f, 28f)
                },
                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.14f)) },
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            navItems.forEach { item ->
                BottomItem(item, item.route == selected, onClick = { onSelect(item.route) })
            }
        }
    }
}

@Composable
private fun RowScope.BottomItem(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    Pressable(Modifier.weight(1f), Capsule(), onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val color = if (selected) Brand.accent else Brand.muted
            Icon(item.icon, contentDescription = item.label, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(3.dp))
            Text(item.label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        }
    }
}

