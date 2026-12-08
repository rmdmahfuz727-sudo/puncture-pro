package com.puncturepro.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puncturepro.BuildConfig
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.theme.Brand
import kotlinx.coroutines.delay

@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(Brand.ink), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BrandMark()
            Spacer(Modifier.height(18.dp))
            Text("PUNCTURE PRO", style = MaterialTheme.typography.titleMedium, color = Brand.muted, letterSpacing = 4.sp)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Brand.accent, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Int = 72) {
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3.2f).dp))
            .background(Brush.linearGradient(listOf(Brand.accent, Brand.accent2)))
            .border(1.dp, Brand.stroke, RoundedCornerShape((size / 3.2f).dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Inventory2, null, tint = Brand.onAccent, modifier = Modifier.size((size / 1.9f).dp))
    }
}

@Composable
fun GradientBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(
                    Brand.ink,
                    Color(0xFF0F172A),
                    Brand.ink,
                ),
            ),
        ),
    ) { content() }
}

@Composable
fun SetupScreen(onContinueOffline: (() -> Unit)? = null) {
    GradientBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BrandMark(size = 88)
            Spacer(Modifier.height(24.dp))
            Text("PUNCTURE PRO", style = MaterialTheme.typography.displaySmall, color = Brand.text)
            Text("Tyre shop management", style = MaterialTheme.typography.bodyMedium, color = Brand.muted)
            Spacer(Modifier.height(32.dp))
            com.puncturepro.ui.GlassCard(Modifier.fillMaxWidth()) {
                Text("Connect your shop", style = MaterialTheme.typography.titleLarge, color = Brand.text)
                Spacer(Modifier.height(10.dp))
                Text(
                    "This build has no server configured. The app stays honest and never pretends " +
                        "the cloud is connected. Rebuild with your project credentials:",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.muted,
                )
                Spacer(Modifier.height(14.dp))
                CodeBlock(
                    """
                    ./gradlew :app:assembleShopRelease \
                      -PSUPABASE_URL="https://<project>.supabase.co" \
                      -PSUPABASE_ANON_KEY="<anon-key>"
                    """.trimIndent(),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Steps:\n1. Create a Supabase project.\n2. Apply supabase/migrations (0001→0004).\n" +
                        "3. Rebuild this app with the project URL + anon key.\n4. Sign in and create your shop.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.muted,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Only the anon key is embedded. Never put the service-role key in the app.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.amber,
                )
            }
        }
    }
}

@Composable
fun CodeBlock(text: String) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), color = Brand.accent)
    }
}

@Composable
fun LoginScreen(vm: AppViewModel, message: String?, serverConfigured: Boolean) {
    if (!serverConfigured) { SetupScreen(); return }

    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var showCreate by rememberSaveable { mutableStateOf(false) }
    var appeared by remember { mutableStateOf(false) }
    val isOwnerEdition = BuildConfig.EDITION == "owner"
    LaunchedEffect(Unit) { delay(50); appeared = true }

    GradientBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AnimatedVisibility(visible = appeared, enter = fadeIn() + slideInVertically(spring()) { it / 4 }) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BrandMark(size = 84)
                    Spacer(Modifier.height(18.dp))
                    Text("PUNCTURE PRO", style = MaterialTheme.typography.titleMedium, color = Brand.accent, letterSpacing = 3.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isOwnerEdition) "Puncture Pro Owner" else "Puncture Pro Shop",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Brand.text,
                    )
                    Text(
                        if (isOwnerEdition) "Owner dashboard, every sale, every number." else "The shop counter, fast and accurate.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Brand.muted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))

                    GlassField(email, { email = it }, "Email", keyboardType = KeyboardType.Email, icon = Icons.Filled.Person)
                    Spacer(Modifier.height(10.dp))
                    GlassField(password, { password = it }, "Password", password = true, icon = Icons.Filled.Lock)
                    Spacer(Modifier.height(10.dp))

                    (localError ?: message)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.danger, modifier = Modifier.padding(vertical = 4.dp))
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            when {
                                email.isBlank() || !email.contains('@') -> localError = "Enter your email address."
                                password.isEmpty() -> localError = "Enter your password."
                                else -> { localError = null; vm.signIn(email, password) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand.accent, contentColor = Brand.onAccent),
                    ) { Text("Sign in", style = MaterialTheme.typography.titleSmall) }

                    if (isOwnerEdition) {
                        TextButton(onClick = { showCreate = !showCreate; localError = null }) {
                            Text(if (showCreate) "Back to sign in" else "New shop? Create owner account", color = Brand.accent)
                        }
                    } else {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Employee accounts are created by your shop owner.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.muted,
                        )
                    }
                }
            }

            if (showCreate && isOwnerEdition) {
                Spacer(Modifier.height(8.dp))
                CreateAccountSection(vm, email, password) { newEmail, newPassword ->
                    vm.signUp(newEmail, newPassword)
                }
            }
        }
    }
}

@Composable
private fun CreateAccountSection(vm: AppViewModel, email: String, password: String, onCreate: (String, String) -> Unit) {
    var createEmail by rememberSaveable { mutableStateOf(email) }
    var createPassword by rememberSaveable { mutableStateOf(password) }
    com.puncturepro.ui.GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Create owner account", style = MaterialTheme.typography.titleMedium, color = Brand.text)
        Spacer(Modifier.height(12.dp))
        GlassField(createEmail, { createEmail = it }, "Email", keyboardType = KeyboardType.Email)
        Spacer(Modifier.height(8.dp))
        GlassField(createPassword, { createPassword = it }, "Password (8+ characters)", password = true)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onCreate(createEmail, createPassword) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Create account") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BootstrapScreen(vm: AppViewModel, email: String?, onDone: () -> Unit = {}) {
    var shopName by rememberSaveable { mutableStateOf("") }
    var ownerName by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf("QAR") }
    var timezone by rememberSaveable { mutableStateOf(java.util.TimeZone.getDefault().id.ifBlank { "Asia/Qatar" }) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }

    val currencies = listOf("QAR", "AED", "SAR", "USD", "EUR", "GBP", "INR", "PKR", "BDT", "EGP", "TRY")

    GradientBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BrandMark(size = 76)
            Spacer(Modifier.height(18.dp))
            Text("Set up your shop", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            if (email != null) { Spacer(Modifier.height(4.dp)); Text(email, style = MaterialTheme.typography.bodySmall, color = Brand.muted) }
            Spacer(Modifier.height(20.dp))
            com.puncturepro.ui.GlassCard(Modifier.fillMaxWidth()) {
                GlassField(shopName, { shopName = it }, "Shop name", icon = Icons.Filled.Store)
                Spacer(Modifier.height(10.dp))
                GlassField(ownerName, { ownerName = it }, "Your name", icon = Icons.Filled.Person)
                Spacer(Modifier.height(10.dp))
                ExposedDropdownMenuBox(expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = currency,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Currency") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                        colors = glassFieldColors(),
                    )
                    ExposedDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                        currencies.forEach { c ->
                            DropdownMenuItem(text = { Text(c) }, onClick = { currency = c; expanded = false })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                GlassField(timezone, { timezone = it }, "Timezone", icon = Icons.Filled.Build)
                error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = Brand.danger, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        when {
                            shopName.isBlank() -> error = "What is your shop called?"
                            ownerName.isBlank() -> error = "What should we call you?"
                            else -> { error = null; vm.bootstrapBusiness(shopName, ownerName, currency, timezone); onDone() }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text("Create shop") }
            }
        }
    }
}

@Composable
fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    singleLine: Boolean = true,
    placeholder: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = icon?.let { { Icon(it, null, tint = Brand.muted, modifier = Modifier.size(18.dp)) } },
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        singleLine = singleLine,
        shape = RoundedCornerShape(16.dp),
        colors = glassFieldColors(),
    )
}

@Composable
fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Brand.text,
    unfocusedTextColor = Brand.text,
    focusedContainerColor = Brand.panelStrong,
    unfocusedContainerColor = Brand.panel,
    focusedBorderColor = Brand.accent,
    unfocusedBorderColor = Brand.stroke,
    cursorColor = Brand.accent,
    focusedLabelColor = Brand.accent,
    unfocusedLabelColor = Brand.muted,
    focusedPlaceholderColor = Brand.muted,
    unfocusedPlaceholderColor = Brand.muted,
)
