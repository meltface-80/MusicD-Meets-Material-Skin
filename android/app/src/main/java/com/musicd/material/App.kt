package com.musicd.material

import android.app.Application

/** The app's process: Lyrion's password, when it has one, is on every call from the start (the phone's player too). */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.useLogin(this)
    }
}
