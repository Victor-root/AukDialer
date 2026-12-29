package auk.dialer.vroot.testing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/** A picture of one [color] on the phone, as one picked in the gallery. */
fun picture(color: Int, width: Int = 40, height: Int = 30): Uri {
    val file = File(app.cacheDir, "${UUID.randomUUID()}.png")
    file.outputStream().use { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return Uri.fromFile(file)
}

fun read(uri: Uri): Bitmap = app.contentResolver.openInputStream(uri)!!.use(BitmapFactory::decodeStream)

/** Whether the picture is of about that [color]: a JPEG does not keep it to the unit. */
fun Bitmap.isOf(color: Int): Boolean {
    val seen = getPixel(width / 2, height / 2)
    return listOf(16, 8, 0).all { kotlin.math.abs((seen shr it and 0xFF) - (color shr it and 0xFF)) < 12 }
}
