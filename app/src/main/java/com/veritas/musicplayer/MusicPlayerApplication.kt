package com.veritas.musicplayer

import android.app.Application

class MusicPlayerApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
