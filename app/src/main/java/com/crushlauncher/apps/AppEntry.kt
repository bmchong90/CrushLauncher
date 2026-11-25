package com.crushlauncher.apps

import android.content.Intent
import androidx.compose.runtime.Immutable

@Immutable // the launch Intent is never changed after it is built
data class AppEntry(
    val packageName: String,
    val label: String,
    val launchIntent: Intent,
    val isTvApp: Boolean,
)
