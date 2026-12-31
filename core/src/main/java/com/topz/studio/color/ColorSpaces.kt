package com.topz.studio.color

import kotlin.math.abs
import kotlin.math.pow

/**
 * Colour-space conversion for the colour picker (pure Kotlin, no Android classes).
 * The app works in sRGB; the other spaces are used to read a colour out (export) and to type a colour in.
 * All four share the D65 white point, so no chromatic adaptation is needed.
 */
enum class Space(val label: String, val note: String) {
    SRGB("sRGB", "the app's working space; web and most screens"),
    DISPLAY_P3("Display P3", "wide gamut of modern phones, tablets and Apple screens"),
    ADOBE_RGB("Adobe RGB (1998)", "wide greens and cyans, used in photo printing"),
    REC2020("Rec. 2020", "very wide gamut of UHD / HDR video")
}

object ColorSpaces {
    /** Linear RGB -> CIE XYZ (D65) for each space (row major). */
    private fun m(s: Space): DoubleArray = when (s) {
        Space.SRGB -> doubleArrayOf(0.4124564, 0.3575761, 0.1804375, 0.2126729, 0.7151522, 0.0721750, 0.0193339, 0.1191920, 0.9503041)
        Space.DISPLAY_P3 -> doubleArrayOf(0.4865709, 0.2656677, 0.1982173, 0.2289746, 0.6917385, 0.0792869, 0.0, 0.0451134, 1.0439444)
        Space.ADOBE_RGB -> doubleArrayOf(0.5767309, 0.1855540, 0.1881852, 0.2973769, 0.6273491, 0.0752741, 0.0270343, 0.0706872, 0.9911085)
        Space.REC2020 -> doubleArrayOf(0.6369580, 0.1446169, 0.1688810, 0.2627002, 0.6779981, 0.0593017, 0.0, 0.0280727, 1.0609851)
    }

    private fun inv(a: DoubleArray): DoubleArray {
        val a0 = a[0]; val a1 = a[1]; val a2 = a[2]; val a3 = a[3]; val a4 = a[4]; val a5 = a[5]; val a6 = a[6]; val a7 = a[7]; val a8 = a[8]
        val c0 = a4 * a8 - a5 * a7; val c1 = a5 * a6 - a3 * a8; val c2 = a3 * a7 - a4 * a6
        val det = a0 * c0 + a1 * c1 + a2 * c2
        return doubleArrayOf(
            c0 / det, (a2 * a7 - a1 * a8) / det, (a1 * a5 - a2 * a4) / det,
            c1 / det, (a0 * a8 - a2 * a6) / det, (a2 * a3 - a0 * a5) / det,
            c2 / det, (a1 * a6 - a0 * a7) / det, (a0 * a4 - a1 * a3) / det
        )
    }

    private val toXyz = Space.values().associateWith { m(it) }
    private val fromXyz = Space.values().associateWith { inv(m(it)) }

    private const val A = 1.09929682680944
    private const val B = 0.018053968510807
    private const val ADOBE_GAMMA = 563.0 / 256.0

    /** Encoded (0..1) -> linear light. Odd-symmetric so values outside 0..1 survive a round trip. */
    private fun decode(s: Space, v: Double): Double {
        val x = abs(v); val sign = if (v < 0) -1.0 else 1.0
        val l = when (s) {
            Space.SRGB, Space.DISPLAY_P3 -> if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
            Space.ADOBE_RGB -> x.pow(ADOBE_GAMMA)
            Space.REC2020 -> if (x < 4.5 * B) x / 4.5 else ((x + (A - 1)) / A).pow(1.0 / 0.45)
        }
        return sign * l
    }

    private fun encode(s: Space, v: Double): Double {
        val x = abs(v); val sign = if (v < 0) -1.0 else 1.0
        val e = when (s) {
            Space.SRGB, Space.DISPLAY_P3 -> if (x <= 0.0031308) x * 12.92 else 1.055 * x.pow(1.0 / 2.4) - 0.055
            Space.ADOBE_RGB -> x.pow(1.0 / ADOBE_GAMMA)
            Space.REC2020 -> if (x < B) 4.5 * x else A * x.pow(0.45) - (A - 1)
        }
        return sign * e
    }

    /** Converts encoded RGB (0..1 each, may be outside that range) between two spaces. */
    fun convert(v: DoubleArray, from: Space, to: Space): DoubleArray {
        if (from == to) return v.copyOf()
        val lin = DoubleArray(3) { decode(from, v[it]) }
        val a = toXyz.getValue(from); val b = fromXyz.getValue(to)
        val xyz = DoubleArray(3) { a[it * 3] * lin[0] + a[it * 3 + 1] * lin[1] + a[it * 3 + 2] * lin[2] }
        val out = DoubleArray(3) { b[it * 3] * xyz[0] + b[it * 3 + 1] * xyz[1] + b[it * 3 + 2] * xyz[2] }
        return DoubleArray(3) { encode(to, out[it]) }
    }

    private const val EPS = 0.002 // about half a byte step, so rounding to 8 bits is not reported as "outside"
    fun inGamut(v: DoubleArray): Boolean = v.all { it >= -EPS && it <= 1 + EPS }

    /** An sRGB colour (0xAARRGGBB or 0xRRGGBB) as encoded values in [to]. Anything but sRGB itself is a wider space, so this never leaves the gamut. */
    fun fromSrgb(c: Int, to: Space): DoubleArray =
        convert(doubleArrayOf(ColorMath.r(c) / 255.0, ColorMath.g(c) / 255.0, ColorMath.b(c) / 255.0), Space.SRGB, to)

    /** 0..255 bytes of encoded values (clipped). */
    fun bytes(v: DoubleArray): IntArray = IntArray(3) { Math.round(v[it].coerceIn(0.0, 1.0) * 255.0).toInt() }

    /** Result of reading a colour given in another space as sRGB. */
    class Result(val color: Int, val inGamut: Boolean, val exact: DoubleArray)

    /** A colour typed as bytes in [from] -> the app's sRGB colour; [inGamut] false means the colour was clipped to the nearest representable sRGB. */
    fun toSrgb(r: Int, g: Int, b: Int, from: Space): Result {
        val s = convert(doubleArrayOf(r / 255.0, g / 255.0, b / 255.0), from, Space.SRGB)
        val ok = inGamut(s); val by = bytes(s)
        return Result(ColorMath.rgb(by[0], by[1], by[2]), ok, s)
    }

    fun hex(by: IntArray): String = "#%02X%02X%02X".format(by[0], by[1], by[2])
}
