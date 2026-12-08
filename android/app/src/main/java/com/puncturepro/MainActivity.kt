package com.puncturepro

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.puncturepro.ui.AppRoot
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var invitationCode by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        invitationCode = invitationCodeFrom(intent)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { AppRoot(invitationCode = invitationCode) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { invitationCode = invitationCodeFrom(intent) }
    }

    private fun invitationCodeFrom(intent: Intent?): String? {
        val uri = intent?.data ?: return null
        if (uri.scheme != "puncturepro") return null
        return when (uri.host) {
            "invite", "invitation" -> uri.lastPathSegment ?: uri.getQueryParameter("code") ?: uri.getQueryParameter("invitation")
            else -> uri.getQueryParameter("invitation") ?: uri.getQueryParameter("code")
        }?.trim()?.ifBlank { null }
    }
}
