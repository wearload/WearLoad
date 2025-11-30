package com.serhio.wearload.composables

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.serhio.wearload.util.FontSizeManager

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF028173),
    secondary = Color(0xFF03DAC6),
    background = Color(0xFF121212),
    surface = Color(0xFF121212),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF673AB7),
    secondary = Color(0xFF03DAC6),
    background = Color.White,
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = Color.Black,
    onSurface = Color.Black,
)

@Composable
fun WearLoadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        DarkColorScheme
    } else {
        LightColorScheme
    }

    val fontSize by FontSizeManager.fontSize.collectAsState()
    val typography = Typography(
        bodyLarge = TextStyle(fontSize = fontSize.sp),
        bodyMedium = TextStyle(fontSize = (fontSize - 2).sp),
        bodySmall = TextStyle(fontSize = (fontSize - 4).sp),
        titleLarge = TextStyle(fontSize = (fontSize + 4).sp),
        titleMedium = TextStyle(fontSize = (fontSize + 2).sp),
        titleSmall = TextStyle(fontSize = fontSize.sp),
        labelLarge = TextStyle(fontSize = (fontSize).sp),
        labelMedium = TextStyle(fontSize = (fontSize - 2).sp),
        labelSmall = TextStyle(fontSize = (fontSize - 4).sp)
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
