package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * 截屏 OCR 兜底通道接入点。
 *
 * <p>设计依据：</p>
 * <ul>
 *   <li>附件4 base4_report.md R3.1 / 第三节 3.6：微信页无节点文本时走截图 OCR，
 *       经行清洗后复用同一套字段解析规则。</li>
 *   <li>附件3 base3_report.md R1–R5：全屏 MediaProjection 截屏 + OCR/AI，
 *       去抖 500ms，结果按表格列解析。</li>
 * </ul>
 *
 * <p><b>本类只提供接入点与流程编排，不包含 OCR 引擎实现</b>。
 * 原因是报告中标注为「存疑/未获取」的内容不自行编造：</p>
 * <ul>
 *   <li>附件4 的 OCR 置信度阈值、按字号取主金额的阈值数值未知
 *       （{@code auto/ocr/l.p(List,F,List)} 以 float 参数传入，未见常量）；
 *       验证办法：运行时查看 {@code ocr#} 日志或反编译 {@code ocr/l}。</li>
 *   <li>附件3 的 OCR 疑似走云端（{@code Las.l}），提示词模板在服务器下发的 JSON 中，
 *       未在 APK 内获取；验证办法：抓 {@code Las.l} 网络请求或检查 {@code lf1} 配置来源。</li>
 * </ul>
 *
 * <p>项目已依赖 {@code com.google.mlkit:text-recognition-chinese}，
 * 若需落地，应在此处接入 MLKit 文本识别，并按下述 TODO 补齐阈值。</p>
 */
public final class ScreenOcrFallback {

    private static final String TAG = "ScreenOcrFallback";

    /**
     * OCR 触发前的文本量阈值（字符数）。
     *
     * <p>TODO(待验证)：附件1 提到「无障碍文本不足」时切 OCR，但未给出具体字符数阈值
     * （见 base1_report.md 第四节「OCR 触发阈值」）。
     * 当前值仅为占位，需按报告给出的验证办法确认：
     * 反编译 {@code pipeline/PaddleOcrNative} 与 {@code entry/OcrScanTileService} 的阈值常量。</p>
     */
    public static final int OCR_TRIGGER_MIN_TEXT_LENGTH = 0; // TODO: 待确认，勿直接依赖

    /** 截屏去抖间隔。出处：附件3 base3_report.md 1.3「postDelayed(500ms) 做去抖」。 */
    public static final long SCREENSHOT_DEBOUNCE_MS = 500L;

    private ScreenOcrFallback() {
    }

    /**
     * 判断当前页面是否需要走 OCR 兜底。
     *
     * @param nodeText 已采集到的无障碍节点文本
     * @return true 表示节点文本不足，建议走 OCR
     */
    public static boolean needsFallback(String nodeText) {
        if (nodeText == null) return true;
        int len = nodeText.trim().length();
        // TODO(待验证)：阈值 0 为占位，实际值见 OCR_TRIGGER_MIN_TEXT_LENGTH 注释。
        return len <= OCR_TRIGGER_MIN_TEXT_LENGTH;
    }

    /**
     * OCR 结果行 → 账单解析。
     *
     * <p>流程（依据附件4 R3.1）：原始 OCR 行 → {@link OcrLineCleaner#cleanLine} 清洗
     * → 拼接为文本 → 复用 {@link ParsedBill.Parser} 解析。</p>
     *
     * @param channel 已路由的渠道规则，可为 null
     * @param rawLines OCR 原始文本行
     */
    public static ParsedBill parseOcrLines(ChannelRule channel, List<String> rawLines) {
        if (rawLines == null || rawLines.isEmpty()) {
            return new ParsedBill();
        }
        StringBuilder sb = new StringBuilder();
        for (String line : rawLines) {
            String cleaned = OcrLineCleaner.cleanLine(line);
            if (cleaned.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(cleaned);
        }
        return ParsedBill.Parser.parse(channel, sb.toString());
    }

    /**
     * 截屏 OCR 兜底的统一入口。
     *
     * <p>TODO(待实现)：接入实际 OCR 引擎。当前仅记录日志并返回 null，
     * 表示「本通道未启用」，调用方应继续走原有逻辑。</p>
     *
     * <p>接入建议（不改变既有功能）：</p>
     * <ol>
     *   <li>在 {@code SelectToSpeakService} 中判断 {@link #needsFallback(String)}；</li>
     *   <li>Android 11+ 用 {@code AccessibilityService#takeScreenshot} 取图；</li>
     *   <li>用 MLKit {@code TextRecognition.getClient(ChineseTextRecognizerOptions)} 识别；</li>
     *   <li>把识别行交给 {@link #parseOcrLines(ChannelRule, List)}；</li>
     *   <li>解析结果走 {@code DecisionEngine} 与既有 {@code saveToDatabase}。</li>
     * </ol>
     */
    public static ParsedBill tryOcrFallback(Context ctx, AccessibilityNodeInfo root,
                                            ChannelRule channel) {
        // TODO(待实现)：接入 MLKit 中文文本识别。
        // 报告未给出可抄录的阈值与提示词模板，故此处不编造实现。
        Log.d(TAG, "OCR 兜底通道未启用（阈值与提示词模板待验证，见类注释）");
        return null;
    }
}
