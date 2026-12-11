package com.roamly.app

import android.app.Application
import android.content.Context
import com.roamly.app.util.withAppLocale
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class RoamlyApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withAppLocale())
    }
}
