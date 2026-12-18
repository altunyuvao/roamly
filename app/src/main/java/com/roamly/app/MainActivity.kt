package com.roamly.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.roamly.app.data.AppSettings
import com.roamly.app.data.ThemeMode
import javax.inject.Inject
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

    @Inject lateinit var settings: AppSettings

    // Turkish UI even when the phone's language is something else.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLocale())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity (rotation, process restore) was already started with this intent;
        // its one-time code must not be exchanged twice.
        if (savedInstanceState == null) {
            handleAuthDeepLink(intent)
            handlePushIntent(intent)
        }
        com.roamly.app.push.RoamlyMessagingService.ensureChannel(this)
        // Android 13+ asks before an app may show notifications; asked once the user is signed in.
        val notificationPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
        lifecycleScope.launch {
            sessionViewModel.sessionState.collect { state ->
                if (state == com.roamly.app.model.SessionState.SignedIn && android.os.Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        setContent {
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            val dark = when (mode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // Status and navigation bar icons must follow the chosen theme, not the phone's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF),
                        android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b),
                    ) { dark },
                )
                onDispose { }
            }
            RoamlyTheme(darkTheme = dark) {
                RoamlyNavHost(sessionViewModel = sessionViewModel)
            }
        }
    }

    // singleTask: a reset link opened while the app is running arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthDeepLink(intent)
        handlePushIntent(intent)
    }

    private fun handlePushIntent(intent: Intent) {
        val id = intent.getStringExtra(com.roamly.app.push.PushNavigation.EXTRA_PARTNER_ID) ?: return
        // Consumed so a recreated activity does not open the chat again.
        intent.removeExtra(com.roamly.app.push.PushNavigation.EXTRA_PARTNER_ID)
        com.roamly.app.push.PushNavigation.open(id, intent.getStringExtra(com.roamly.app.push.PushNavigation.EXTRA_PARTNER_NAME).orEmpty())
    }

    private fun handleAuthDeepLink(intent: Intent) {
        // Reopening from Recents replays the original intent.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri = intent.data ?: return
        val link = AuthDeepLink.parsePasswordRecovery(uri) ?: return
        sessionViewModel.onPasswordRecoveryLink(link)
    }
}
