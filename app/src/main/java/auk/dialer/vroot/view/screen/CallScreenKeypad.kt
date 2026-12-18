package auk.dialer.vroot.view.screen

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import auk.dialer.vroot.R
import auk.dialer.vroot.view.components.DialKeySurface
import auk.dialer.vroot.view.components.LocalGlassBackdrop
import auk.dialer.vroot.view.components.DialKeyCompactHeight
import auk.dialer.vroot.view.components.DialKeyHeight
import auk.dialer.vroot.view.components.DialKeyWidth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUK_KEYPAD_ACCESSIBLE_TONE_MILLIS = 160L
private val CompactDigitsBelow = 52.dp

private val AUK_KEYPAD_ROWS: List<List<Char>> = listOf(
    listOf('1', '2', '3'),
    listOf('4', '5', '6'),
    listOf('7', '8', '9'),
    listOf('*', '0', '#')
)

@Composable
fun InCallKeypad(
    typedDigits: String,
    compact: Boolean,
    onDigitDown: (Char) -> Unit,
    onDigitUp: () -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val digitsDescription = if (typedDigits.isEmpty()) {
        stringResource(R.string.callkp_entered_empty)
    } else {
        stringResource(R.string.callkp_entered_desc, typedDigits)
    }
    val backspaceLabel = stringResource(R.string.content_desc_backspace)
    val actionSize = if (compact) 44.dp else 48.dp

    val sidePadding = if (compact) 8.dp else 16.dp
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Three keys across, with a little room between them on a narrow screen.
        val keyWidth = ((maxWidth - sidePadding * 2) / 3 - 8.dp).coerceAtMost(DialKeyWidth)
        // Four rows down, as tall as the room given allows, the typed digits above them.
        val rowSpacing = if (compact) 6.dp else 12.dp
        val keyHeight = if (constraints.hasBoundedHeight) {
            ((maxHeight - actionSize - rowSpacing * 4) / 4).coerceIn(DialKeyCompactHeight, DialKeyHeight)
        } else {
            if (compact) DialKeyCompactHeight else DialKeyHeight
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(rowSpacing)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(actionSize))

                Text(
                    text = typedDigits,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .semantics {
                            contentDescription = digitsDescription
                            liveRegion = LiveRegionMode.Polite
                        },
                    style = if (compact) {
                        MaterialTheme.typography.headlineSmallEmphasized
                    } else {
                        MaterialTheme.typography.displaySmallEmphasized
                    }.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    minLines = 1,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.StartEllipsis
                )

                IconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onBackspace()
                    },
                    enabled = typedDigits.isNotEmpty(),
                    modifier = Modifier.size(actionSize),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = backspaceLabel,
                        modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                    )
                }
            }

            AUK_KEYPAD_ROWS.forEach { keyRow ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    keyRow.forEach { key ->
                        InCallKeypadKey(
                            key = key,
                            width = keyWidth,
                            height = keyHeight,
                            onDown = {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onDigitDown(key)
                            },
                            onUp = onDigitUp,
                            onAccessibleTap = {
                                scope.launch {
                                    onDigitDown(key)
                                    delay(AUK_KEYPAD_ACCESSIBLE_TONE_MILLIS)
                                    onDigitUp()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InCallKeypadKey(
    key: Char,
    width: Dp,
    height: Dp,
    onDown: () -> Unit,
    onUp: () -> Unit,
    onAccessibleTap: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val keyLabel = stringResource(R.string.callkp_digit_desc, key.toString())
    // A low key takes the smaller digits the compact dialpad has.
    val compact = height < CompactDigitsBelow

    DialKeySurface(
        interactionSource = interactionSource,
        compact = compact,
        width = width,
        height = height,
        overGlass = LocalGlassBackdrop.current != null,
        modifier = Modifier
            .pointerInput(key) {
                detectTapGestures(
                    onPress = { position ->
                        val press = PressInteraction.Press(position)
                        interactionSource.emit(press)
                        onDown()
                        val released = tryAwaitRelease()
                        onUp()
                        interactionSource.emit(
                            if (released) {
                                PressInteraction.Release(press)
                            } else {
                                PressInteraction.Cancel(press)
                            }
                        )
                    }
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = keyLabel
                onClick(label = null) {
                    onAccessibleTap()
                    true
                }
            }
    ) { isPressed ->
        // As on the dialpad: the digit alone, bold, centred in the key.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = key.toString(),
                modifier = Modifier.clearAndSetSemantics { },
                style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = if (isPressed) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
