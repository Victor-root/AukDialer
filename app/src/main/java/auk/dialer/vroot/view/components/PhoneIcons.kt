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

/** A phone with its header and its bottom bar, filled: the bars themselves, or one of them. */
val PhoneBarsIcon: ImageVector by lazy { barsIcon("PhoneBars", header = true, bottomBar = true) }
val PhoneHeaderIcon: ImageVector by lazy { barsIcon("PhoneHeader", header = true) }
val PhoneBottomBarIcon: ImageVector by lazy { barsIcon("PhoneBottomBar", bottomBar = true) }

/** A phone whose header leaves by the top. */
val PhoneHeaderHidesIcon: ImageVector by lazy {
    barsIcon("PhoneHeaderHides", header = true) {
        moveTo(12f, 17.8f)
        verticalLineTo(11f)
        moveTo(9f, 13.6f)
        lineTo(12f, 10.6f)
        lineTo(15f, 13.6f)
    }
}

/** A phone whose bottom bar holds icons alone. */
val PhoneBarIconsIcon: ImageVector by lazy {
    barsIcon("PhoneBarIcons") {
        moveTo(PhoneLeft, 14.6f)
        horizontalLineTo(PhoneRight)
        // Lines of no length, which their round ends make dots.
        for (x in listOf(8.9f, 12f, 15.1f)) {
            moveTo(x, 18f)
            lineTo(x, 18.01f)
        }
    }
}

private const val PhoneLeft = 5.5f
private const val PhoneRight = 18.5f
private const val PhoneTop = 2.5f
private const val PhoneBottom = 21.5f
private const val PhoneRadius = 2.5f
private const val SheetEdgeRadius = 1.5f
private const val SheetHeight = 9f
private const val BarHeight = 5f

private fun phoneIcon(name: String, content: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        line { roundedRect(PhoneLeft, PhoneTop, PhoneRight, PhoneBottom, PhoneRadius, PhoneRadius, PhoneRadius, PhoneRadius) }
        content()
    }.build()

private fun ImageVector.Builder.line(path: PathBuilder.() -> Unit) = path(
    fill = null,
    stroke = SolidColor(Color.Black),
    strokeLineWidth = 1.8f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
    pathBuilder = path
)

private fun sheetIcon(name: String, fromTop: Boolean): ImageVector = phoneIcon(name) {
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
}

private fun barsIcon(
    name: String,
    header: Boolean = false,
    bottomBar: Boolean = false,
    drawing: (PathBuilder.() -> Unit)? = null
): ImageVector = phoneIcon(name) {
    path(fill = SolidColor(Color.Black)) {
        if (header) roundedRect(PhoneLeft, PhoneTop, PhoneRight, PhoneTop + BarHeight, PhoneRadius, PhoneRadius, 0f, 0f)
        if (bottomBar) roundedRect(PhoneLeft, PhoneBottom - BarHeight, PhoneRight, PhoneBottom, 0f, 0f, PhoneRadius, PhoneRadius)
    }
    if (drawing != null) line(drawing)
}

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
