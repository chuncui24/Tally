package com.example.budgetapp.miuix

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1

object MiuixImageViewerEntry {
    @JvmStatic
    fun attach(
        activity: AppCompatActivity,
        bitmap: Bitmap?,
        imageUri: String?,
        onClose: Runnable
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BudgetMiuixTheme {
                    MiuixImageViewerScreen(
                        initialBitmap = bitmap,
                        imageUri = imageUri,
                        onClose = { onClose.run() }
                    )
                }
            }
        }
        activity.setContentView(composeView)
    }
}

@Composable
private fun MiuixImageViewerScreen(
    initialBitmap: Bitmap?,
    imageUri: String?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var loadedBitmap by remember(initialBitmap, imageUri) { mutableStateOf(initialBitmap) }
    var loadError by remember(initialBitmap, imageUri) { mutableStateOf(false) }

    LaunchedEffect(initialBitmap, imageUri) {
        if (initialBitmap == null && !imageUri.isNullOrBlank()) {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(imageUri)
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null && (raw.width > 2048 || raw.height > 2048)) {
                            val ratio = minOf(2048f / raw.width, 2048f / raw.height)
                            Bitmap.createScaledBitmap(
                                raw,
                                (raw.width * ratio).toInt().coerceAtLeast(1),
                                (raw.height * ratio).toInt().coerceAtLeast(1),
                                true
                            )
                        } else {
                            raw
                        }
                    }
                }.getOrNull()
            }
            if (decoded != null) {
                loadedBitmap = decoded
            } else {
                loadError = true
            }
        } else if (initialBitmap == null) {
            loadError = true
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                    onTap = {
                        if (scale <= 1.05f) {
                            onClose()
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    offset = if (nextScale > 1.02f) offset + pan else Offset.Zero
                }
            }
    ) {
        val bmp = loadedBitmap
        when {
            bmp != null -> {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "查看大图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
            loadError -> {
                Text(
                    text = "无法加载图片",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        MiuixTopBarCircleButton(
            symbol = MiuixIcons.Symbol.Close1,
            contentDescription = "关闭",
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
        )
    }
}
