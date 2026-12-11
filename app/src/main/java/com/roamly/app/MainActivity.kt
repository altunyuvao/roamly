package com.roamly.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.roamly.app.data.auth.AuthDeepLink
import com.roamly.app.navigation.RoamlyNavHost
import com.roamly.app.navigation.SessionViewModel
import com.roamly.app.ui.theme.RoamlyTheme
import com.roamly.app.util.withAppLocale
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val sessionViewModel: SessionViewModel by viewModels()

    // Turkish UI even when the phone's language is something else.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity (rotation, process restore) was already started with this intent;
        // its one-time code must not be exchanged twice.
        if (savedInstanceState == null) handleAuthDeepLink(intent)
        setContent {
            RoamlyTheme {
                RoamlyNavHost(sessionViewModel = sessionViewModel)
            }
        }
    }

    // singleTask: a reset link opened while the app is running arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
    }

    private fun handleAuthDeepLink(intent: Intent) {
        // Reopening from Recents replays the original intent.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri = intent.data ?: return
        val link = AuthDeepLink.parsePasswordRecovery(uri) ?: return
        sessionViewModel.onPasswordRecoveryLink(link)
    }
}
