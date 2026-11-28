package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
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
            // The star sits in the text, so it stays against the first word however the line wraps.
            Text(
                text = buildAnnotatedString {
                    appendInlineContent(STAR_ID)
                    append(" ")
                    append(stringResource(R.string.onboarding_welcome_star))
                },
                inlineContent = mapOf(
                    STAR_ID to InlineTextContent(Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) {
                        Icon(Icons.Outlined.StarOutline, contentDescription = null, modifier = Modifier.fillMaxSize())
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
    }
}

private const val STAR_ID = "star"
