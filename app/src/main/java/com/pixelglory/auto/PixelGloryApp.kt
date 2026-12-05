package com.pixelglory.auto

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

class PixelGloryApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.load(this)
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(when (Session.appLanguage) { "id" -> "id"; "en" -> "en"; else -> "" }))
        AppCompatDelegate.setDefaultNightMode(when (Session.themeMode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }
}
