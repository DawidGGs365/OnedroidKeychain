package com.dawidggs.onedroidkeychain

import android.app.Application
import com.dawidggs.onedroidkeychain.ui.UiPrefsManager
import net.zetetic.database.sqlcipher.SQLiteDatabase

class KeychainApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Apply night mode preference before any Activity window is created
        // so the splash screen background matches the chosen theme.
        UiPrefsManager.applyTheme(this)
        // Initialize SQLCipher native libraries on app start
        System.loadLibrary("sqlcipher")
    }
}
