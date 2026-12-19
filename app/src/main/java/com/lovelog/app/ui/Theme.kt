package com.lovelog.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lovelog.app.model.AppSettings
import com.lovelog.app.model.PaletteMode
import com.lovelog.app.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class LovePalette(
    val dark: Boolean,
    val scheme: ColorScheme,
    val accent: Color,
    val period: Color,
    val predicted: Color,
    val fertile: Color,
    val ovulation: Color,
    val intimacy: Color,
    val backgroundTop: Color,
    val backgroundBottom: Color,
    val blobA: Color,
    val blobB: Color,
    val blobC: Color,
    val cardSolid: Color,
    val cardGlass: Color,
    val cardBorder: Color,
    val reduceTransparency: Boolean,
    val hasCustomBackground: Boolean
) {
    val periodSoft: Color get() = period.copy(alpha = if (dark) 0.28f else 0.18f)
    val predictedSoft: Color get() = predicted.copy(alpha = if (dark) 0.14f else 0.09f)
    val fertileSoft: Color get() = fertile.copy(alpha = if (dark) 0.18f else 0.14f)
    val intimacySoft: Color get() = intimacy.copy(alpha = if (dark) 0.20f else 0.15f)
    val methodUnprotected: Color get() = accent
    val methodProtected: Color get() = if (dark) lerp(accent, Color.White, 0.40f) else lerp(accent, Color.Black, 0.36f)
    val methodMixed: Color get() = if (dark) lerp(accent, Color(0xFFD8CADB), 0.50f) else lerp(accent, Color(0xFF6E6076), 0.50f)
    val methodUnprotectedSoft: Color get() = methodUnprotected.copy(alpha = if (dark) 0.20f else 0.12f)
    val methodProtectedSoft: Color get() = methodProtected.copy(alpha = if (dark) 0.20f else 0.12f)
    val methodMixedSoft: Color get() = methodMixed.copy(alpha = if (dark) 0.20f else 0.12f)
    val card: Color get() = cardSolid
    val glassTint: Color get() = if (dark) Color(0xFF2A2026).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.58f)
    val glassStroke: Color get() = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.72f)
}

val LocalLovePalette = compositionLocalOf<LovePalette> { error("LovePalette not provided") }

private val RoseLight = Color(0xFFC2185B)
private val RoseDark = Color(0xFFF48FB1)

val LoveShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
)

val LoveTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 27.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)
)

@Composable
fun rememberBackgroundBitmap(file: File?, revision: Int = 0): Bitmap? {
    val bitmap by produceState<Bitmap?>(initialValue = null, file?.absolutePath, file?.lastModified(), revision) {
        value = if (file == null || !file.exists()) null else withContext(Dispatchers.IO) {
            try { BitmapFactory.decodeFile(file.absolutePath) } catch (_: Exception) { null }
        }
    }
    return bitmap
}

private fun ensureLightPrimary(accent: Color): Color {
    var c = accent
    var guard = 0
    while (c.luminance() > 0.17f && guard < 24) {
        c = lerp(c, Color.Black, 0.09f)
        guard++
    }
    return c
}

private fun ensureDarkPrimary(accent: Color): Color {
    var c = accent
    var guard = 0
    while (c.luminance() < 0.44f && guard < 24) {
        c = lerp(c, Color.White, 0.10f)
        guard++
    }
    return c
}

private fun buildScheme(accent: Color, dark: Boolean): ColorScheme {
    return if (!dark) {
        val primary = ensureLightPrimary(accent)
        val onPrimaryContainer = lerp(accent, Color.Black, 0.52f)
        val surface = Color(0xFFF7F7F7)
        val container = lerp(accent, Color.White, 0.84f)
        val secondary = lerp(primary, Color(0xFF6B6B70), 0.35f)
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = container,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = ensureDarkPrimary(accent),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = lerp(Color(0xFFEFEFF1), accent, 0.10f),
            onSecondaryContainer = Color(0xFF2B2B2E),
            tertiary = lerp(primary, Color(0xFF6B6B70), 0.25f),
            onTertiary = Color.White,
            tertiaryContainer = lerp(Color(0xFFEFEFF1), accent, 0.08f),
            onTertiaryContainer = Color(0xFF2B2B2E),
            background = surface,
            onBackground = Color(0xFF1A1A1C),
            surface = surface,
            onSurface = Color(0xFF1A1A1C),
            surfaceVariant = Color(0xFFECECEE),
            onSurfaceVariant = Color(0xFF75757A),
            outline = Color(0xFFA8A8AD),
            outlineVariant = Color(0xFFE5E5E7),
            surfaceTint = primary,
            inverseSurface = Color(0xFF2C2C2E),
            inverseOnSurface = Color(0xFFF7F7F7),
            scrim = Color.Black,
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFE8E8EA),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainer = Color(0xFFF1F1F3),
            surfaceContainerHigh = Color(0xFFEBEBED),
            surfaceContainerHighest = Color(0xFFE5E5E7)
        )
    } else {
        val primary = ensureDarkPrimary(accent)
        val onPrimary = if (primary.luminance() > 0.38f) Color(0xFF2A121C) else Color.White
        val deepSurface = Color(0xFF0D0D0D)
        val container = lerp(Color(0xFF2A2A2D), accent, 0.22f)
        val onContainer = lerp(accent, Color.White, 0.80f)
        val secondary = lerp(primary, Color(0xFFD0D0D5), 0.35f)
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            inversePrimary = ensureLightPrimary(accent),
            secondary = secondary,
            onSecondary = Color(0xFF1A1A1C),
            secondaryContainer = Color(0xFF2A2A2D),
            onSecondaryContainer = Color(0xFFE8E8EA),
            tertiary = lerp(primary, Color(0xFFD0D0D5), 0.35f),
            onTertiary = Color(0xFF1A1A1C),
            tertiaryContainer = Color(0xFF2A2A2D),
            onTertiaryContainer = Color(0xFFE8E8EA),
            background = deepSurface,
            onBackground = Color(0xFFF2F2F2),
            surface = deepSurface,
            onSurface = Color(0xFFF2F2F2),
            surfaceVariant = Color(0xFF1F1F21),
            onSurfaceVariant = Color(0xFFA0A0A5),
            outline = Color(0xFF8A8A8E),
            outlineVariant = Color(0xFF2C2C2E),
            surfaceTint = primary,
            inverseSurface = Color(0xFFF2F2F2),
            inverseOnSurface = Color(0xFF1A1A1C),
            scrim = Color.Black,
            surfaceBright = Color(0xFF2C2C2E),
            surfaceDim = deepSurface,
            surfaceContainerLowest = Color(0xFF080808),
            surfaceContainerLow = Color(0xFF121214),
            surfaceContainer = Color(0xFF161618),
            surfaceContainerHigh = Color(0xFF1F1F21),
            surfaceContainerHighest = Color(0xFF28282B)
        )
    }
}

/**
 * 从壁纸中提取一个稳定、有存在感的主色。
 * 不依赖 Palette 的“vibrant”判断（很多插画壁纸会被判为 muted 甚至取不到色），
 * 改为按色相分桶并综合饱和度、明度与面积打分，再取优胜色相的加权平均色。
 */
internal fun extractAccent(bitmap: Bitmap): Color? {
    return try {
        val sampleW = 96
        val sampleH = 96
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        val pixels = IntArray(sampleW * sampleH)
        scaled.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (scaled !== bitmap) scaled.recycle()

        val hsv = FloatArray(3)
        val bucketCount = 24
        val weight = FloatArray(bucketCount)
        val sumR = FloatArray(bucketCount)
        val sumG = FloatArray(bucketCount)
        val sumB = FloatArray(bucketCount)
        val satSum = FloatArray(bucketCount)
        var fallbackR = 0f
        var fallbackG = 0f
        var fallbackB = 0f
        var fallbackWeight = 0f
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
            // 近白、近黑与灰调不参与主色竞争，避免壁纸大面积白色把取色拉灰。
            if (s >= 0.12f && v >= 0.16f) {
                val bucket = ((h / 360f) * bucketCount).toInt().coerceIn(0, bucketCount - 1)
                val w = s * s * (0.35f + 0.65f * v)
                weight[bucket] += w
                sumR[bucket] += r * w
                sumG[bucket] += g * w
                sumB[bucket] += b * w
                satSum[bucket] += s * w
            }
            if (s < 0.9f) {
                val w = 0.2f + v
                fallbackR += r * w
                fallbackG += g * w
                fallbackB += b * w
                fallbackWeight += w
            }
        }
        // 相邻色相桶合并打分，减少渐变壁纸因桶边界把同一色系拆散。
        var bestBucket = -1
        var bestScore = 0f
        for (i in 0 until bucketCount) {
            val score = weight[i] + weight[(i + 1) % bucketCount] * 0.6f + weight[(i + bucketCount - 1) % bucketCount] * 0.6f
            if (score > bestScore) {
                bestScore = score
                bestBucket = i
            }
        }
        if (bestBucket < 0 || weight[bestBucket] <= 0f) {
            if (fallbackWeight > 0f) {
                // 纯灰白壁纸：退回到带一点温度的浅灰，保证界面仍有柔和对比。
                return Color(
                    (fallbackR / fallbackWeight).toInt().coerceIn(48, 150),
                    (fallbackG / fallbackWeight).toInt().coerceIn(48, 150),
                    (fallbackB / fallbackWeight).toInt().coerceIn(48, 150)
                )
            }
            return null
        }
        var rr = sumR[bestBucket]
        var gg = sumG[bestBucket]
        var bb = sumB[bestBucket]
        var ww = weight[bestBucket]
        val neighbors = intArrayOf((bestBucket + 1) % bucketCount, (bestBucket + bucketCount - 1) % bucketCount)
        for (n in neighbors) {
            rr += sumR[n] * 0.35f
            gg += sumG[n] * 0.35f
            bb += sumB[n] * 0.35f
            ww += weight[n] * 0.35f
        }
        var color = Color(
            (rr / ww / 255f).coerceIn(0f, 1f),
            (gg / ww / 255f).coerceIn(0f, 1f),
            (bb / ww / 255f).coerceIn(0f, 1f)
        )
        // 适度提升饱和度，让莫奈取色在界面中更清晰但不过分荧光。
        val boosted = android.graphics.Color.RGBToHSV(
            (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt(), hsv
        )
        color = Color(
            android.graphics.Color.HSVToColor(
                floatArrayOf(hsv[0], hsv[1].coerceIn(0.42f, 0.86f), hsv[2].coerceIn(0.38f, 0.82f))
            )
        )
        color
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

@Composable
fun rememberLovePalette(settings: AppSettings, backgroundBitmap: Bitmap?, backgroundRevision: Int = 0): LovePalette {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val hasBackground = settings.backgroundFile != null
    val useSystemDynamic = settings.paletteMode == PaletteMode.MONET && !hasBackground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val imageAccent = remember(backgroundBitmap, settings.paletteMode, hasBackground, backgroundRevision) {
        if (settings.paletteMode == PaletteMode.MONET && hasBackground && backgroundBitmap != null) extractAccent(backgroundBitmap) else null
    }

    return remember(settings.themeMode, settings.paletteMode, settings.customAccentArgb, settings.reduceTransparency, hasBackground, dark, systemDark, imageAccent, useSystemDynamic, backgroundBitmap?.generationId, backgroundRevision) {
        val scheme: ColorScheme
        val accent: Color
        if (useSystemDynamic) {
            scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            accent = scheme.primary
        } else {
            val baseAccent = when (settings.paletteMode) {
                PaletteMode.ROSE -> if (dark) RoseDark else RoseLight
                PaletteMode.CUSTOM -> Color(settings.customAccentArgb)
                PaletteMode.MONET -> imageAccent
                    ?: settings.monetAccentArgb?.let { Color(it) }
                    ?: (if (dark) RoseDark else RoseLight)
            }
            scheme = buildScheme(baseAccent, dark)
            accent = scheme.primary
        }

        val period = accent
        val predicted = accent
        val fertile = if (dark) Color(0xFFC5B2FF) else Color(0xFF7B61C9)
        val ovulation = accent
        val intimacy = accent
        val top = if (dark) Color(0xFF111111) else Color(0xFFF8F8F8)
        val bottom = if (dark) Color(0xFF0B0B0B) else Color(0xFFF2F2F3)
        val cardSolid = if (dark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
        val cardGlass = cardSolid
        val border = if (dark) Color(0xFF2E2E31) else Color(0xFFEAEAEC)
        LovePalette(
            dark = dark,
            scheme = scheme,
            accent = accent,
            period = period,
            predicted = predicted,
            fertile = fertile,
            ovulation = ovulation,
            intimacy = intimacy,
            backgroundTop = top,
            backgroundBottom = bottom,
            blobA = Color.Transparent,
            blobB = Color.Transparent,
            blobC = Color.Transparent,
            cardSolid = cardSolid,
            cardGlass = cardGlass,
            cardBorder = border,
            reduceTransparency = settings.reduceTransparency,
            hasCustomBackground = hasBackground
        )
    }
}

@Composable
fun LoveLogTheme(palette: LovePalette, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLovePalette provides palette) {
        MaterialTheme(colorScheme = palette.scheme, typography = LoveTypography, shapes = LoveShapes, content = content)
    }
}
