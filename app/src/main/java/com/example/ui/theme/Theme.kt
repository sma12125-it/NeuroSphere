package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NeuroDarkColorScheme = darkColorScheme(
    primary = NeuroCyan,
    onPrimary = NeuroVoid,
    primaryContainer = NeuroElectricBlue,
    onPrimaryContainer = NeuroStarWhite,
    secondary = NeuroViolet,
    onSecondary = NeuroStarWhite,
    secondaryContainer = NeuroSurfaceElevated,
    onSecondaryContainer = NeuroCyan,
    tertiary = NeuroElectricBlue,
    background = NeuroVoid,
    onBackground = NeuroTextPrimary,
    surface = NeuroSurface,
    onSurface = NeuroTextPrimary,
    surfaceVariant = NeuroSurfaceElevated,
    onSurfaceVariant = NeuroTextSecondary,
    outline = NeuroOutline,
    outlineVariant = NeuroOutlineSubtle,
    error = NeuroError,
    onError = NeuroVoid
)

private val NeuroShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NeuroSphereTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NeuroDarkColorScheme,
        typography = NeuroTypography,
        shapes = NeuroShapes,
        content = content
    )
}
