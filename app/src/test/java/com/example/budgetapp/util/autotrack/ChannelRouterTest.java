package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 路由与解析管道单元测试（不依赖 Android Context）。
 *
 * <p>渠道规则出处见 {@link ChannelRegistry} 各注册方法的注释
 * （附件1 R7 包名表、附件4 R2–R15 各 action 类门控）。</p>
 */
public class ChannelRouterTest {

    // ==================== 包名路由 ====================

    @Test
    public void route_wechat() {
        ChannelRule r = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(r);
        assertEquals("wechat", r.id);
        assertEquals("微信", r.displayName);
    }

    @Test
    public void route_alipay() {
        ChannelRule r = ChannelRouter.route("com.eg.android.AlipayGphone", null);
        assertNotNull(r);
        assertEquals("alipay", r.id);
    }

    @Test
    public void route_unionpay() {
        ChannelRule r = ChannelRouter.route("com.unionpay", null);
        assertNotNull(r);
        assertEquals("unionpay", r.id);
    }

    @Test
    public void route_returnsNullForUnsupportedPackage() {
        assertNull(ChannelRouter.route("com.example.unknown", null));
        assertNull(ChannelRouter.route(null, null));
        assertFalse(ChannelRouter.isSupported("com.example.unknown"));
    }

    // ==================== 同包名多候选：按 Activity 择一 ====================

    @Test
    public void route_jdMallByActivityGate() {
        // 京东商城与京东金融同属 com.jd 前缀，靠 Activity 门控区分
        // 门控原串出处：附件4 R5（action/w 京东商城、action/i 京东金融）
        ChannelRule mall = ChannelRouter.route("com.jingdong.app.mall",
                "com.jd.lib.cashier.complete.view.CashierCompleteActivity");
        assertNotNull(mall);
        assertEquals("jd_mall", mall.id);

        ChannelRule finance = ChannelRouter.route("com.jd.jrapp",
                "com.jd.jrapp.bm.mainbox.main.MainActivity");
        assertNotNull(finance);
        assertEquals("jd_finance", finance.id);
    }

    @Test
    public void route_multipleCandidatesFallBackToFirst() {
        // 同一包名注册多个渠道且 Activity 不匹配时，退化为第一个候选
        ChannelRule r = ChannelRouter.route("com.jingdong.app.mall",
                "com.example.UnknownActivity");
        assertNotNull(r);
        assertEquals("jd_mall", r.id);
    }

    // ==================== 前缀匹配 ====================

    @Test
    public void route_prefixMatchForMultiPackageChannel() {
        // com.kuaishou.* 与 me.ele.* 属多包名渠道，靠前缀匹配
        assertNotNull(ChannelRouter.route("com.kuaishou.merchant.pagedy.page", null));
        assertNotNull(ChannelRouter.route("me.ele.newbooking.checkout", null));
        assertNotNull(ChannelRouter.route("com.ccb.longjiLife", null));
    }

    // ==================== 状态词匹配（equals/contains 双模式，附件4 B4-0b） ====================

    @Test
    public void channelRule_incomeStateDetected() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue("「你已收款」应判为收入", wechat.isIncomeState("你已收款，资金已存入零钱"));
        assertTrue("「已存入零钱」应判为收入", wechat.isIncomeState("已存入零钱"));
        assertFalse("「支付成功」不应判为收入", wechat.isIncomeState("支付成功"));
    }

    @Test
    public void channelRule_expenseStateDetected() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue(wechat.isExpenseState("当前状态\n支付成功"));
        assertTrue(wechat.isExpenseState("付款成功"));
        assertFalse(wechat.isExpenseState("你已收款"));
    }

    @Test
    public void channelRule_activityGateMatches() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        assertNotNull(wechat);
        assertTrue(wechat.matchesActivity("com.tencent.mm.ui.LauncherUI"));
        assertTrue(wechat.matchesActivity("com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI"));
        assertFalse(wechat.matchesActivity("com.example.OtherActivity"));
    }

    // ==================== 解析管道 ====================

    @Test
    public void parser_wechatIncomePage() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        String text = "微信支付\n你已收款\n￥66.00\n收款时间\n2024年12月08日 21:04:33\n"
                + "转账说明\nAA收款";
        ParsedBill bill = ParsedBill.Parser.parse(wechat, text);
        assertTrue("应解析成功", bill.isValid());
        assertEquals(66.00d, bill.amount, 0.001d);
        assertEquals("应判为收入", 1, bill.type);
        assertEquals("微信", bill.merchant);
        assertTrue("应解析出时间", bill.time > 0);
    }

    @Test
    public void parser_wechatExpensePage() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        String text = "微信支付\n当前状态\n支付成功\n￥-28.50\n付款方式\n零钱\n"
                + "商户全称\n益禾堂\n支付时间\n2024-12-08 21:04:33";
        ParsedBill bill = ParsedBill.Parser.parse(wechat, text);
        assertTrue(bill.isValid());
        assertEquals(28.50d, bill.amount, 0.001d);
        assertEquals("应判为支出", 0, bill.type);
    }

    @Test
    public void parser_returnsInvalidWhenNoAmount() {
        ChannelRule wechat = ChannelRouter.route("com.tencent.mm", null);
        ParsedBill bill = ParsedBill.Parser.parse(wechat, "聊天记录\n你好\n再见");
        assertFalse("无金额应判为无效", bill.isValid());
    }

    @Test
    public void parser_matchesEarliestStateWord() {
        // 状态词取文本中最先出现者（页面首屏状态通常在最上方）
        ChannelRule alipay = ChannelRouter.route("com.eg.android.AlipayGphone", null);
        String text = "收款成功\n￥100.00\n收款方\n张三";
        ParsedBill bill = ParsedBill.Parser.parse(alipay, text);
        assertEquals(1, bill.type);
        assertEquals("收款成功", bill.matchedState);
    }
}
