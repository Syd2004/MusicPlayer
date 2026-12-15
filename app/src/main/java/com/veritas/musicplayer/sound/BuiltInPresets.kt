package com.veritas.musicplayer.sound

data class BuiltInPreset(val name: String, val preampDb: Float, val bandGainsDb: List<Float>)

object BuiltInPresets {
    val all = listOf(
        BuiltInPreset("Flat",         0f, listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        BuiltInPreset("Bass boost",  -3f, listOf(6f, 5f, 4f, 2f, 1f, 0f, 0f, 0f, 0f, 0f)),
        BuiltInPreset("Treble boost",-3f, listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f)),
        BuiltInPreset("Vocal",       -2f, listOf(-2f, -2f, -1f, 0f, 2f, 3f, 3f, 2f, 0f, -1f)),
        BuiltInPreset("Loudness",    -3f, listOf(5f, 4f, 2f, 0f, -1f, -1f, 0f, 2f, 4f, 3f)),
    )
}