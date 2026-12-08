package com.puncturepro.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.puncturepro.BuildConfig
import com.puncturepro.R
import com.puncturepro.ui.AppViewModel
import com.puncturepro.ui.GlassCard
import com.puncturepro.ui.Pressable
import com.puncturepro.ui.theme.Brand
import com.puncturepro.ui.tick
import kotlinx.coroutines.delay

private const val PRIVACY_URL = "https://github.com/rmdmahfuz727-sudo/puncture-pro/blob/main/docs/PRIVACY_POLICY.md"
private const val TERMS_URL = "https://github.com/rmdmahfuz727-sudo/puncture-pro/blob/main/docs/TERMS.md"

/** Real Google authentication. No backend setup or secrets are shown to users. */
@Composable
fun GoogleLoginScreen(vm: AppViewModel, message: String? = null, onRetry: () -> Unit = {}) {
    val context = LocalContext.current
    val view = LocalView.current
    val uriHandler = LocalUriHandler.current
    val busy by vm.busy.collectAsState()
    var appeared by remember { mutableStateOf(false) }
    var showSwitchAccount by remember { mutableStateOf(false) }
    var localError by remember(message) { mutableStateOf<String?>(message?.takeIf { it.isNotBlank() }) }

    LaunchedEffect(Unit) { delay(80); appeared = true }

    AnimatedGradientBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AnimatedVisibility(visible = appeared, enter = fadeIn(tween(450)) + slideInVertically(spring(dampingRatio = .65f, stiffness = Spring.StiffnessLow)) { it / 4 }) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BrandMark(size = 92)
                    Spacer(Modifier.height(22.dp))
                    Text("Puncture Shop", style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.6).sp), color = Brand.text, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(5.dp))
                    Text("Smart Tyre Shop Management", style = MaterialTheme.typography.bodyMedium, color = Brand.muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(26.dp))

                    GlassCard(Modifier.fillMaxWidth(), accented = true, shape = RoundedCornerShape(30.dp), padding = 24.dp) {
                        Text("Welcome back", style = MaterialTheme.typography.headlineSmall, color = Brand.text)
                        Spacer(Modifier.height(5.dp))
                        Text("Sign in securely and pick up where you left off.", style = MaterialTheme.typography.bodySmall, color = Brand.muted)
                        Spacer(Modifier.height(22.dp))

                        if (busy) {
                            Column(Modifier.fillMaxWidth().height(54.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(Modifier.size(25.dp), color = Brand.accent, strokeWidth = 2.5.dp)
                                Spacer(Modifier.height(9.dp))
                                Text("Connecting securely…", style = MaterialTheme.typography.labelMedium, color = Brand.muted)
                            }
                        } else {
                            Pressable(Modifier.fillMaxWidth(), RoundedCornerShape(17.dp), onClick = {
                                view.tick(strong = true); localError = null; vm.signInWithGoogle(context)
                            }) {
                                Row(
                                    Modifier.fillMaxWidth().height(54.dp).background(Brand.text).padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(painterResource(R.drawable.ic_google), null, tint = Color.Unspecified, modifier = Modifier.size(21.dp))
                                    Spacer(Modifier.width(11.dp))
                                    Text("Continue with Google", color = Brand.ink, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Spacer(Modifier.height(13.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Shield, null, tint = Brand.accent, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Secure authentication · protected access", style = MaterialTheme.typography.labelSmall, color = Brand.muted)
                        }

                        localError?.let { error ->
                            Spacer(Modifier.height(14.dp))
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Brand.danger.copy(alpha = .11f)).padding(11.dp)) {
                                Text(error, style = MaterialTheme.typography.bodySmall, color = Brand.danger, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                    TextButton(onClick = { localError = null; onRetry(); vm.signInWithGoogle(context) }) {
                                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)); Text("Try again", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(15.dp))
                        TextButton(onClick = { vm.switchGoogleAccount(context); showSwitchAccount = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text(if (showSwitchAccount) "Choose a different Google account" else "Use another Google account", style = MaterialTheme.typography.labelMedium, color = Brand.muted)
                        }
                    }

                    Spacer(Modifier.height(22.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TextButton(onClick = { runCatching { uriHandler.openUri(PRIVACY_URL) } }) { Text("Privacy policy", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                        Text("·", color = Brand.muted)
                        TextButton(onClick = { runCatching { uriHandler.openUri(TERMS_URL) } }) { Text("Terms & conditions", style = MaterialTheme.typography.labelSmall, color = Brand.muted) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(if (BuildConfig.EDITION == "owner") "Owner access" else "Shop access", style = MaterialTheme.typography.labelSmall, color = Brand.muted.copy(alpha = .7f))
                }
            }
        }
    }
}

/** Polished connection error. Technical/backend setup is debug-only. */
@Composable
fun ConnectionErrorScreen(
    message: String? = null,
    developerHints: List<String> = emptyList(),
    onRetry: () -> Unit,
) {
    val showDeveloperDetails = BuildConfig.DEBUG
    AnimatedGradientBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            BrandMark(size = 78)
            Spacer(Modifier.height(18.dp))
            Text("Puncture Shop", style = MaterialTheme.typography.headlineMedium, color = Brand.text)
            Spacer(Modifier.height(18.dp))
            GlassCard(Modifier.fillMaxWidth(), padding = 20.dp) {
                Text(if (showDeveloperDetails) "Developer configuration required" else "Connection error", style = MaterialTheme.typography.titleLarge, color = Brand.text)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (showDeveloperDetails) "The app can't reach Google/Supabase yet. We won't pretend login or cloud sync works." else "We can't connect securely right now. Check your internet connection and try again.",
                    style = MaterialTheme.typography.bodyMedium, color = Brand.muted,
                )
                if (showDeveloperDetails) message?.let { Spacer(Modifier.height(10.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.danger) }
                if (showDeveloperDetails && developerHints.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .25f)).padding(12.dp)) {
                        Text("Developer checklist", style = MaterialTheme.typography.labelMedium, color = Brand.accent)
                        developerHints.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = Brand.muted, modifier = Modifier.padding(top = 4.dp)) }
                        Text("No secrets are displayed here.", style = MaterialTheme.typography.labelSmall, color = Brand.muted, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text("Retry") }
            }
        }
    }
}

@Composable
fun AnimatedGradientBackground(content: @Composable BoxScope.() -> Unit) {
    val infinite = rememberInfiniteTransition(label = "ambient")
    val shift by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(9000), RepeatMode.Reverse), label = "shift")
    val pulse by infinite.animateFloat(.82f, 1.12f, infiniteRepeatable(tween(5200), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.fillMaxSize().background(Brand.ink)) {
        Box(
            Modifier.offset(x = (-110 + shift * 45).dp, y = (-120 + shift * 35).dp).size(330.dp).scale(pulse).alpha(.34f).clip(CircleShape)
                .background(Brand.accent.copy(alpha = .26f)),
        )
        Box(
            Modifier.align(Alignment.BottomEnd).offset(x = (85 - shift * 35).dp, y = (95 - shift * 30).dp).size(290.dp).scale(2f - pulse).alpha(.3f).clip(CircleShape)
                .background(Brand.accent2.copy(alpha = .24f)),
        )
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Brand.ink.copy(alpha = .45f), Brand.inkSoft, Brand.ink.copy(alpha = .96f)))),
        )
        content()
    }
}
