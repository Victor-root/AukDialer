package auk.dialer.vroot.view.components

import com.kyant.backdrop.Backdrop
import android.content.Intent
import android.telecom.Call
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.CallService
import auk.dialer.vroot.controller.callbubble.CallBubble
import auk.dialer.vroot.controller.util.LauncherIconManager
import auk.dialer.vroot.controller.util.PreferenceManager
import auk.dialer.vroot.view.screen.formatDuration
import auk.dialer.vroot.view.theme.LocalAccentBarColor
import auk.dialer.vroot.view.theme.LocalOnAccentBarColor
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds

/** A bar telling a call is in progress while the app is shown, opening the call screen on tap. Glass over [glassBackdrop]. */
@Composable
fun OngoingCallBanner(modifier: Modifier = Modifier, glassBackdrop: Backdrop? = null) {
    val session by CallService.currentCallSession.collectAsState()
    val callBubble = koinInject<CallBubble>()
    val settingsState by koinInject<PreferenceManager>().settingsChanged.collectAsState()
    val state = session?.state
    // The floating bubble already says so, and does more.
    val inBubble = remember(state, settingsState) { state != null && callBubble.shows(state) }
    val ongoing = state != null && state != Call.STATE_DISCONNECTED && !inBubble
    val connectTime = session?.connectTimeMillis ?: 0L

    AnimatedVisibility(
        visible = ongoing,
        modifier = modifier,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        val context = LocalContext.current
        val launcherIconManager = koinInject<LauncherIconManager>()
        val label = stringResource(if (state == Call.STATE_RINGING) R.string.call_status_incoming else R.string.notif_active_call)

        val elapsed = rememberCallSeconds(connectTime)

        val accent = LocalAccentBarColor.current
        Surface(
            color = glassContainerColor(glassBackdrop, accent),
            contentColor = LocalOnAccentBarColor.current,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MainPageSideMargin, vertical = 8.dp)
                .glass(glassBackdrop, CircleShape, accent)
                .clickable(
                    onClickLabel = stringResource(R.string.ongoing_call_return),
                    role = Role.Button
                ) {
                    context.startActivity(
                        Intent()
                            .setComponent(launcherIconManager.callScreenComponent())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (connectTime > 0L) {
                    Text(text = formatDuration(elapsed), style = MaterialTheme.typography.titleSmall)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** How long a call connected at [connectTime] has lasted, 0 until it connects. */
@Composable
fun rememberCallSeconds(connectTime: Long): Long {
    fun elapsed() = if (connectTime > 0L) (System.currentTimeMillis() - connectTime) / 1000 else 0L
    val seconds by produceState(elapsed(), connectTime) {
        value = elapsed()
        while (connectTime > 0L) {
            delay(1.seconds)
            value = elapsed()
        }
    }
    return seconds
}
