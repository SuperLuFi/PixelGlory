package com.pixelglory.auto

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class PixelGloryApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.load(this)
        AppCompatDelegate.setDefaultNightMode(when (Session.themeMode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }
}
