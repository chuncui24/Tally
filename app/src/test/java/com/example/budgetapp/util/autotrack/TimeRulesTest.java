package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 时间解析单元测试。
 *
 * <p>正则出处见 {@link TimeRules} 各常量注释（附件1 R10/R14/R15）。</p>
 */
public class TimeRulesTest {

    private static Calendar cal(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c;
    }

    @Test
    public void parseTime_cnDateTimeWithSeconds() {
        // 出处：附件1 R15，Lyh/c <clinit> 中文年月日+时分秒
        long t = TimeRules.parseTime("支付时间 2024年12月08日 21:04:33");
        assertTrue(t > 0);
        Calendar c = cal(t);
        assertEquals(2024, c.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, c.get(Calendar.MONTH));
        assertEquals(8, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(21, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(4, c.get(Calendar.MINUTE));
        assertEquals(33, c.get(Calendar.SECOND));
    }

    @Test
    public void parseTime_cnDateTimeWithDianAndFen() {
        // 出处：附件1 R10，vh/n「日 21点04分」
        long t = TimeRules.parseTime("2024年12月08日 21点04分");
        assertTrue(t > 0);
        assertEquals(21, cal(t).get(Calendar.HOUR_OF_DAY));
        assertEquals(4, cal(t).get(Calendar.MINUTE));
    }

    @Test
    public void parseTime_numericDateWithDash() {
        // 出处：附件1 R10/R15，yyyy-MM-dd HH:mm:ss
        long t = TimeRules.parseTime("2024-12-08 21:04:33");
        assertTrue(t > 0);
        Calendar c = cal(t);
        assertEquals(2024, c.get(Calendar.YEAR));
        assertEquals(21, c.get(Calendar.HOUR_OF_DAY));
    }

    @Test
    public void parseTime_numericDateWithDot() {
        // 出处：附件1 R10，vh/n 支持 . 分隔
        long t = TimeRules.parseTime("2024.12.08 21:04");
        assertTrue(t > 0);
        assertEquals(2024, cal(t).get(Calendar.YEAR));
    }

    @Test
    public void parseTime_monthDayUsesCurrentYear() {
        // 出处：附件1 R10，无年份时按当前年补齐
        long t = TimeRules.parseTime("12-08 21:04");
        assertTrue(t > 0);
        assertEquals(Calendar.getInstance().get(Calendar.YEAR), cal(t).get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, cal(t).get(Calendar.MONTH));
    }

    @Test
    public void parseTime_invalidReturnsMinusOne() {
        assertEquals(-1L, TimeRules.parseTime(""));
        assertEquals(-1L, TimeRules.parseTime(null));
        assertEquals(-1L, TimeRules.parseTime("没有时间"));
        // 非法月份
        assertEquals(-1L, TimeRules.parseTime("2024年13月40日 25:00:00"));
    }

    @Test
    public void hasTime_works() {
        assertTrue(TimeRules.hasTime("2024-12-08 21:04"));
        assertFalse(TimeRules.hasTime("纯文字无时间"));
    }
}
