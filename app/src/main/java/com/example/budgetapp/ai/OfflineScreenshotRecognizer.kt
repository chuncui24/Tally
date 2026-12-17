package com.example.budgetapp.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.budgetapp.util.CategoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * 离线截图识别统一入口：
 * 1. arm64 设备优先使用 PaddleOCR（开启骁龙 NPU 且资源就绪时由 HTP 加速）；
 * 2. 其它 ABI / 模型不可用时回退到系统自带 ML Kit 中文 OCR；
 * 3. 最后交给 [LocalReceiptParser] 在本地组装账单草稿，全程不发起网络请求。
 */
object OfflineScreenshotRecognizer {
    private const val TAG = "OfflineScreenshot"

    class Outcome {
        @JvmField var rawText: String = ""
        @JvmField var engineLabel: String = "本地离线识别"
        @JvmField var drafts: MutableList<TransactionDraft> = mutableListOf()
        @JvmField var error: String? = null
        @JvmField var elapsedMs: Long = 0L
    }

    @JvmStatic
    fun recognizeBlocking(context: Context, bitmap: Bitmap): Outcome {
        val started = System.currentTimeMillis()
        val outcome = Outcome()
        try {
            val appContext = context.applicationContext
            ensureFallbackCategories(appContext)

            val text = runBlocking(Dispatchers.IO) {
                val paddleText = runCatching { PaddleOcrEngine.recognizeText(appContext, bitmap) }
                    .onFailure { Log.w(TAG, "PaddleOCR failed", it) }
                    .getOrNull()
                if (!paddleText.isNullOrBlank()) {
                    outcome.engineLabel = if (PaddleOcrEngine.lastActiveBackend == com.paddle.ocr.AccelBackend.NPU) {
                        "PaddleOCR · 骁龙 NPU"
                    } else {
                        "PaddleOCR · CPU 离线"
                    }
                    return@runBlocking paddleText
                }
                val legacy = ScreenshotOcrHelper().extract(appContext, bitmap)
                outcome.engineLabel = "ML Kit · 离线"
                legacy.rawText
            }
            outcome.rawText = text.trim()
            if (com.example.budgetapp.BuildConfig.DEBUG) {
                Log.d(TAG, "OCR[${outcome.engineLabel}]: " + outcome.rawText.replace('\n', '|'))
            }
            if (outcome.rawText.isBlank()) {
                outcome.error = "未能从截图中提取到文字，请换一张更清晰的账单截图重试。"
                return outcome
            }
            val drafts = LocalReceiptParser.parse(appContext, outcome.rawText)
            outcome.drafts = drafts.toMutableList()
            if (drafts.isEmpty()) {
                outcome.error = "已提取文字，但未找到可靠的金额，请确认截图包含支付金额或实付金额。"
            }
            return outcome
        } catch (t: Throwable) {
            Log.e(TAG, "Offline screenshot recognition failed", t)
            outcome.error = "离线识别失败：${t.message ?: t.javaClass.simpleName}"
            return outcome
        } finally {
            outcome.elapsedMs = System.currentTimeMillis() - started
        }
    }

    private fun ensureFallbackCategories(context: Context) {
        try {
            val expense = ArrayList(CategoryManager.getExpenseCategories(context))
            if ("其他" !in expense) {
                expense.add("其他")
                CategoryManager.saveExpenseCategories(context, expense)
            }
            val income = ArrayList(CategoryManager.getIncomeCategories(context))
            if ("其他收入" !in income) {
                income.add("其他收入")
                CategoryManager.saveIncomeCategories(context, income)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to add offline fallback categories", t)
        }
    }
}
