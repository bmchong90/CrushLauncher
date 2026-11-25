package com.crushlauncher.apps

import android.content.Intent

data class AppEntry(
    val packageName: String,
    val label: String,
    val launchIntent: Intent,
    val isTvApp: Boolean,
)
