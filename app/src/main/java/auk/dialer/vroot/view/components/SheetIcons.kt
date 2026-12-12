package auk.dialer.vroot.view.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A phone with a sheet filling its top part, grip at its lower edge: the sheet comes down from the top. */
val SheetFromTopIcon: ImageVector by lazy { sheetIcon("SheetFromTop", fromTop = true) }

/** A phone with a sheet filling its bottom part, grip at its upper edge: the sheet comes up from the bottom. */
val SheetFromBottomIcon: ImageVector by lazy { sheetIcon("SheetFromBottom", fromTop = false) }

private const val PhoneLeft = 5.5f
private const val PhoneRight = 18.5f
private const val PhoneTop = 2.5f
private const val PhoneBottom = 21.5f
private const val PhoneRadius = 2.5f
private const val SheetEdgeRadius = 1.5f
private const val SheetHeight = 9f

private fun sheetIcon(name: String, fromTop: Boolean): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            roundedRect(PhoneLeft, PhoneTop, PhoneRight, PhoneBottom, PhoneRadius, PhoneRadius, PhoneRadius, PhoneRadius)
        }
        // The sheet, with its grip cut out of it where it meets the rest of the screen.
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            if (fromTop) {
                val bottom = PhoneTop + SheetHeight
                roundedRect(PhoneLeft, PhoneTop, PhoneRight, bottom, PhoneRadius, PhoneRadius, SheetEdgeRadius, SheetEdgeRadius)
                roundedRect(9.5f, bottom - 2.2f, 14.5f, bottom - 1f, 0.6f, 0.6f, 0.6f, 0.6f)
            } else {
                val top = PhoneBottom - SheetHeight
                roundedRect(PhoneLeft, top, PhoneRight, PhoneBottom, SheetEdgeRadius, SheetEdgeRadius, PhoneRadius, PhoneRadius)
                roundedRect(9.5f, top + 1f, 14.5f, top + 2.2f, 0.6f, 0.6f, 0.6f, 0.6f)
            }
        }
    }.build()

private fun PathBuilder.roundedRect(
    left: Float, top: Float, right: Float, bottom: Float,
    topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float
) {
    moveTo(left + topLeft, top)
    lineTo(right - topRight, top)
    arcTo(topRight, topRight, 0f, false, true, right, top + topRight)
    lineTo(right, bottom - bottomRight)
    arcTo(bottomRight, bottomRight, 0f, false, true, right - bottomRight, bottom)
    lineTo(left + bottomLeft, bottom)
    arcTo(bottomLeft, bottomLeft, 0f, false, true, left, bottom - bottomLeft)
    lineTo(left, top + topLeft)
    arcTo(topLeft, topLeft, 0f, false, true, left + topLeft, top)
    close()
}
