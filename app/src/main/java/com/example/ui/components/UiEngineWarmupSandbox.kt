package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import com.example.data.local.entity.SettingsEntity

/**
 * Lightweight 2-VSYNC startup settlement bridge ensuring the root composition and first
 * raster frame commit cleanly before the splash exit starts, without wasting CPU/GPU/RAM
 * on throwaway trees or flashing unreadable frame-by-frame status strings.
 */
@Composable
fun UiEngineWarmupSandbox(
    @Suppress("UNUSED_PARAMETER") settings: SettingsEntity,
    onProgressUpdate: (Float, String) -> Unit = { _, _ -> },
    onWarmupComplete: () -> Unit
) {
    val latestOnProgress by rememberUpdatedState(onProgressUpdate)
    val latestOnComplete by rememberUpdatedState(onWarmupComplete)

    LaunchedEffect(Unit) {
        withFrameNanos { }
        latestOnProgress(0.55f, "")
        withFrameNanos { }
        latestOnProgress(0.92f, "")
        latestOnComplete()
    }
}
