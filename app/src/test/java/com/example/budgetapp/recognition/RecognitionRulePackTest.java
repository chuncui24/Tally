package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Set;

public class RecognitionRulePackTest {
    @Test public void defaultTriggersCoverNewlyAddedCompetitorPackages() {
        Set<String> packages = RecognitionRulePack.getSupportedDefaultPackages();
        assertTrue(packages.contains(RecognitionRulePack.PKG_TAOBAO));
        assertTrue(packages.contains(RecognitionRulePack.PKG_DIGITAL_RMB));
        assertTrue(packages.contains(RecognitionRulePack.PKG_ELEME));
        assertTrue(packages.contains(RecognitionRulePack.PKG_MEITUAN_WAIMAI));
        for (String pkg : packages) {
            assertFalse(pkg, RecognitionRulePack.getDefaultTriggers(pkg, 0).isEmpty());
            assertFalse(pkg, RecognitionRulePack.getDefaultTriggers(pkg, 1).isEmpty());
        }
    }

    @Test public void triggersUseStrongPaymentOutcomePhrasesOnly() {
        Set<String> wechatExpense = RecognitionRulePack.getDefaultTriggers(RecognitionRulePack.PKG_WECHAT, 0);
        assertTrue(wechatExpense.contains("支付成功"));
        assertTrue(wechatExpense.contains("付款成功"));
        // 确认页按钮/表单标签不是支付完成事实，不能作为默认自动入账触发词。
        assertFalse(wechatExpense.contains("付款方式"));
        assertFalse(wechatExpense.contains("支付方式"));
        assertFalse(wechatExpense.contains("确认付款"));
        Set<String> wechatIncome = RecognitionRulePack.getDefaultTriggers(RecognitionRulePack.PKG_WECHAT, 1);
        assertTrue(wechatIncome.contains("转账-来自"));
        assertTrue(wechatIncome.contains("经营收款-来自"));
        assertTrue(wechatIncome.contains("二维码收款-"));
        assertTrue(wechatIncome.contains("已存入零钱"));
    }

    @Test public void unknownPackageOrTypeIsFailClosed() {
        assertTrue(RecognitionRulePack.getDefaultTriggers("com.example.unknown", 0).isEmpty());
        assertTrue(RecognitionRulePack.getDefaultTriggers(RecognitionRulePack.PKG_WECHAT, 99).isEmpty());
        assertTrue(RecognitionRulePack.getDefaultTriggers(null, 0).isEmpty());
    }

    @Test public void filtersObservedQianjiOcrButtonAndPromotionLines() {
        assertTrue(RecognitionRulePack.getOcrNoiseLineCount() > 100);
        assertTrue(RecognitionRulePack.isOcrUiNoise("账单详情"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("  分享。 "));
        assertTrue(RecognitionRulePack.isOcrUiNoise("立即领取 50 积分"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("券后¥9.90"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("直降￥5"));
        assertTrue(RecognitionRulePack.isPromotionalLine("限时领100京豆"));
    }

    @Test public void noiseFilterDoesNotDeleteLegitimateMerchantSubstrings() {
        assertFalse(RecognitionRulePack.isOcrUiNoise("会员商店"));
        assertFalse(RecognitionRulePack.isOcrUiNoise("瑞幸咖啡"));
        assertFalse(RecognitionRulePack.isOcrUiNoise("详情科技有限公司"));
        assertFalse(RecognitionRulePack.isOcrUiNoise("好运来超市"));
        assertFalse(RecognitionRulePack.isOcrUiNoise("牛肉面馆"));
    }

    @Test public void canonicalizesBankAbbreviationsAndFullNames() {
        assertEquals("招商银行", RecognitionRulePack.canonicalizeBankText("招行"));
        assertEquals("招商银行储蓄卡(0426)", RecognitionRulePack.canonicalizeBankText("招行储蓄卡(0426)"));
        assertEquals("招商银行储蓄卡(0426)", RecognitionRulePack.canonicalizeBankText("招商银行储蓄卡(0426)"));
        assertEquals("中国农业银行", RecognitionRulePack.canonicalizeBankText("中国农业银行"));
        assertEquals("中国农业银行", RecognitionRulePack.canonicalizeBankText("农业银行"));
        assertEquals("中国农业银行", RecognitionRulePack.canonicalizeBankText("农行"));
        assertEquals("中国农业银行信用卡", RecognitionRulePack.canonicalizeBankText("农行信用卡"));
        assertEquals("中国银行", RecognitionRulePack.canonicalizeBankText("中行"));
        assertEquals("中国邮政储蓄银行储蓄卡", RecognitionRulePack.canonicalizeBankText("邮储银行储蓄卡"));
        assertEquals("中国邮政储蓄银行储蓄卡", RecognitionRulePack.canonicalizeBankText("邮政储蓄银行储蓄卡"));
        assertEquals("平安银行信用卡", RecognitionRulePack.canonicalizeBankText("平安信用卡"));
        assertEquals("平安银行", RecognitionRulePack.canonicalizeBankText("平安"));
    }

    @Test public void leavesNonBankMerchantNamesUntouched() {
        assertEquals("平安保险", RecognitionRulePack.canonicalizeBankText("平安保险"));
        assertEquals("兴业证券App", RecognitionRulePack.canonicalizeBankText("兴业证券App"));
        assertEquals("微信零钱", RecognitionRulePack.canonicalizeBankText("微信零钱"));
        assertEquals("农行旁边的早餐店", RecognitionRulePack.canonicalizeBankText("农行旁边的早餐店"));
    }

    @Test public void aliasTableIsStableAndNonTrivial() {
        assertTrue(RecognitionRulePack.getBankAliasSnapshot().size() >= 35);
        assertEquals("中国工商银行", RecognitionRulePack.getBankAliasSnapshot().get("工行"));
    }

    @Test public void newWechatBillManagementUiLinesAreNoise() {
        assertTrue(RecognitionRulePack.isOcrUiNoise("计入收支"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("不计入收支"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("我的消费图鉴"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("使用记账本，查看自定义分类、标签统计"));
        assertTrue(RecognitionRulePack.isOcrUiNoise("标签 请选择"));
    }

    @Test public void categorySignalTextKeepsSubjectAndDropsPaymentMethodRedPacket() {
        String raw = "交易成功\n+0.01\n付款方式 红包\n商品说明 体验金奖励发放\n"
                + "账单分类 投资理财\n标签 请选择\n计入收支\n使用记账本，查看自定义分类、标签统计\n优惠 ¥8.00";
        String signal = RecognitionRulePack.buildCategorySignalText(raw);
        assertTrue(signal.contains("体验金奖励发放"));
        assertTrue(signal.contains("交易成功"));
        assertFalse("付款方式行必须剔除，红包是支付渠道不是消费分类", signal.contains("付款方式"));
        assertFalse(signal.contains("计入收支"));
        assertFalse(signal.contains("标签"));
        assertFalse(signal.contains("优惠"));
        assertFalse(signal.contains("账单分类"));
    }
}
