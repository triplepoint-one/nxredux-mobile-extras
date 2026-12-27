package com.nxextras.weather

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Moonrise, moonset, phase and illumination, from SunCalc (BSD-2-Clause, (c) Volodymyr Agafonkin). Open-Meteo has no
 * moon data, and Nimbus's Sun & Moon page shows WeatherAPI's; checked against Nimbus's own screenshot (Saint Louis,
 * 2026-05-04: WeatherAPI 11:17 PM / 07:24 AM, Waning Gibbous; this gives 11:19 PM / 07:30 AM, Waning Gibbous).
 */
object MoonCalc {
    private const val RAD = PI / 180
    private const val DAY_MS = 86400000.0
    private const val J1970 = 2440588.0
    private const val J2000 = 2451545.0
    private const val E = RAD * 23.4397

    private fun toDays(ms: Double) = ms / DAY_MS - 0.5 + J1970 - J2000
    private fun ra(l: Double, b: Double) = atan2(sin(l) * cos(E) - tan(b) * sin(E), cos(l))
    private fun dec(l: Double, b: Double) = asin(sin(b) * cos(E) + cos(b) * sin(E) * sin(l))
    private fun alt(h: Double, phi: Double, d: Double) = asin(sin(phi) * sin(d) + cos(phi) * cos(d) * cos(h))
    private fun sidereal(d: Double, lw: Double) = RAD * (280.16 + 360.9856235 * d) - lw
    private fun refraction(h0: Double): Double { val h = if (h0 < 0) 0.0 else h0; return 0.0002967 / tan(h + 0.00312536 / (h + 0.08901179)) }

    private fun sun(d: Double): DoubleArray {
        val m = RAD * (357.5291 + 0.98560028 * d)
        val c = RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m))
        val l = m + c + RAD * 102.9372 + PI
        return doubleArrayOf(dec(l, 0.0), ra(l, 0.0))
    }

    private fun moon(d: Double): DoubleArray {
        val l0 = RAD * (218.316 + 13.176396 * d)
        val m = RAD * (134.963 + 13.064993 * d)
        val f = RAD * (93.272 + 13.229350 * d)
        val l = l0 + RAD * 6.289 * sin(m)
        val b = RAD * 5.128 * sin(f)
        return doubleArrayOf(ra(l, b), dec(l, b), 385001 - 20905 * cos(m))
    }

    private fun moonAltitude(ms: Double, lat: Double, lng: Double): Double {
        val d = toDays(ms)
        val c = moon(d)
        val h = sidereal(d, RAD * -lng) - c[0]
        val a = alt(h, RAD * lat, c[1])
        return a + refraction(a)
    }

    /** Fraction lit (0..1) and phase (0 new, 0.25 first quarter, 0.5 full, 0.75 last quarter). */
    fun illumination(ms: Long): Pair<Double, Double> {
        val d = toDays(ms.toDouble())
        val s = sun(d); val m = moon(d)
        val sdist = 149598000.0
        val phi = acos(sin(s[0]) * sin(m[1]) + cos(s[0]) * cos(m[1]) * cos(s[1] - m[0]))
        val inc = atan2(sdist * sin(phi), m[2] - sdist * cos(phi))
        val angle = atan2(cos(s[0]) * sin(s[1] - m[0]), sin(s[0]) * cos(m[1]) - cos(s[0]) * sin(m[1]) * cos(s[1] - m[0]))
        return Pair((1 + cos(inc)) / 2, 0.5 + 0.5 * inc * (if (angle < 0) -1 else 1) / PI)
    }

    /** Rise and set as hours after [startMs] (local midnight), or null when the moon doesn't rise/set that day. */
    fun times(startMs: Long, lat: Double, lng: Double): Pair<Double?, Double?> {
        val t = startMs.toDouble()
        val hc = 0.133 * RAD
        var h0 = moonAltitude(t, lat, lng) - hc
        var rise: Double? = null
        var set: Double? = null
        var i = 1
        while (i <= 24) {
            val h1 = moonAltitude(t + i * 3600000.0, lat, lng) - hc
            val h2 = moonAltitude(t + (i + 1) * 3600000.0, lat, lng) - hc
            val a = (h0 + h2) / 2 - h1
            val b = (h2 - h0) / 2
            val xe = -b / (2 * a)
            val ye = (a * xe + b) * xe + h1
            val d = b * b - 4 * a * h1
            var roots = 0
            var x1 = 0.0; var x2 = 0.0
            if (d >= 0) {
                val dx = sqrt(d) / (abs(a) * 2)
                x1 = xe - dx; x2 = xe + dx
                if (abs(x1) <= 1) roots++
                if (abs(x2) <= 1) roots++
                if (x1 < -1) x1 = x2
            }
            if (roots == 1) { if (h0 < 0) rise = i + x1 else set = i + x1 }
            else if (roots == 2) { rise = i + (if (ye < 0) x2 else x1); set = i + (if (ye < 0) x1 else x2) }
            if (rise != null && set != null) break
            h0 = h2
            i += 2
        }
        return Pair(rise, set)
    }

    /** WeatherAPI's names for the eight phases. */
    fun phaseName(p: Double): String = when {
        p < 0.0339 || p > 0.9661 -> "New Moon"
        p < 0.2161 -> "Waxing Crescent"
        p < 0.2839 -> "First Quarter"
        p < 0.4661 -> "Waxing Gibbous"
        p < 0.5339 -> "Full Moon"
        p < 0.7161 -> "Waning Gibbous"
        p < 0.7839 -> "Last Quarter"
        else -> "Waning Crescent"
    }
}
