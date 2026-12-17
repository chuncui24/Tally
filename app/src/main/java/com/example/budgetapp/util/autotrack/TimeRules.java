package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 时间识别规则。
 *
 * <p>正则逐字抄录自反编译报告中标「已确认」的原文。出处见各常量注释。</p>
 *
 * <p>除固定模式外，还支持加载附件4 {@code assets/TimeExp.m} 中的全量中文时间正则
 * （7327 字符，原为 Java 序列化的 {@code java.util.regex.Pattern}，
 * 已提取为纯正则文本放入 {@code assets/time_exp_pattern.txt}）。</p>
 */
public final class TimeRules {

    private static final String TAG = "TimeRules";

    /** TimeExp 全量正则的资源路径。出处：附件4 base4_report.md B4-0d。 */
    private static final String ASSET_TIME_EXP = "time_exp_pattern.txt";

    /** 已加载的 TimeExp 全量正则，null 表示未加载或加载失败。 */
    private static volatile Pattern timeExpPattern = null;
    /** 是否已尝试加载，避免重复 IO。 */
    private static volatile boolean timeExpLoadAttempted = false;

    /** 年月日 + 时分（可带秒），中文冒号/点/分。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2})[:点點](\\d{2})(?:[:分](\\d{2}))?");

    /** 年月日 + 时分秒，中文冒号。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME_SEC = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2}):(\\d{2}):(\\d{2})");

    /** 年月日 + 时分。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME_MIN = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2}):(\\d{2})");

    /** 仅年月日。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE = Pattern.compile("(\\d{4})年(\\d{1,2})月(\\d{1,2})日");

    /**
     * 月日（无年份），年份按当前年补齐。
     * 出处：附件4 TimeExp 正则 {@code (\d+)月(\d+)日}，见 assets/time_exp_pattern.txt。
     */
    public static final Pattern CN_MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})日?");

    /** 月日 + 时分（无年份）。出处：附件4 TimeExp 与银行短信常见格式。 */
    public static final Pattern CN_MONTH_DAY_TIME = Pattern.compile(
            "(\\d{1,2})月(\\d{1,2})日?\\s*(\\d{1,2})[:：点](\\d{2})");

    /** 数字日期 + 时分秒。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_SEC = Pattern.compile(
            "(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})\\s*(\\d{1,2}):(\\d{2}):(\\d{2})");

    /** 数字日期 + 时分。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_MIN = Pattern.compile(
            "(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})");

    /** 数字日期（支持 . 分隔）+ 时分秒。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_DOT = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    /** 月日 + 时分（无年份）。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern MONTH_DAY_TIME = Pattern.compile(
            "(\\d{1,2})[-/.](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    /** 标准 ISO 时间行。出处：附件1 R15，{@code r3/a} {@code <clinit>}。 */
    public static final Pattern ISO_DATE_TIME = Pattern.compile(
            "^(\\d{4})-(\\d{2})-(\\d{2})\\s(\\d{2}):(\\d{2}):(\\d{2})$");

    /** 标签 + 时间。出处：附件1 R14，{@code zh/n} {@code <clinit>}。 */
    public static final Pattern LABEL_TIME = Pattern.compile(
            "(?:订单时间|交易时间)[:：]?((?:\\d{4}[年\\-/]\\d{1,2}[月\\-/]\\d{1,2}日?)?\\d{1,2}:\\d{2}(?::\\d{2})?)");

    /** 时间行尾（如「· 12:30」）。出处：附件1 R15，{@code vh/p} {@code <clinit>}。 */
    public static final Pattern TAIL_TIME = Pattern.compile("·\\s*\\d{1,2}:\\d{2}$");

    /** 日期+时间（OCR 清洗用）。出处：附件4 base4_report.md B4-W7，{@code auto/ocr/l}。 */
    public static final Pattern OCR_DATE_TIME = Pattern.compile(
            "(\\d{4}年\\d{1,2}月\\d{1,2}日)\\s*(\\d{1,2}:\\d{2})");

    private TimeRules() {
    }

    /**
     * 加载 TimeExp 全量中文时间正则（附件4 {@code assets/TimeExp.m}）。
     *
     * <p>原文件是 gzip 压缩的 Java 序列化 {@code java.util.regex.Pattern}，
     * 无法在运行时直接反序列化（依赖 APK 内的类结构），
     * 因此已用脚本把正则原文提取为 {@code assets/time_exp_pattern.txt}，此处直接读取并编译。</p>
     *
     * <p>加载失败不抛出异常，仅记录日志并让 {@link #parseTime} 回退到内置常用模式。</p>
     *
     * @param ctx 上下文，可为 null（为 null 时直接跳过）
     * @return 是否成功加载
     */
    public static boolean ensureTimeExpLoaded(Context ctx) {
        if (timeExpLoadAttempted) return timeExpPattern != null;
        if (ctx == null) return false;
        synchronized (TimeRules.class) {
            if (timeExpLoadAttempted) return timeExpPattern != null;
            timeExpLoadAttempted = true;
            try (InputStream is = ctx.getAssets().open(ASSET_TIME_EXP);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                String regex = sb.toString().trim();
                if (!regex.isEmpty()) {
                    timeExpPattern = Pattern.compile(regex);
                    Log.d(TAG, "TimeExp 全量正则已加载，长度 " + regex.length());
                }
            } catch (Exception e) {
                Log.w(TAG, "TimeExp 全量正则加载失败，回退到内置常用模式", e);
            }
            return timeExpPattern != null;
        }
    }

    /**
     * 判断文本中是否含 TimeExp 可识别的时间表达。
     *
     * <p>用于「时间兜底」：当固定格式正则都匹配不到时，
     * 用 TimeExp 判断该文本是否描述了时间（如「前天晚上」「三个小时前」）。</p>
     *
     * @return 命中的时间片段，未命中或未加载返回空串
     */
    public static String findTimeExpMatch(String text) {
        Pattern p = timeExpPattern;
        if (p == null || text == null || text.isEmpty()) return "";
        try {
            Matcher m = p.matcher(text);
            if (m.find()) {
                String g = m.group();
                return g != null ? g : "";
            }
        } catch (Exception e) {
            Log.w(TAG, "TimeExp 匹配异常", e);
        }
        return "";
    }

    /**
     * 从文本中解析时间戳（毫秒）。按优先级依次尝试各模式，均失败返回 -1。
     *
     * <p>年份缺失时按当前年份补齐；月/日非法时返回 -1。</p>
     */
    public static long parseTime(String text) {
        if (text == null || text.isEmpty()) return -1L;

        Matcher m = CN_DATE_TIME_SEC.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6));
        }
        m = CN_DATE_TIME.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6));
        }
        m = NUM_DATE_TIME_SEC.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6));
        }
        m = NUM_DATE_TIME_DOT.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5),
                    m.groupCount() >= 6 ? m.group(6) : null);
        }
        m = NUM_DATE_TIME_MIN.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), null);
        }
        m = CN_DATE_TIME_MIN.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), null);
        }
        m = MONTH_DAY_TIME.matcher(text);
        if (m.find()) {
            int year = Calendar.getInstance().get(Calendar.YEAR);
            return build(String.valueOf(year), m.group(1), m.group(2), m.group(3), m.group(4),
                    m.groupCount() >= 5 ? m.group(5) : null);
        }
        // 中文「M月D日 HH:mm」/「M月D日」（无年份）
        m = CN_MONTH_DAY_TIME.matcher(text);
        if (m.find()) {
            int year = Calendar.getInstance().get(Calendar.YEAR);
            return build(String.valueOf(year), m.group(1), m.group(2), m.group(3), m.group(4), null);
        }
        m = CN_DATE.matcher(text);
        if (m.find()) {
            return build(m.group(1), m.group(2), m.group(3), "0", "0", null);
        }
        m = CN_MONTH_DAY.matcher(text);
        if (m.find()) {
            int year = Calendar.getInstance().get(Calendar.YEAR);
            return build(String.valueOf(year), m.group(1), m.group(2), "0", "0", null);
        }
        return -1L;
    }

    private static long build(String y, String mo, String d, String h, String mi, String s) {
        try {
            int year = Integer.parseInt(y);
            int month = Integer.parseInt(mo);
            int day = Integer.parseInt(d);
            int hour = Integer.parseInt(h);
            int minute = Integer.parseInt(mi);
            int second = s != null ? Integer.parseInt(s) : 0;
            if (month < 1 || month > 12 || day < 1 || day > 31) return -1L;
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59 || second < 0 || second > 59) {
                return -1L;
            }
            Calendar c = Calendar.getInstance();
            c.set(year, month - 1, day, hour, minute, second);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /**
     * 判断文本中是否含可识别时间。
     */
    public static boolean hasTime(String text) {
        return parseTime(text) > 0;
    }
}
