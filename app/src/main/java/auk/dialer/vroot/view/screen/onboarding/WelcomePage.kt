package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.GITHUB_URL
import auk.dialer.vroot.R
import auk.dialer.vroot.controller.util.openLink
import auk.dialer.vroot.view.components.AukExpressiveCard
import auk.dialer.vroot.view.components.AukLogoTile

@Composable
internal fun WelcomePage() {
    val context = LocalContext.current
    OnboardingPage(
        title = stringResource(R.string.onboarding_welcome_title),
        description = stringResource(R.string.onboarding_welcome_description),
        emblem = { AukLogoTile(size = EmblemSize) }
    ) {
        AukExpressiveCard {
            InfoRow(Icons.Outlined.VolunteerActivism, stringResource(R.string.onboarding_welcome_free), stringResource(R.string.onboarding_welcome_free_supporting))
            InfoRow(Icons.Outlined.Lock, stringResource(R.string.onboarding_welcome_private), stringResource(R.string.onboarding_welcome_private_supporting))
            InfoRow(Icons.Outlined.Palette, stringResource(R.string.onboarding_welcome_yours), stringResource(R.string.onboarding_welcome_yours_supporting))
        }
        // A word, not a request: the project is told about, nothing waits on it.
        TextButton(onClick = { openLink(context, GITHUB_URL) }, modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.StarOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.onboarding_welcome_star),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
