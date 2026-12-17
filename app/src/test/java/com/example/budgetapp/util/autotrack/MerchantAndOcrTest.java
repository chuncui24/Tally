package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 商户提取与 OCR 清洗单元测试。
 *
 * <p>正则出处：附件1 R3/R4/R5/R21（商户），附件4 R3.1（OCR 清洗）。</p>
 */
public class MerchantAndOcrTest {

    // ==================== 商户提取（附件1 R3/R4/R5） ====================

    @Test
    public void merchant_bankCardMatched() {
        // 出处：附件1 R3，Lyh/c.d 银行名正则
        String m = MerchantRules.extract("招商银行储蓄卡(1234) 消费 88.00元");
        assertTrue("应识别出银行名", m.contains("招商银行"));
    }

    @Test
    public void merchant_transferToMatched() {
        // 出处：附件1 R5，Lyh/c.e「转给 xxx」
        assertEquals("张三", MerchantRules.extract("转账成功\n转给 张三\n￥50.00"));
    }

    @Test
    public void merchant_genericMatched() {
        // 出处：附件1 R4，Lyh/c.c 中文开头 + 符号终止
        String m = MerchantRules.extract("付款给 益禾堂-￥28.50");
        assertFalse(m.isEmpty());
        assertTrue(m.contains("益禾堂"));
    }

    @Test
    public void merchant_emptyWhenNothingMatches() {
        assertEquals("", MerchantRules.extract(""));
        assertEquals("", MerchantRules.extract(null));
    }

    @Test
    public void merchant_cardTailExtracted() {
        // 出处：附件1 R21，zh/d 尾号正则
        assertEquals("1234", MerchantRules.extractCardTail("招商银行储蓄卡 尾号 1234"));
        assertEquals("6225", MerchantRules.extractCardTail("卡号：6225"));
    }

    // ==================== OCR 清洗（附件4 R3.1） ====================

    @Test
    public void ocr_stripsLeadingAndTrailingNoise() {
        // 行首噪声 ^[\s|｜丨·•<＜>＞《》〈〉‹›「」【】]+
        // 行尾噪声 [\s|｜丨·•>＞》〉›」】]+$
        assertEquals("支付成功", OcrLineCleaner.cleanLine("「·支付成功·」"));
        assertEquals("￥28.50", OcrLineCleaner.cleanLine("  ｜ ￥28.50 ＞"));
    }

    @Test
    public void ocr_normalizesDigitColonAndDot() {
        // 出处：附件4 R3.1 (?<=\d)[：:](?=\d) 与 (?<=\d)[．。](?=\d)
        assertEquals("21:04", OcrLineCleaner.cleanLine("21：04"));
        assertEquals("28.50", OcrLineCleaner.cleanLine("28。50"));
    }

    @Test
    public void ocr_fixesYenLookalikes() {
        // 出处：附件4 R3.1 ^[Y羊半丫*＊]$ 与 ^[Y羊半丫*＊](?=\s*-?\d)
        assertEquals("¥", OcrLineCleaner.cleanLine("Y"));
        assertEquals("¥28.50", OcrLineCleaner.cleanLine("Y28.50"));
        assertEquals("¥28.50", OcrLineCleaner.cleanLine("羊28.50"));
    }

    @Test
    public void ocr_pureAmountLineDetected() {
        // 出处：附件4 R3.1 ^(\d{1,3}(,\d{3})+|\d+)\.\d{2}$
        assertTrue(OcrLineCleaner.isPureAmountLine("28.50"));
        assertTrue(OcrLineCleaner.isPureAmountLine("1,234.00"));
        assertFalse(OcrLineCleaner.isPureAmountLine("¥28.50"));
        assertFalse(OcrLineCleaner.isPureAmountLine("支付成功"));
    }

    @Test
    public void ocr_cleanLinesBatch() {
        String[] out = OcrLineCleaner.cleanLines(new String[]{"「支付成功」", "Y28.50"});
        assertEquals(2, out.length);
        assertEquals("支付成功", out[0]);
        assertEquals("¥28.50", out[1]);
    }

    @Test
    public void ocr_emptyInputSafe() {
        assertEquals("", OcrLineCleaner.cleanLine(null));
        assertEquals("", OcrLineCleaner.cleanLine(""));
        assertEquals(0, OcrLineCleaner.cleanLines(null).length);
    }
}
