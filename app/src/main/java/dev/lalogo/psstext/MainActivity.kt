package dev.lalogo.psstext

import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.widget.Toast
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import dev.lalogo.psstext.data.AppSettings
import dev.lalogo.psstext.data.SettingsRepository
import dev.lalogo.psstext.ingest.SharedAudio
import dev.lalogo.psstext.notify.Notifier
import dev.lalogo.psstext.ui.nav.AppDestination
import dev.lalogo.psstext.ui.nav.AppNav
import dev.lalogo.psstext.ui.share.SharePickChatSheet
import dev.lalogo.psstext.ui.theme.PsstextTheme
import dev.lalogo.psstext.ui.theme.applyNightMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val settings: SettingsRepository by inject()
    private var sharedUris by mutableStateOf<List<Uri>>(emptyList())
    private var openNote by mutableStateOf<AppDestination.Chat?>(null)
    private var unlocked by mutableStateOf(false)
    private var lockOn = false
    /** Goes up each time the app locks: the lock screen asks again on every return, also when the user dismissed the last prompt. */
    private var locks by mutableIntStateOf(0)
    private var noScreenLock by mutableStateOf(false)

    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        holdSplash()
        setContent {
            val s by settings.settings.collectAsState(initial = null)
            s?.let {
                ready = true
                Content(it)
            }
        }
    }

    /** The system splash screen stays until the settings load: no empty frame between the splash and the first screen. */
    private fun holdSplash() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
    }

    @Composable
    private fun Content(s: AppSettings) {
        // A lock turned on in Settings arms when the app leaves the screen, not at once: the user is already in.
        LaunchedEffect(s.appLock) {
            if (!s.appLock) unlocked = true
            lockOn = s.appLock
            hideInRecents(s.appLock)
        }
        LaunchedEffect(s.appearance.mode) { applyNightMode(this@MainActivity, s.appearance.mode) }
        // The lock screen replaces the app, so no text stays behind it. The holder keeps the open screens and the text being edited.
        val screens = rememberSaveableStateHolder()
        PsstextTheme(s.appearance) {
            if (s.appLock && !unlocked) LockScreen() else screens.SaveableStateProvider("app") { App(s.onboardingDone) }
        }
    }

    @Composable
    private fun App(onboardingDone: Boolean) {
        val backStack = rememberNavBackStack(if (onboardingDone) AppDestination.Home() else AppDestination.Onboarding)
        LaunchedEffect(openNote) { openNote?.let { open(backStack, it); openNote = null } }
        // UI Automator finds Compose test tags as resource IDs.
        Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) { AppNav(backStack) }
        if (sharedUris.isNotEmpty()) {
            SharePickChatSheet(uris = sharedUris, onDone = { chatId -> sharedUris = emptyList(); open(backStack, AppDestination.Chat(chatId)) }, onDismiss = { sharedUris = emptyList() })
        }
    }

    /** Android 12 has no API for Recents only: the secure flag also blocks screenshots there. */
    private fun hideInRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else {
            window.setFlags(if (hide) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun open(backStack: NavBackStack<NavKey>, d: AppDestination.Chat) {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (backStack.firstOrNull() is AppDestination.Onboarding) return
        backStack.add(d)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    // The lock comes back each time the app leaves the screen.
    override fun onStop() {
        super.onStop()
        if (lockOn) {
            unlocked = false
            locks++
        }
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> share(intent, listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)))
            Intent.ACTION_SEND_MULTIPLE -> share(intent, IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull())
            Notifier.ACTION_OPEN_NOTE -> openNote = AppDestination.Chat(
                intent.getLongExtra(Notifier.EXTRA_CHAT, -1).takeIf { it >= 0 },
                intent.getLongExtra(Notifier.EXTRA_NOTE, -1).takeIf { it >= 0 },
            )
        }
    }

    /** An audio type goes to the chat picker at once. A generic type needs a look at the file, off the main thread (I61, I62). */
    private fun share(intent: Intent, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val type = intent.type
        if (SharedAudio.isAudioType(type)) {
            sharedUris = uris
            return
        }
        lifecycleScope.launch {
            val audio = withContext(Dispatchers.IO) { uris.filter { SharedAudio.accepts(applicationContext, type, it) } }
            if (audio.isEmpty()) Toast.makeText(this@MainActivity, R.string.share_not_audio, Toast.LENGTH_LONG).show() else sharedUris = audio
        }
    }

    /** With no PIN, pattern or password the system prompt fails with no message. The lock stays on: the user must set a screen lock. */
    private fun authenticate() {
        noScreenLock = !getSystemService(KeyguardManager::class.java).isDeviceSecure
        if (noScreenLock) return
        BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.lock_title))
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            })
    }

    @Composable
    private fun LockScreen() {
        // The system rejects a prompt from an app that is not resumed.
        LaunchedEffect(locks) { lifecycle.withResumed { authenticate() } }
        Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(R.drawable.ic_lock), null)
                Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
                if (noScreenLock) {
                    Text(stringResource(R.string.lock_no_screen_lock), modifier = Modifier.padding(bottom = 16.dp).testTag("lock_no_screen_lock"), textAlign = TextAlign.Center)
                    Button(onClick = { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }, modifier = Modifier.testTag("lock_settings")) { Text(stringResource(R.string.lock_open_settings)) }
                } else {
                    Button(onClick = ::authenticate, modifier = Modifier.testTag("unlock")) { Text(stringResource(R.string.lock_unlock)) }
                }
            }
        }
    }
}
