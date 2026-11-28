package auk.dialer.vroot.view.screen.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import auk.dialer.vroot.R

@Composable
internal fun ReadyPage() {
    OnboardingPage(
        title = stringResource(R.string.onboarding_ready_title),
        description = stringResource(R.string.onboarding_ready_description),
        icon = Icons.Outlined.Celebration
    )
}
