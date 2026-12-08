package com.puncturepro.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.StatusChip
import com.puncturepro.ui.theme.Brand
import kotlinx.coroutines.delay

@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(Brand.ink), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark()
            Spacer(Modifier.height(18.dp))
            Text("PUNCTURE SHOP", style = MaterialTheme.typography.titleMedium, color = Brand.muted, letterSpacing = 4.sp)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Brand.accent, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Int = 72) {
    Box(
        modifier.size(size.dp).clip(RoundedCornerShape((size / 3.2f).dp))
            .background(Brush.linearGradient(listOf(Brand.accent, Brand.accent2))).border(1.dp, Brand.stroke, RoundedCornerShape((size / 3.2f).dp)),
        contentAlignment = Alignment.Center,
    ) { Text("P", color = Brand.onAccent, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
}

@Composable
fun GradientBackground(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Brand.ink, Color(0xFF0F172A), Brand.ink)))) { content() }
}

@Composable
fun BootstrapScreen(vm: AppViewModel, email: String?, fullName: String = "", initialInvitationCode: String? = null, onDone: () -> Unit = {}) {
    var branch by rememberSaveable { mutableStateOf(if (initialInvitationCode.isNullOrBlank()) "shop" else "invite") }
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(60); appeared = true }
    val busy by vm.busy.collectAsState()

    AnimatedGradientBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AnimatedVisibility(visible = appeared, enter = fadeIn() + slideInVertically(spring(dampingRatio = .65f, stiffness = Spring.StiffnessMedium)) { it / 4 }) {
                Column(Modifier.fillMaxWidth()) {
                    BrandMark(size = 68); Spacer(Modifier.height(18.dp))
                    Text(if (branch == "shop") "CREATE YOUR SHOP" else "ACCEPT INVITATION", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
                    Spacer(Modifier.height(5.dp))
                    Text(email ?: "Signed in with Google", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BranchButton("Create shop", branch == "shop", Modifier.weight(1f)) { branch = "shop" }
                        BranchButton("Accept invitation", branch == "invite", Modifier.weight(1f)) { branch = "invite" }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (branch == "shop") CreateShopForm(vm, fullName, busy, onDone) else AcceptInvitationForm(vm, fullName, busy, onDone, initialInvitationCode.orEmpty())
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { vm.signOut() }, modifier = Modifier.fillMaxWidth()) { Text("Use a different Google account", color = Brand.muted) }
                }
            }
        }
    }
}

@Composable
private fun BranchButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Pressable(modifier, RoundedCornerShape(14.dp), onClick = onClick) {
        Box(Modifier.fillMaxWidth().background(if (selected) Brand.accentSoft else Brand.panelStrong).padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) Brand.accent else Brand.muted)
        }
    }
}

@Composable
private fun CreateShopForm(vm: AppViewModel, initialOwnerName: String, busy: Boolean, onDone: () -> Unit) {
    var shopName by rememberSaveable { mutableStateOf("") }
    var ownerName by rememberSaveable(initialOwnerName) { mutableStateOf(initialOwnerName) }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.fillMaxWidth(), accented = true, padding = 18.dp) {
        Field(shopName, { shopName = it; error = null }, "Shop name", required = true)
        Spacer(Modifier.height(9.dp)); Field(ownerName, { ownerName = it; error = null }, "Owner name", required = true)
        Spacer(Modifier.height(9.dp)); Field(phone, { phone = it }, "Phone number (optional)", keyboardType = KeyboardType.Phone)
        Spacer(Modifier.height(9.dp)); Field(address, { address = it }, "Shop address (optional)")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Currency", style = MaterialTheme.typography.bodySmall, color = Brand.muted); StatusChip("QAR", Brand.accent) }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Default language", style = MaterialTheme.typography.bodySmall, color = Brand.muted); Text("English", style = MaterialTheme.typography.bodySmall, color = Brand.text) }
        error?.let { Spacer(Modifier.height(9.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                when {
                    shopName.isBlank() -> error = "What is your shop called?"
                    ownerName.isBlank() -> error = "What should we call you?"
                    else -> { vm.createMyShop(shopName, ownerName, phone.ifBlank { null }, address.ifBlank { null }); onDone() }
                }
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp),
        ) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Create My Shop") }
    }
}

@Composable
private fun AcceptInvitationForm(vm: AppViewModel, initialName: String, busy: Boolean, onDone: () -> Unit, initialInvitationCode: String = "") {
    var invitationCode by rememberSaveable(initialInvitationCode) { mutableStateOf(initialInvitationCode) }
    var fullName by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var error by remember { mutableStateOf<String?>(null) }
    GlassCard(Modifier.fillMaxWidth(), padding = 18.dp) {
        Text("Your owner will send you a secure invitation code or invitation link.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
        Spacer(Modifier.height(12.dp)); Field(invitationCode, { invitationCode = it; error = null }, "Invitation code", required = true)
        Spacer(Modifier.height(9.dp)); Field(fullName, { fullName = it; error = null }, "Your name", required = true)
        Spacer(Modifier.height(10.dp)); Text("You'll join an existing shop with only the permissions your owner grants. You cannot assign yourself owner.", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
        error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                when {
                    invitationCode.isBlank() -> error = "Enter your invitation code."
                    fullName.isBlank() -> error = "Your name is required."
                    else -> { vm.claimInvitation(invitationCode, fullName); onDone() }
                }
            },
            enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp),
        ) { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Accept Invitation") }
    }
}

@Composable
fun GlassField(
    value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, singleLine: Boolean = true, placeholder: String? = null,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, modifier = modifier, label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = icon?.let { { Icon(it, null, tint = Brand.muted, modifier = Modifier.size(18.dp)) } },
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType), singleLine = singleLine, shape = RoundedCornerShape(16.dp), colors = glassFieldColors(),
    )
}

@Composable
private fun Field(value: String, onValueChange: (String) -> Unit, label: String, required: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text) =
    GlassField(value, onValueChange, if (required) label else label, keyboardType = keyboardType)

@Composable
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Brand.text, unfocusedTextColor = Brand.text, focusedContainerColor = Brand.panelStrong, unfocusedContainerColor = Brand.panel,
    focusedBorderColor = Brand.accent, unfocusedBorderColor = Brand.stroke, cursorColor = Brand.accent, focusedLabelColor = Brand.accent,
    unfocusedLabelColor = Brand.muted, focusedPlaceholderColor = Brand.muted, unfocusedPlaceholderColor = Brand.muted,
)
