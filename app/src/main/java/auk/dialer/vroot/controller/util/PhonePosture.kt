package auk.dialer.vroot.controller.util

import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

/** How the phone is held, from which way the ground pulls it, as the gravity sensor or the accelerometer tells. */
class PhonePosture(private val x: Float, private val y: Float, private val z: Float) {
    constructor(values: FloatArray) : this(values[0], values[1], values[2])

    private val length = sqrt(x * x + y * y + z * z).coerceAtLeast(0.01f)

    /** In degrees: 0 lying with the screen up, 90 upright or on its edge, 180 with the screen down. */
    val fromFlat: Float = degrees(z / length)

    /** In degrees: 0 with its top up, positive leaning to one side and negative to the other. */
    val leaning: Float get() = Math.toDegrees(atan2(x, y).toDouble()).toFloat()

    /** How far the phone turned between the two, in degrees. */
    fun angleTo(other: PhonePosture): Float = degrees((x * other.x + y * other.y + z * other.z) / (length * other.length))

    private fun degrees(cosine: Float) = Math.toDegrees(acos(cosine.coerceIn(-1f, 1f)).toDouble()).toFloat()
}
