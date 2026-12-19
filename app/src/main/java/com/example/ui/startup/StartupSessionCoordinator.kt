package com.example.ui.startup

import android.content.Context
import android.provider.Settings
import androidx.annotation.ColorInt
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Snapshot of the user's last persisted theme surface used during Frame 0 window creation
 * before Room emits [com.example.data.local.entity.SettingsEntity].
 */
data class CachedWindowTheme(
    val themeName: String,
    @ColorInt val backgroundColorInt: Int,
    val isLight: Boolean
)

/**
 * Process-scoped coordinator governing the one-shot cold-start splash lifecycle,
 * warm-start / Activity-recreation suppression, and post-reveal deferred background warmup.
 */
object StartupSessionCoordinator {
    private const val PREFS_FAST = "startup_prefs_v1"
    private const val PREFS_LEGACY = "vault_prefs"
    private const val KEY_SNAPSHOT_SAVED = "startup_theme_snapshot_saved"
    private const val KEY_THEME_NAME = "startup_theme_name"

    private const val COLOR_DARK: Int = 0xFF151618.toInt()
    private const val COLOR_AMOLED: Int = 0xFF000000.toInt()
    private const val COLOR_LIGHT: Int = 0xFFF2F2F7.toInt()

    private val initialSplashCompleted = AtomicBoolean(false)

    @Volatile
    private var initialRevealDeferred: CompletableDeferred<Unit> = CompletableDeferred()

    fun isInitialSplashCompleted(): Boolean = initialSplashCompleted.get()

    /**
     * Suppresses the animated splash before [com.example.ui.MainViewModel] initializes when an
     * Activity is recreated from a saved instance state (e.g. non-retained config change or
     * process-death restoration) so users never see a repeated splash.
     */
    fun suppressForRecreation() {
        initialSplashCompleted.set(true)
    }

    /**
     * Marks the one-shot cold-start splash animation as completed for the rest of this process.
     */
    fun markInitialSplashCompleted() {
        initialSplashCompleted.set(true)
    }

    /**
     * Signals that the initial reveal transition has settled so deferred non-critical background
     * maintenance (WorkManager scheduling, WebView cache cleanup, download recovery, index warms)
     * may run without competing with first-frame rendering.
     */
    fun markInitialRevealFinished() {
        initialSplashCompleted.set(true)
        initialRevealDeferred.complete(Unit)
    }

    /**
     * Suspends until [markInitialRevealFinished] is invoked or [timeoutMs] elapses (whichever
     * happens first). Returns immediately if already completed.
     */
    suspend fun awaitInitialRevealOrTimeout(timeoutMs: Long = 2_500L) {
        val deferred = initialRevealDeferred
        if (deferred.isCompleted) return
        withTimeoutOrNull(timeoutMs.coerceAtLeast(0L)) {
            deferred.await()
        }
    }

    fun shouldPlayColdStartSplash(isActivityRecreated: Boolean = false): Boolean {
        return !isActivityRecreated && !initialSplashCompleted.get()
    }

    fun resolveCachedWindowTheme(context: Context): CachedWindowTheme {
        return runCatching {
            val fastPrefs = context.getSharedPreferences(PREFS_FAST, Context.MODE_PRIVATE)
            val prefs = if (fastPrefs.getBoolean(KEY_SNAPSHOT_SAVED, false)) {
                fastPrefs
            } else {
                context.getSharedPreferences(PREFS_LEGACY, Context.MODE_PRIVATE)
            }
            val rawName = prefs.getString(KEY_THEME_NAME, "Dark").orEmpty().ifBlank { "Dark" }
            when (rawName.lowercase()) {
                "amoled" -> CachedWindowTheme("Amoled", COLOR_AMOLED, isLight = false)
                "light" -> CachedWindowTheme("Light", COLOR_LIGHT, isLight = true)
                else -> CachedWindowTheme("Dark", COLOR_DARK, isLight = false)
            }
        }.getOrElse {
            CachedWindowTheme("Dark", COLOR_DARK, isLight = false)
        }
    }

    fun resolveAnimatorDurationScale(context: Context): Float {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ).coerceAtLeast(0f)
        }.getOrDefault(1f)
    }

    /**
     * Computes a crisp, balanced exit transition duration synchronized between the outgoing
     * splash layer and incoming root content. Returns 0 when reduced motion is active or
     * when the splash visuals are skipped on warm start / recreation.
     */
    fun computeSplashExitDurationMs(
        appMotionDurationMs: Int,
        animatorScale: Float,
        showSplashVisuals: Boolean
    ): Int {
        if (!showSplashVisuals || animatorScale <= 0.01f) return 0
        val scaled = (appMotionDurationMs.coerceIn(100, 700) * 0.72f * animatorScale.coerceIn(0.5f, 1.5f)).toInt()
        return scaled.coerceIn(220, 420)
    }

    /**
     * Computes the minimum display floor so a fast cold start never flashes a half-drawn frame,
     * while staying noticeably snappy and dropping to 0ms on warm start / Activity recreation.
     */
    fun computeSplashMinFloorMs(
        shouldPlaySplash: Boolean,
        animatorScale: Float,
        appMotionDurationMs: Int
    ): Long {
        if (!shouldPlaySplash) return 0L
        if (animatorScale <= 0.01f) return 140L
        val clampedMotion = appMotionDurationMs.coerceIn(100, 700)
        // Maps 100ms..700ms user motion speed -> 340ms..580ms (default 500ms -> 500ms)
        val fraction = (clampedMotion - 100f) / 600f
        return (340L + (fraction * 240f).toLong()).coerceIn(340L, 580L)
    }

    @VisibleForTesting
    fun resetForTesting(markCompleted: Boolean = false) {
        initialSplashCompleted.set(markCompleted)
        val next = CompletableDeferred<Unit>()
        if (markCompleted) {
            next.complete(Unit)
        }
        initialRevealDeferred = next
    }
}
