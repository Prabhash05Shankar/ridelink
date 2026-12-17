package com.ridelink.app.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Amber = Color(0xFFFFB300)
val NearBlack = Color(0xFF0B0B0B)
val Surface1 = Color(0xFF1A1A1A)
val Surface2 = Color(0xFF262626)
val AnswerGreen = Color(0xFF2E7D32)
val RejectRed = Color(0xFFC62828)
val OkGreen = Color(0xFF66BB6A)
val WarnRed = Color(0xFFEF5350)

private val RideColors = darkColorScheme(
    primary = Amber,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF3D2B00),
    onPrimaryContainer = Amber,
    secondary = Color(0xFFFFD54F),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF303030),
    onSecondaryContainer = Color.White,
    tertiary = Amber,
    onTertiary = Color.Black,
    background = NearBlack,
    onBackground = Color.White,
    surface = NearBlack,
    onSurface = Color.White,
    surfaceVariant = Surface1,
    onSurfaceVariant = Color(0xFFDDDDDD),
    surfaceContainer = Surface1,
    surfaceContainerHigh = Surface2,
    surfaceContainerHighest = Color(0xFF303030),
    outline = Color(0xFF8A8A8A),
    error = WarnRed,
    onError = Color.Black,
)

private val base = Typography()

private val RideTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Black, fontSize = 120.sp, lineHeight = 120.sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Black, fontSize = 72.sp, lineHeight = 76.sp),
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 48.sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 20.sp, lineHeight = 26.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
    bodySmall = base.bodySmall.copy(fontSize = 15.sp, lineHeight = 20.sp),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    labelSmall = base.labelSmall.copy(fontSize = 14.sp),
)

@Composable
fun RideLinkTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RideColors, typography = RideTypography) {
        // Root Surface sets LocalContentColor to onBackground; without it unstyled Text renders black on black.
        Surface(modifier = Modifier.fillMaxSize(), color = RideColors.background, content = content)
    }
}
