package com.veritas.musicplayer.sound

import java.util.Locale
import kotlin.math.abs

fun spokenDb(db: Float): String {
    val a = abs(db)
    if (a < 0.05f) return "0 decibels"
    val n = if (a % 1f == 0f) a.toInt().toString() else String.format(Locale.US, "%.1f", a)
    val unit = if (n == "1") "decibel" else "decibels"
    return if (db > 0f) "plus $n $unit" else "minus $n $unit"
}

fun spokenBand(hz: Int, db: Float): String {
    val f = if (hz >= 1000) "${hz / 1000} kilohertz" else "$hz hertz"
    return "$f, ${spokenDb(db)}"
}

fun displayDb(db: Float): String =
    if (abs(db) < 0.05f) "0 dB" else String.format(Locale.US, "%+.1f dB", db)

fun bandLabel(hz: Int): String = if (hz >= 1000) "${hz / 1000}k" else "$hz"