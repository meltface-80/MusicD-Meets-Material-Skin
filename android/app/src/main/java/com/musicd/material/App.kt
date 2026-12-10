package com.musicd.material

import android.app.Application

/**
 * The app's process: Lyrion's password, when it has one, is on every call from the start (the phone's player too), and
 * the USB port watched for a DAC (UsbDac), and the queue taken along when leaving home and given back (Handover).
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.useLogin(this)
        UsbDac.start(this)
        Handover.start(this)
    }
}
