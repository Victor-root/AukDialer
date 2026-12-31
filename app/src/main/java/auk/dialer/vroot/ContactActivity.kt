package auk.dialer.vroot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import auk.dialer.vroot.controller.CallLogViewModel
import auk.dialer.vroot.controller.ContactsViewModel
import auk.dialer.vroot.controller.journal.Journal
import auk.dialer.vroot.controller.util.MainThreadSampler
import auk.dialer.vroot.controller.util.PerfLog
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.controller.util.isAlreadyDefaultDialer
import auk.dialer.vroot.view.components.PrivateContactsLock
import auk.dialer.vroot.view.components.runAnimationsOnSteadyClock
import auk.dialer.vroot.view.screen.AppNavigation
import auk.dialer.vroot.view.theme.AukTheme
import com.ramcosta.composedestinations.spec.Direction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * The page of a contact, or its form, opened by another app: on its own, without the app's main
 * screen under it, and in a task of its own, so the app already open does not come up first. The
 * other app stays on the screen until the contact is loaded, and is what Back returns to.
 */
class ContactActivity : ComponentActivity() {
    private val prefs: PreferenceManager by inject()
    private val contacts: ContactsViewModel by viewModel()
    private val calls: CallLogViewModel by viewModel()
    private var screen by mutableStateOf<Direction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.getBoolean(PreferenceManager.KEY_ONBOARDING_SHOWN, false) || !isAlreadyDefaultDialer(this)) {
            startActivity(Intent(intent).setClass(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        Journal.note { "app: a contact opened by another app, for ${intent.action?.substringAfterLast('.')}" }
        PerfLog.watchFrames(this)
        MainThreadSampler.start()
        runAnimationsOnSteadyClock()
        setContent {
            AukTheme {
                screen?.let { AppNavigation(rememberLoneNavController(onLeft = ::finish), prefs.getInt(PreferenceManager.KEY_TRANSITION_STYLE, 0), it) }
            }
        }
        holdFirstFrame()
        val showsCalls = intent.action == Intent.ACTION_VIEW
        if (showsCalls) calls.fetchLogs()
        lifecycleScope.launch {
            val request = withContext(Dispatchers.IO) { contactRequest(intent) } ?: return@launch finish()
            request.contactId?.let { contacts.prefetchFullContact(it, CONTACT_WAIT_MS) }
            if (showsCalls) withTimeoutOrNull(CALLS_WAIT_MS) { calls.isLoading.first { !it } }
            screen = request.screen
        }
    }

    override fun onStop() {
        super.onStop()
        PrivateContactsLock.lock()
    }

    private fun holdFirstFrame() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (screen == null) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    private companion object {
        const val CONTACT_WAIT_MS = 1_000L
        const val CALLS_WAIT_MS = 500L
    }
}

/** Tells through [onLeft] of its first screen being left, which the navigation has nothing under. */
private class LoneNavController(context: Context, private val onLeft: () -> Unit) : NavHostController(context) {
    init {
        navigatorProvider.addNavigator(ComposeNavigator())
        navigatorProvider.addNavigator(DialogNavigator())
    }

    override fun navigateUp(): Boolean {
        if (previousBackStackEntry != null) return super.navigateUp()
        onLeft()
        return true
    }
}

@Composable
private fun rememberLoneNavController(onLeft: () -> Unit): NavHostController {
    val context = LocalContext.current
    return rememberSaveable(
        saver = Saver<LoneNavController, Bundle>(
            save = { it.saveState() },
            restore = { state -> LoneNavController(context, onLeft).apply { restoreState(state) } }
        )
    ) { LoneNavController(context, onLeft) }
}
