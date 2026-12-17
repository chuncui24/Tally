package com.example.budgetapp.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import com.Badnng.moe.npu.NpuAccelerator
import com.Badnng.moe.npu.NpuDeviceQuery
import com.Badnng.moe.npu.NpuSupport
import com.example.budgetapp.BuildConfig
import com.paddle.ocr.AccelBackend
import com.paddle.ocr.EngineConfig
import com.paddle.ocr.PaddleOCR
import com.paddle.ocr.PaddleOCRConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 布卡记账的离线文字识别引擎。
 *
 * 核心为 PaddleOCR PP-OCRv6 Tiny；在骁龙 8 系平台且用户开启 NPU 加速并已准备 QNN 运行时时，
 * 检测模型运行在 Hexagon HTP 上，其余情况自动回落 CPU。模型在进程内复用，避免每张截图重复冷启动。
 */
object PaddleOcrEngine {
    private const val TAG = "PaddleOcrEngine"
    private const val DET_MODEL = "models/ppocrv6_tiny/det/inference.onnx"
    private const val REC_MODEL = "models/ppocrv6_tiny/rec/inference.onnx"
    private const val REC_CONFIG = "models/ppocrv6_tiny/rec/inference.yml"

    private val mutex = Mutex()
    private var ocr: PaddleOCR? = null
    private var failedPermanently = false

    /** 最近一次实际生效的后端说明，诊断 / 页面上可用来确认不是“假 NPU”。 */
    @Volatile
    var lastBackendNote: String = ""
        private set

    @Volatile
    var lastActiveBackend: AccelBackend = AccelBackend.CPU
        private set

    suspend fun recognizeText(context: Context, bitmap: Bitmap): String? = mutex.withLock {
        if (failedPermanently) return@withLock null
        if (!BuildConfig.HAS_QNN_RUNTIME || Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") {
            failedPermanently = true
            return@withLock null
        }
        val engine = ensureEngine(context.applicationContext) ?: return@withLock null
        return@withLock try {
            val run = engine.recognize(bitmap)
            lastActiveBackend = engine.activeBackend
            run.results
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
                .takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            Log.w(TAG, "PaddleOCR 识别失败，将回退系统离线 OCR", t)
            null
        }
    }

    private suspend fun ensureEngine(context: Context): PaddleOCR? {
        ocr?.let { return it }
        val npuEnabled = NpuAccelerator.isEnabled(context)
        var npuActive = false
        if (npuEnabled) {
            val deviceInfo = NpuDeviceQuery.query()
            val arch = NpuSupport.resolveHtpArch(deviceInfo)
            if (arch != null) {
                NpuSupport.ensureAdspLibraryPath(context, arch)
                npuActive = NpuAccelerator.tryInitNpu(context, arch)
            }
        }
        val backend = if (npuActive) AccelBackend.NPU else AccelBackend.CPU
        return try {
            val created = PaddleOCR.create(
                context,
                PaddleOCRConfig(
                    detLimitSideLen = 64,
                    detLimitType = "min",
                    detMaxSideLimit = 2560,
                    detThresh = 0.2f,
                    detBoxThresh = 0.4f,
                    detUnclipRatio = 1.4f,
                    detMaxCandidates = 3000,
                    detUseDilation = false,
                ),
                EngineConfig(
                    numThreads = 4,
                    accel = backend,
                ),
                DET_MODEL,
                REC_MODEL,
                REC_CONFIG,
            )
            ocr = created
            lastActiveBackend = created.activeBackend
            lastBackendNote = when (created.activeBackend) {
                AccelBackend.NPU -> "骁龙 NPU（Hexagon HTP）"
                AccelBackend.NNAPI -> "NNAPI"
                else -> "CPU"
            }
            Log.i(TAG, "PaddleOCR 就绪，实际后端=$lastBackendNote")
            created
        } catch (t: Throwable) {
            // x86 模拟器或不含 arm64 运行时的设备：保留 ML Kit 作为可靠兜底。
            Log.w(TAG, "PaddleOCR 初始化失败，使用系统离线 OCR 兜底: ${t.message}")
            failedPermanently = true
            null
        }
    }
}
