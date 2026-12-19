package de.moritzbelli.gapmin.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.moritzbelli.gapmin.R
import de.moritzbelli.gapmin.core.ActivityType
import de.moritzbelli.gapmin.core.RunCategory

/**
 * Gapmin design tokens (docs/DESIGN.md), the native counterpart of web/src/styles/tokens.css.
 * New components use only these values.
 */
object G {
    // Surfaces: near-black base, elevation by white alpha (OLED-friendly)
    val bg = Color(0xFF060708)
    val surface1 = Color.White.copy(alpha = 0.028f)
    /** Panel surface (no frame). */
    val panel = Color.White.copy(alpha = 0.034f)
    val surface2 = Color.White.copy(alpha = 0.05f)
    val surface3 = Color.White.copy(alpha = 0.08f)
    val surfaceSolid = Color(0xFF101113)
    /** Opaque panel colour, for rings around markers drawn on a panel. */
    val panelSolid = Color(0xFF0F1012)
    val hairline = Color.White.copy(alpha = 0.07f)
    val hairlineStrong = Color.White.copy(alpha = 0.14f)

    // Text
    val text1 = Color(0xFFF4F5F6)
    val text2 = Color(0xFFF4F5F6).copy(alpha = 0.72f)
    /** 52 % white: ≥ 4,5 : 1 on the panels (v3, was 36 %). */
    val text3 = Color(0xFFF4F5F6).copy(alpha = 0.52f)

    // Accent: exactly one brand colour (focus, active, selection)
    val accent = Color(0xFFD4FF3A)
    val accentSoft = Color(0xFFD4FF3A).copy(alpha = 0.12f)
    val onAccent = Color(0xFF0B0C0D)

    // Data colours
    val runEasy = Color(0xFF4ADE80)
    val runRecovery = Color(0xFF2EE6D0)
    val runLong = Color(0xFF60A5FA)
    val runTempo = Color(0xFFFB923C)
    val runIntervals = Color(0xFFF472B6)
    val runTrail = Color(0xFFFACC15)
    const val GLOW = 0.45f

    // Identity colours, one per measured quantity (DESIGN.md v3). The four day channels (heart, stress, Body Battery,
    // steps) pass the colour-vision checks pairwise on the panel surface. Text never takes these colours.
    val heart = Color(0xFFF0587A)
    val stress = Color(0xFFCF9010)
    val battery = Color(0xFF00A5A0)
    val activity = Color(0xFF3A86F0)
    val hrvColor = Color(0xFF9887EF)
    val sleepColor = Color(0xFF6A4CE2)
    val oxygen = Color(0xFF60A5FA)
    val breath = Color(0xFF5EEAD4)

    // Sleep stages: colour and height in the hypnogram (awake is ochre, no longer the stress orange)
    val stageDeep = Color(0xFF6A4CE2)
    val stageLight = Color(0xFF338CED)
    val stageRem = Color(0xFFD96BC4)
    val stageAwake = Color(0xFFBF8E2F)

    /** Stress categories as one hue, quantity by strength (rest → high). */
    val stressRest = mix(stress, 0.30f)
    val stressLow = mix(stress, 0.55f)
    val stressMed = mix(stress, 0.78f)
    val stressHigh = stress

    /** Heart-rate zones Z1–Z5 as one ramp of the heart colour. */
    val zone1 = mix(heart, 0.26f)
    val zone2 = mix(heart, 0.44f)
    val zone3 = mix(heart, 0.62f)
    val zone4 = mix(heart, 0.81f)
    val zone5 = heart

    // Assessment (reserved): only as a pill or dot next to a word, never as the colour of a number or a verdict text.
    val good = Color(0xFF0AAC23)
    val bad = Color(0xFFDC3C3D)
    /** Serious (between caution and bad). */
    val serious = Color(0xFFF18A59)

    // Space (4 dp grid)
    val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp

    // Shape
    val rSm = 10.dp; val rMd = 16.dp; val rLg = 26.dp

    /** Training-load series. */
    val fitness = Color(0xFF3A86F0)
    val fatigue = Color(0xFFE24D8B)
    /** Form (TSB) line; its bars diverge fitness ↔ fatigue around a grey middle. */
    val form = Color(0xFFF4F5F6)
    val caution = Color(0xFFFBB315)

    // Motion
    val easeOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val easeInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    const val T_FAST = 120
    const val T_BASE = 220
    const val T_SLOW = 420
    const val T_DRAW = 900
    const val T_HERO = 1400
    /** Delay between staggered sections. */
    const val STAGGER = 45L

    fun typeColor(t: ActivityType) = when (t) {
        ActivityType.RUN -> runEasy
        ActivityType.HIKE -> runTrail
        ActivityType.BIKE -> runTempo
    }

    fun runColor(c: RunCategory) = when (c) {
        RunCategory.EASY -> runEasy
        RunCategory.RECOVERY -> runRecovery
        RunCategory.LONG -> runLong
        RunCategory.TEMPO -> runTempo
        RunCategory.INTERVALS -> runIntervals
        RunCategory.TRAIL -> runTrail
    }

    /** Sleep score and score parts: identity colour, the value is carried by length, not by hue. */
    fun scoreColor(s: Double?) = if (s == null) surface3 else sleepColor

    /** Solid step of a colour on the panel surface (`f` = 0 surface … 1 full colour). */
    fun mix(c: Color, f: Float): Color = androidx.compose.ui.graphics.lerp(Color(0xFF101113), c, f)
}

val Inter = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

/** Monospace for labels, axes and statistics (the "instrument" layer); Inter carries values and text. */
val Mono = FontFamily(
    Font(R.font.jbmono_regular, FontWeight.Normal),
    Font(R.font.jbmono_medium, FontWeight.Medium),
)

/** Type scale for phones (web sizes scaled to a 360–430 dp wide screen). */
object T {
    private val base = TextStyle(fontFamily = Inter, color = G.text1, fontFeatureSettings = "tnum")
    private val mono = TextStyle(fontFamily = Mono, color = G.text3)
    /** Hero figure (score, Body Battery). */
    val hero = base.copy(fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.05).em, lineHeight = 64.sp)
    /** Screen title. */
    val title = base.copy(fontSize = 30.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.03).em, lineHeight = 34.sp)
    val display = base.copy(fontSize = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.045).em, lineHeight = 42.sp)
    val xxl = base.copy(fontSize = 30.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.035).em, lineHeight = 32.sp)
    val xl = base.copy(fontSize = 24.sp, fontWeight = FontWeight.Light, letterSpacing = (-0.035).em, lineHeight = 26.sp)
    val lg = base.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.02).em, lineHeight = 24.sp)
    val md = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 21.sp)
    val mdMedium = md.copy(fontWeight = FontWeight.Medium)
    val sm = base.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = G.text2, lineHeight = 18.sp)
    /** Section and value labels: monospace caps. */
    val label = mono.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.08.em, lineHeight = 14.sp)
    val unit = base.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal, color = G.text3)
    /** Statistics, meta lines, deltas. */
    val stat = mono.copy(fontSize = 11.sp, color = G.text2, lineHeight = 15.sp)
    /** Chart axes. */
    val axis = mono.copy(fontSize = 10.sp, color = G.text3)
    /** Small names (tiles, table columns): Inter, not capitalised (v3: only section titles are mono caps). */
    val name = base.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal, color = G.text2, lineHeight = 16.sp, fontFeatureSettings = "")
}

/** App-wide text enlargement on top of the system font size; only sp is affected, dp layout stays as is. */
const val TEXT_SCALE = 1.12f

@Composable
fun GapminTheme(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * TEXT_SCALE)) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = G.accent,
            onPrimary = G.onAccent,
            background = G.bg,
            surface = G.surfaceSolid,
            onSurface = G.text1,
            onBackground = G.text1,
            surfaceVariant = G.surface3,
            outline = G.hairlineStrong,
            error = G.bad,
        ),
        content = content,
    )
    }
}
