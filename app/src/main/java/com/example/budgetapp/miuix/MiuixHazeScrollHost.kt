package com.example.budgetapp.miuix

import android.content.Context
import android.os.Build
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/**
 * Hosts a legacy XML scroll container as a `miuix-blur` LayerBackdrop source and draws
 * a progressive vertical blur bar matching OS4 `GlassTopAppBar` (gracefully degrades on API < 33).
 */
class MiuixHazeScrollHost(
    context: Context,
    scrollView: View,
    bgColor: Int,
    isDark: Boolean,
    @Suppress("UNUSED_PARAMETER") customBg: Boolean,
    initialBarHeightPx: Int
) {
    val progress = mutableFloatStateOf(0f)
    val barHeightPx = mutableIntStateOf(initialBarHeightPx)

    val composeView: ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            val bg = Color(bgColor)
            val p = progress.floatValue.coerceIn(0f, 1f)
            val barDp = with(LocalDensity.current) { barHeightPx.intValue.toDp() }
            val backdrop = rememberLayerBackdrop(backgroundColor = bg)

            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                        .background(bg)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { scrollView }
                    )
                }

                if (p > 0.01f) {
                    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { RectangleShape },
                            effects = {
                                blur(25f * p, 25f * p)
                            }
                        )
                    } else {
                        Modifier.background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    bg.copy(alpha = 0.88f * p),
                                    bg.copy(alpha = 0f)
                                )
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barDp)
                            .align(Alignment.TopCenter)
                            .then(blurModifier)
                    )
                }
            }
        }
    }
}
