package com.alertalert.ps5.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val InStockGreen = Color(0xFF1B8A3A)
val InStockGreenDark = Color(0xFF5BD47E)
val WarnAmber = Color(0xFFB26A00)
val WarnAmberDark = Color(0xFFFFB74D)

@Composable
fun goodColor() = if (isSystemInDarkTheme()) InStockGreenDark else InStockGreen

@Composable
fun warnColor() = if (isSystemInDarkTheme()) WarnAmberDark else WarnAmber

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(primary = Color(0xFF8AB4FF), secondary = Color(0xFF9ECAFF))
    } else {
        lightColorScheme(primary = Color(0xFF0B57D0), secondary = Color(0xFF00639B))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
