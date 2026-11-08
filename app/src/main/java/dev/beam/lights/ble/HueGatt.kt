package dev.beam.lights.ble

import android.os.ParcelUuid
import java.util.UUID
import kotlin.math.max
import kotlin.math.pow

/**
 * Philips Hue Bluetooth GATT protocol.
 *
 * One light-control service with one characteristic per property. Values are little-endian.
 */
object HueGatt {
    val SERVICE: UUID = UUID.fromString("932c32bd-0000-47a2-835a-a8d455b859dd")
    val POWER: UUID = UUID.fromString("932c32bd-0002-47a2-835a-a8d455b859dd")       // 1 byte: 0/1
    val BRIGHTNESS: UUID = UUID.fromString("932c32bd-0003-47a2-835a-a8d455b859dd")  // 1 byte: 1..254
    val TEMPERATURE: UUID = UUID.fromString("932c32bd-0004-47a2-835a-a8d455b859dd") // uint16 mireds
    val COLOR_XY: UUID = UUID.fromString("932c32bd-0005-47a2-835a-a8d455b859dd")    // 2x uint16 (x,y * 65535)

    /** 16-bit service UUID that Signify (Hue) bulbs advertise. */
    val ADVERTISED: ParcelUuid = ParcelUuid.fromString("0000fe0f-0000-1000-8000-00805f9b34fb")

    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val MIRED_COOL = 153
    const val MIRED_WARM = 454

    fun encodePower(on: Boolean) = byteArrayOf(if (on) 1 else 0)
    fun encodeBrightness(b: Int) = byteArrayOf(b.coerceIn(1, 254).toByte())
    fun encodeMired(m: Int): ByteArray {
        val v = m.coerceIn(MIRED_COOL, MIRED_WARM)
        return byteArrayOf((v and 0xFF).toByte(), (v shr 8 and 0xFF).toByte())
    }
    fun encodeXy(x: Float, y: Float): ByteArray {
        val xi = (x * 65535f).toInt().coerceIn(0, 65535)
        val yi = (y * 65535f).toInt().coerceIn(0, 65535)
        return byteArrayOf(
            (xi and 0xFF).toByte(), (xi shr 8).toByte(),
            (yi and 0xFF).toByte(), (yi shr 8).toByte(),
        )
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)

    fun decodePower(v: ByteArray) = v.isNotEmpty() && v[0].toInt() != 0
    fun decodeBrightness(v: ByteArray) = if (v.isNotEmpty()) u8(v, 0).coerceIn(1, 254) else null
    fun decodeMired(v: ByteArray) = if (v.size >= 2) u16(v, 0) else null
    fun decodeXy(v: ByteArray) = if (v.size >= 4) (u16(v, 0) / 65535f) to (u16(v, 2) / 65535f) else null
}

/** Colour conversions between sRGB and CIE xy (wide-gamut D65, as used by Hue). */
object ColorMath {
    fun rgbToXy(r: Float, g: Float, b: Float): Pair<Float, Float> {
        fun lin(c: Float) = if (c > 0.04045f) ((c + 0.055f) / 1.055f).pow(2.4f) else c / 12.92f
        val rl = lin(r); val gl = lin(g); val bl = lin(b)
        val x = rl * 0.664511f + gl * 0.154324f + bl * 0.162028f
        val y = rl * 0.283881f + gl * 0.668433f + bl * 0.047685f
        val z = rl * 0.000088f + gl * 0.072310f + bl * 0.986039f
        val sum = x + y + z
        if (sum <= 0f) return 0.3227f to 0.3290f
        return (x / sum) to (y / sum)
    }

    /** Returns sRGB components 0..1 at full brightness. */
    fun xyToRgb(x: Float, y: Float): Triple<Float, Float, Float> {
        val yy = 1f
        val safeY = if (y <= 0.0001f) 0.0001f else y
        val xx = yy / safeY * x
        val zz = yy / safeY * (1f - x - y)
        var r = xx * 1.656492f - yy * 0.354851f - zz * 0.255038f
        var g = -xx * 0.707196f + yy * 1.655397f + zz * 0.036152f
        var b = xx * 0.051713f - yy * 0.121364f + zz * 1.011530f
        r = r.coerceAtLeast(0f); g = g.coerceAtLeast(0f); b = b.coerceAtLeast(0f)
        val m = max(r, max(g, b)).takeIf { it > 0f } ?: 1f
        r /= m; g /= m; b /= m
        fun gam(c: Float) = if (c <= 0.0031308f) 12.92f * c else 1.055f * c.pow(1f / 2.4f) - 0.055f
        return Triple(gam(r).coerceIn(0f, 1f), gam(g).coerceIn(0f, 1f), gam(b).coerceIn(0f, 1f))
    }

    /** Approximate display colour (ARGB) for a white temperature in mireds. */
    fun miredToArgb(mired: Int): Int {
        val t = ((mired - HueGatt.MIRED_COOL).toFloat() / (HueGatt.MIRED_WARM - HueGatt.MIRED_COOL)).coerceIn(0f, 1f)
        val cool = intArrayOf(0xDD, 0xE8, 0xFF)
        val warm = intArrayOf(0xFF, 0xB0, 0x5C)
        val c = IntArray(3) { (cool[it] + (warm[it] - cool[it]) * t).toInt() }
        return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
    }

    fun hueToXy(hueDegrees: Float, saturation: Float = 1f): Pair<Float, Float> {
        val c = android.graphics.Color.HSVToColor(floatArrayOf(hueDegrees, saturation, 1f))
        return rgbToXy(
            android.graphics.Color.red(c) / 255f,
            android.graphics.Color.green(c) / 255f,
            android.graphics.Color.blue(c) / 255f,
        )
    }
}
