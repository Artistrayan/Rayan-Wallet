package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.wallet.AppLanguage

private val RayanDarkColorScheme = darkColorScheme(
    primary = VaultGold,
    onPrimary = OnVaultGold,
    primaryContainer = VaultGoldMuted,
    onPrimaryContainer = VaultGoldBright,
    secondary = TitaniumSecondary,
    onSecondary = ObsidianVoid,
    secondaryContainer = GraphiteHigh,
    onSecondaryContainer = TitaniumText,
    tertiary = TetherEmerald,
    onTertiary = ObsidianVoid,
    tertiaryContainer = TetherEmeraldContainer,
    onTertiaryContainer = TetherEmerald,
    background = ObsidianVoid,
    onBackground = TitaniumText,
    surface = GraphiteBase,
    onSurface = TitaniumText,
    surfaceVariant = GraphiteCard,
    onSurfaceVariant = TitaniumSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = GraphiteLow,
    surfaceContainer = GraphiteCard,
    surfaceContainerHigh = GraphiteHigh,
    surfaceContainerHighest = GraphiteHighest,
    outline = HairlineBorder,
    outlineVariant = HairlineSubtle,
    error = CrimsonError,
    onError = ObsidianVoid,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = CrimsonError
)

private val RayanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RayanWalletTheme(
    language: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = RayanDarkColorScheme,
            typography = buildRayanTypography(isPersian = language == AppLanguage.PERSIAN),
            shapes = RayanShapes,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    RayanWalletTheme(language = AppLanguage.ENGLISH, content = content)
}
