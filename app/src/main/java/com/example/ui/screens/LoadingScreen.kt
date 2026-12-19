package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.SettingsEntity
import com.example.ui.components.AppMotion
import com.example.ui.components.UiEngineWarmupSandbox
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalVaultPalette
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val BrandCobaltGlow = Color(0xFF4F6BFF)

private data class SplashMetrics(
    val iconSize: Dp,
    val cornerRadius: Dp,
    val stageSize: Dp,
    val wordmarkGap: Dp,
    val wordmarkSize: TextUnit,
    val progressWidth: Dp,
    val bottomPadding: Dp
)

/**
 * Refined, minimal, zero-recomposition-per-frame cold-start splash screen reflecting Goony's
 * visual identity (flat-top rounded hexagon echo + parallax adaptive bunny emblem + Lexend
 * wordmark).
 *
 * Performance & stability guarantees:
 * - Zero new assets or libraries: reuses the adaptive icon layers downsampled to exact target
 *   pixel bounds (`RGB_565` for the opaque background, `ARGB_8888` for the foreground).
 * - All per-frame motion is read inside `graphicsLayer`, `drawBehind`, `drawWithContent`, and
 *   `Canvas` draw scopes with pre-allocated `Path` / `PathMeasure` instances (0 recompositions/frame).
 * - Automatically syncs with 60/90/120/144Hz display VSYNC and respects system reduced-motion scale.
 * - On warm start or Activity recreation (`showSplashVisuals = false`), renders only a lightweight
 *   theme-matched opaque curtain during the brief security gate so the splash never replays.
 * - Displays the subtle bottom progress hairline and stage label only after a 420ms grace delay
 *   so fast launches stay calm and uncluttered without flashing transient status text.
 */
@Composable
fun LoadingScreen(
    progress: Float,
    stageLabel: String,
    settings: SettingsEntity,
    modifier: Modifier = Modifier,
    showSplashVisuals: Boolean = true,
    isReducedMotion: Boolean = false,
    isBlockingInput: Boolean = true,
    exitProgressProvider: () -> Float = { 0f },
    onWarmupProgress: (Float, String) -> Unit = { _, _ -> },
    onWarmupComplete: () -> Unit = {}
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val secondary = MaterialTheme.colorScheme.secondary
    val bgLuminance = remember(palette.bg) { palette.bg.luminance() }
    val isLight = bgLuminance > 0.45f
    val isAmoled = bgLuminance < 0.005f

    // Blend a touch of the emblem's signature cobalt into the active theme accent for cohesive aura
    val auraPrimary = remember(accent, isLight) {
        lerp(accent, BrandCobaltGlow, if (isLight) 0.35f else 0.45f)
    }
    val auraSecondary = remember(secondary, accent) {
        lerp(secondary, accent, 0.35f)
    }

    // Intercept Back only while startup is actively gating content; release immediately as exit starts
    BackHandler(enabled = isBlockingInput) {}

    val inputGuardModifier = if (isBlockingInput) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("loading_screen_root")
            .then(inputGuardModifier)
    ) {
        // Lightweight 2-VSYNC settlement hook
        if (isBlockingInput && showSplashVisuals) {
            UiEngineWarmupSandbox(
                settings = settings,
                onProgressUpdate = onWarmupProgress,
                onWarmupComplete = onWarmupComplete
            )
        }

        // Fast-path solid curtain for warm start / Activity recreation (zero splash replay)
        if (!showSplashVisuals) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (1f - exitProgressProvider()).coerceIn(0f, 1f)
                    }
                    .background(palette.bg)
            )
            return@Box
        }

        val emblemAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }
        val emblemScale = remember { Animatable(if (isReducedMotion) 1f else 0.84f) }
        val bgZoom = remember { Animatable(if (isReducedMotion) 1f else 1.16f) }
        val bunnyPeek = remember { Animatable(if (isReducedMotion) 1f else 0f) }
        val hexEnter = remember { Animatable(if (isReducedMotion) 1f else 0f) }
        val hexTrace = remember { Animatable(if (isReducedMotion) 1f else 0f) }
        val sheenSweep = remember { Animatable(if (isReducedMotion) 1.6f else -0.6f) }
        val wordmarkEnter = remember { Animatable(if (isReducedMotion) 1f else 0f) }
        val statusReveal = remember { Animatable(0f) }
        val ambientPulse = remember { Animatable(0f) }
        val latestBlockingInput by rememberUpdatedState(isBlockingInput)

        LaunchedEffect(isReducedMotion) {
            coroutineScope {
                if (!isReducedMotion) {
                    launch {
                        emblemAlpha.animateTo(1f, tween(durationMillis = 200, easing = FastOutSlowInEasing))
                    }
                    launch {
                        emblemScale.animateTo(
                            1f,
                            spring(dampingRatio = 0.78f, stiffness = 360f)
                        )
                    }
                    launch {
                        bgZoom.animateTo(1f, tween(durationMillis = 520, easing = AppMotion.SmoothEaseOut))
                    }
                    launch {
                        delay(45L)
                        bunnyPeek.animateTo(
                            1f,
                            spring(dampingRatio = 0.70f, stiffness = 285f)
                        )
                    }
                    launch {
                        hexEnter.animateTo(
                            1f,
                            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 260f)
                        )
                    }
                    launch {
                        delay(30L)
                        hexTrace.animateTo(1f, tween(durationMillis = 540, easing = AppMotion.SmoothEaseOut))
                    }
                    launch {
                        delay(150L)
                        sheenSweep.animateTo(1.6f, tween(durationMillis = 480, easing = AppMotion.SmoothEaseOut))
                    }
                    launch {
                        delay(90L)
                        wordmarkEnter.animateTo(1f, tween(durationMillis = 360, easing = AppMotion.SmoothEaseOut))
                    }
                }
                // Quiet grace delay: only show the bottom readiness hairline on genuinely slower startups
                launch {
                    delay(if (isReducedMotion) 280L else 420L)
                    if (latestBlockingInput) {
                        statusReveal.animateTo(1f, tween(durationMillis = if (isReducedMotion) 1 else 220))
                    }
                }
                // Calm slow breathing glow only if the splash remains visible past the initial entrance
                if (!isReducedMotion) {
                    launch {
                        delay(560L)
                        while (isActive) {
                            ambientPulse.animateTo(1f, tween(durationMillis = 1_350, easing = FastOutSlowInEasing))
                            ambientPulse.animateTo(0f, tween(durationMillis = 1_350, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
        }

        val animatedProgressState = animateFloatAsState(
            targetValue = progress.coerceIn(0.06f, 1f),
            animationSpec = tween(
                durationMillis = if (isReducedMotion) 1 else 260,
                easing = AppMotion.SmoothEaseOut
            ),
            label = "splash_progress_fill"
        )

        val resolvedStageText = stageLabel.ifBlank {
            stringResource(R.string.loading_stage_preparing)
        }

        val innerHexPath = remember { Path() }
        val outerHexPath = remember { Path() }
        val traceSegmentPath = remember { Path() }
        val pathMeasure = remember { PathMeasure() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val exitP = exitProgressProvider().coerceIn(0f, 1f)
                    // Hold full backdrop briefly so emblem lift leads the dissolve seamlessly
                    val curtainFade = ((exitP - 0.12f) / 0.88f).coerceIn(0f, 1f)
                    alpha = 1f - curtainFade
                }
                .drawBehind {
                    drawRect(color = palette.bg)
                    val enter = hexEnter.value
                    val pulse = ambientPulse.value
                    val exitP = exitProgressProvider().coerceIn(0f, 1f)
                    val envelope = (enter * (1f - exitP * 1.15f)).coerceIn(0f, 1f)
                    if (envelope > 0.005f) {
                        val center = Offset(size.width * 0.5f, size.height * 0.48f)
                        val primaryRadius = size.minDimension * (0.44f + 0.04f * pulse)
                        val baseAlpha = when {
                            isAmoled -> 0.12f + 0.04f * pulse
                            isLight -> 0.11f + 0.03f * pulse
                            else -> 0.17f + 0.05f * pulse
                        } * envelope
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    auraPrimary.copy(alpha = baseAlpha),
                                    auraSecondary.copy(alpha = baseAlpha * 0.34f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = primaryRadius.coerceAtLeast(1f)
                            ),
                            radius = primaryRadius,
                            center = center
                        )
                    }
                }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 32.dp)
        ) {
            val metrics = remember(maxWidth, maxHeight) {
                when {
                    maxHeight < 520.dp -> SplashMetrics(
                        iconSize = 76.dp,
                        cornerRadius = 22.dp,
                        stageSize = 180.dp,
                        wordmarkGap = 16.dp,
                        wordmarkSize = 20.sp,
                        progressWidth = 120.dp,
                        bottomPadding = 18.dp
                    )
                    maxWidth >= 600.dp && maxHeight >= 700.dp -> SplashMetrics(
                        iconSize = 112.dp,
                        cornerRadius = 32.dp,
                        stageSize = 264.dp,
                        wordmarkGap = 24.dp,
                        wordmarkSize = 26.sp,
                        progressWidth = 160.dp,
                        bottomPadding = 44.dp
                    )
                    else -> SplashMetrics(
                        iconSize = 94.dp,
                        cornerRadius = 27.dp,
                        stageSize = 224.dp,
                        wordmarkGap = 22.dp,
                        wordmarkSize = 23.sp,
                        progressWidth = 136.dp,
                        bottomPadding = 34.dp
                    )
                }
            }

            val density = LocalDensity.current
            val targetIconPx = with(density) { metrics.iconSize.roundToPx() }
            val peekOffsetXPx = with(density) { 9.dp.toPx() }
            val peekOffsetYPx = with(density) { 18.dp.toPx() }
            val wordmarkShiftPx = with(density) { 10.dp.toPx() }
            val exitLiftPx = with(density) { 14.dp.toPx() }

            val bgBitmap = rememberDownsampledIconBitmap(
                resId = R.drawable.ic_launcher_background,
                targetPx = targetIconPx,
                opaqueRgb565 = true
            )
            val fgBitmap = rememberDownsampledIconBitmap(
                resId = R.drawable.ic_launcher_foreground,
                targetPx = targetIconPx,
                opaqueRgb565 = false
            )

            // Centerpiece: Hex-aperture echo rings + parallax adaptive emblem + Lexend wordmark
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = if (maxHeight < 520.dp) 12.dp else 28.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(metrics.stageSize)
                ) {
                    // Concentric flat-top rounded hexagons echoing Goony's icon geometry
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val enter = hexEnter.value
                        val trace = hexTrace.value
                        val pulse = ambientPulse.value
                        val exitP = exitProgressProvider().coerceIn(0f, 1f)
                        val ringVisibility = (enter * (1f - exitP * 1.45f)).coerceIn(0f, 1f)
                        if (ringVisibility <= 0.005f) return@Canvas

                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val minDim = size.minDimension
                        val innerRadius = minDim * 0.345f
                        val outerRadius = minDim * 0.445f

                        val innerScale = (0.78f + 0.22f * enter) * (1f + 0.015f * pulse + 0.22f * exitP)
                        val outerScale = (0.72f + 0.28f * enter) * (1f + 0.025f * pulse + 0.32f * exitP)
                        val rotationDeg = (-9f * (1f - enter)) + (10f * exitP)

                        val hairlineColor = if (isLight) {
                            palette.textPrimary.copy(alpha = 0.08f * ringVisibility)
                        } else {
                            Color.White.copy(alpha = (if (isAmoled) 0.09f else 0.10f) * ringVisibility)
                        }
                        val outerHairlineColor = auraPrimary.copy(
                            alpha = (if (isLight) 0.12f else 0.16f) * ringVisibility
                        )

                        buildRoundedHexagonPath(innerHexPath, cx, cy, innerRadius, cornerRatio = 0.22f)
                        buildRoundedHexagonPath(outerHexPath, cx, cy, outerRadius, cornerRatio = 0.22f)

                        // Outer soft hairline
                        rotate(degrees = rotationDeg * 0.65f, pivot = Offset(cx, cy)) {
                            scale(scale = outerScale, pivot = Offset(cx, cy)) {
                                drawPath(
                                    path = outerHexPath,
                                    color = outerHairlineColor,
                                    style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round)
                                )
                            }
                        }

                        // Inner crisp hairline + animated luminous trace arc
                        rotate(degrees = rotationDeg, pivot = Offset(cx, cy)) {
                            scale(scale = innerScale, pivot = Offset(cx, cy)) {
                                drawPath(
                                    path = innerHexPath,
                                    color = hairlineColor,
                                    style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round)
                                )

                                if (trace > 0.01f) {
                                    pathMeasure.setPath(innerHexPath, forceClosed = true)
                                    val totalLen = pathMeasure.length
                                    val head = totalLen * trace
                                    val arcSpan = totalLen * (0.34f * (1f - 0.55f * (trace - 0.65f).coerceAtLeast(0f) / 0.35f))
                                    val tail = (head - arcSpan).coerceAtLeast(0f)
                                    traceSegmentPath.reset()
                                    if (pathMeasure.getSegment(tail, head, traceSegmentPath, startWithMoveTo = true)) {
                                        val arcAlpha = ((1f - (trace - 0.72f).coerceAtLeast(0f) / 0.28f) * ringVisibility)
                                            .coerceIn(0f, 1f)
                                        if (arcAlpha > 0.01f) {
                                            drawPath(
                                                path = traceSegmentPath,
                                                brush = Brush.linearGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        auraPrimary.copy(alpha = 0.85f * arcAlpha),
                                                        Color.White.copy(alpha = (if (isLight) 0.55f else 0.75f) * arcAlpha)
                                                    ),
                                                    start = Offset(cx - innerRadius, cy - innerRadius),
                                                    end = Offset(cx + innerRadius, cy + innerRadius)
                                                ),
                                                style = Stroke(
                                                    width = 1.75.dp.toPx(),
                                                    cap = StrokeCap.Round,
                                                    join = StrokeJoin.Round
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Adaptive layered squircle emblem with parallax peeking bunny + specular glass rim
                    val iconShape = RoundedCornerShape(metrics.cornerRadius)
                    val rimBrush = remember(isLight, auraPrimary) {
                        Brush.linearGradient(
                            colors = if (isLight) {
                                listOf(
                                    Color.White.copy(alpha = 0.85f),
                                    Color.Black.copy(alpha = 0.08f)
                                )
                            } else {
                                listOf(
                                    Color.White.copy(alpha = 0.34f),
                                    auraPrimary.copy(alpha = 0.20f),
                                    Color.White.copy(alpha = 0.06f)
                                )
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(metrics.iconSize)
                            .testTag("splash_emblem")
                            .graphicsLayer {
                                val exitP = exitProgressProvider().coerceIn(0f, 1f)
                                val s = emblemScale.value * (1f + 0.13f * exitP)
                                scaleX = s
                                scaleY = s
                                translationY = -exitLiftPx * exitP
                                alpha = (emblemAlpha.value * (1f - exitP * 1.35f)).coerceIn(0f, 1f)
                            }
                            .drawBehind {
                                // Soft ambient drop-glow without expensive hardware blur clipping
                                val glowR = size.maxDimension * 0.78f
                                val center = Offset(size.width * 0.5f, size.height * 0.56f)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            BrandCobaltGlow.copy(alpha = if (isLight) 0.26f else 0.38f),
                                            BrandCobaltGlow.copy(alpha = if (isLight) 0.08f else 0.12f),
                                            Color.Transparent
                                        ),
                                        center = center,
                                        radius = glowR
                                    ),
                                    radius = glowR,
                                    center = center
                                )
                            }
                            .clip(iconShape)
                            .background(BrandCobaltGlow)
                            .drawWithContent {
                                drawContent()
                                // Single diagonal specular sheen sweep across the squircle
                                val sweep = sheenSweep.value
                                if (sweep > -0.55f && sweep < 1.55f) {
                                    val bandWidth = size.width * 0.42f
                                    val xCenter = size.width * sweep
                                    val sheenAlpha = if (isLight) 0.22f else 0.20f
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = sheenAlpha),
                                                Color.Transparent
                                            ),
                                            start = Offset(xCenter - bandWidth, 0f),
                                            end = Offset(xCenter + bandWidth, size.height)
                                        )
                                    )
                                }
                            }
                            .border(width = 1.dp, brush = rimBrush, shape = iconShape)
                    ) {
                        if (bgBitmap != null && fgBitmap != null) {
                            Image(
                                bitmap = bgBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val z = bgZoom.value
                                        scaleX = z
                                        scaleY = z
                                    }
                            )
                            Image(
                                bitmap = fgBitmap,
                                contentDescription = stringResource(R.string.loading_logo_content_description),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val p = bunnyPeek.value
                                        val inv = 1f - p
                                        translationX = peekOffsetXPx * inv
                                        translationY = peekOffsetYPx * inv
                                        rotationZ = -6.5f * inv
                                        val s = 0.90f + 0.10f * p
                                        scaleX = s
                                        scaleY = s
                                        alpha = (p * 1.45f).coerceIn(0f, 1f)
                                    }
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_icon_full),
                                contentDescription = stringResource(R.string.loading_logo_content_description),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(metrics.wordmarkGap - 38.dp.coerceAtMost(metrics.wordmarkGap * 0.45f)))

                // Crisp Lexend brand wordmark
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = metrics.wordmarkSize,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    ),
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .testTag("splash_wordmark")
                        .graphicsLayer {
                            val enter = wordmarkEnter.value
                            val exitP = exitProgressProvider().coerceIn(0f, 1f)
                            translationY = (wordmarkShiftPx * (1f - enter)) + (wordmarkShiftPx * exitP)
                            val sx = 1.05f - 0.05f * enter
                            scaleX = sx
                            alpha = (enter * (1f - exitP * 1.75f)).coerceIn(0f, 1f)
                        }
                )
            }

            // Quiet bottom readiness hairline + status caption (fades in only on slower startups > 420ms)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = metrics.bottomPadding)
                    .graphicsLayer {
                        val exitP = exitProgressProvider().coerceIn(0f, 1f)
                        alpha = (statusReveal.value * (1f - exitP * 2.2f)).coerceIn(0f, 1f)
                        translationY = wordmarkShiftPx * 0.6f * (1f - statusReveal.value + exitP)
                    }
            ) {
                val trackColor = if (isLight) {
                    Color.Black.copy(alpha = 0.08f)
                } else {
                    Color.White.copy(alpha = 0.10f)
                }
                Canvas(
                    modifier = Modifier
                        .width(metrics.progressWidth)
                        .height(3.dp)
                        .clip(CircleShape)
                        .testTag("loading_progress_bar")
                ) {
                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColor, cornerRadius = radius)
                    val fillW = (size.width * animatedProgressState.value).coerceIn(size.height, size.width)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(auraSecondary, auraPrimary)
                        ),
                        size = Size(fillW, size.height),
                        cornerRadius = radius
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedContent(
                    targetState = resolvedStageText,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "loading_stage_label_transition"
                ) { labelText ->
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp
                        ),
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("loading_stage_label")
                    )
                }
            }
        }
    }
}

/**
 * Decodes a `drawable-nodpi` bitmap downsampled to the smallest power-of-two factor covering
 * [targetPx], avoiding multi-megabyte full-resolution (1080x1080) allocations during splash.
 */
@Composable
private fun rememberDownsampledIconBitmap(
    @DrawableRes resId: Int,
    targetPx: Int,
    opaqueRgb565: Boolean
): ImageBitmap? {
    val context = LocalContext.current
    val safeTarget = targetPx.coerceIn(64, 512)
    return remember(resId, safeTarget, opaqueRgb565) {
        runCatching {
            val resources = context.resources
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(resources, resId, bounds)
            val srcMin = minOf(bounds.outWidth, bounds.outHeight)
            if (srcMin <= 0) return@runCatching null
            var sampleSize = 1
            while ((srcMin / (sampleSize * 2)) >= safeTarget) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = if (opaqueRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                inScaled = false
            }
            BitmapFactory.decodeResource(resources, resId, decodeOpts)?.asImageBitmap()
        }.getOrNull()
    }
}

/**
 * Populates [path] with a flat-top regular hexagon with smooth quadratic-bezier rounded vertices,
 * matching the rounded hexagon silhouette inside Goony's adaptive launcher background.
 */
private fun buildRoundedHexagonPath(
    path: Path,
    cx: Float,
    cy: Float,
    radius: Float,
    cornerRatio: Float = 0.22f
) {
    path.reset()
    val vx = FloatArray(6)
    val vy = FloatArray(6)
    for (i in 0 until 6) {
        val angleRad = (i * 60.0) * (PI / 180.0)
        vx[i] = cx + (radius * cos(angleRad)).toFloat()
        vy[i] = cy + (radius * sin(angleRad)).toFloat()
    }
    for (i in 0 until 6) {
        val prev = (i + 5) % 6
        val next = (i + 1) % 6
        val startX = vx[i] + (vx[prev] - vx[i]) * cornerRatio
        val startY = vy[i] + (vy[prev] - vy[i]) * cornerRatio
        val endX = vx[i] + (vx[next] - vx[i]) * cornerRatio
        val endY = vy[i] + (vy[next] - vy[i]) * cornerRatio
        if (i == 0) {
            path.moveTo(startX, startY)
        } else {
            path.lineTo(startX, startY)
        }
        path.quadraticTo(vx[i], vy[i], endX, endY)
    }
    path.close()
}
