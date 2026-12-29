package com.yhchat.canary.ui.live

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

interface LiveThemeHost {
    @Composable
    fun appColorScheme(): ColorScheme
}
