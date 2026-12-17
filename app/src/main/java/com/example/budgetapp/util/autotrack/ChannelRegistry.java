package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置渠道规则注册表。
 *
 * <p>所有包名、Activity 门控、状态词、字段标签均逐字抄录自四个 APK 的反编译报告，
 * 出处见每个渠道注释。规则以「已确认」项为准，不做推测性补充。</p>
 */
public final class ChannelRegistry {

    /** 包名常量，与 KeywordManager 中已有常量保持一致。 */
    public static final String PKG_WECHAT = "com.tencent.mm";
    public static final String PKG_ALIPAY = "com.eg.android.AlipayGphone";
    public static final String PKG_UNIONPAY = "com.unionpay";
    public static final String PKG_JD = "com.jingdong.app.mall";
    public static final String PKG_JD_FINANCE = "com.jd.jrapp";
    public static final String PKG_MEITUAN = "com.sankuai.meituan";
    public static final String PKG_DIANPING = "com.dianping.v1";
    public static final String PKG_PINDUODUO = "com.xunmeng.pinduoduo";
    public static final String PKG_DOUYIN = "com.ss.android.ugc.aweme";
    public static final String PKG_DOU_SHENG_SHENG = "com.ss.android.ugc.lifeservices";
    public static final String PKG_TAOBAO = "com.taobao.taobao";
    public static final String PKG_TMALL = "com.tmall.wireless";
    public static final String PKG_ALIBABA = "com.alibaba.wireless";
    public static final String PKG_XIANYU = "com.taobao.idlefish";
    public static final String PKG_ELEME = "me.ele";
    public static final String PKG_HEMA = "com.wudaokou.hippo";
    public static final String PKG_KUAISHOU = "com.kuaishou";
    public static final String PKG_XHS = "com.xingin.xhs";
    public static final String PKG_HUAWEI_WALLET = "com.huawei.wallet";
    public static final String PKG_CCB_LIFE = "com.ccb";
    public static final String PKG_DCEP = "cn.gov.pbc.dcep";
    public static final String PKG_MYBANK = "com.mybank.android.phone";

    private static final Map<String, List<ChannelRule>> BY_PACKAGE = new LinkedHashMap<>();

    static {
        registerWeChat();
        registerAlipay();
        registerUnionPay();
        registerJD();
        registerMeituan();
        registerPinduoduo();
        registerDouyin();
        registerTaobaoFamily();
        registerEleme();
        registerHema();
        registerKuaishouAndXhs();
        registerHuaweiWallet();
        registerCcbLife();
        registerDigitalRmb();
    }

    private ChannelRegistry() {
    }

    // ==================== 各渠道注册 ====================

    /** 微信。出处：附件4 base4_report.md R3（action/t），附件1 base1_report.md B1-30/B1-31。 */
    private static void registerWeChat() {
        ChannelRule rule = new ChannelRule.Builder("wechat", "微信")
                .category("其他")
                .income(
                        "你已收款", "已收款", "已存入零钱", "已存入经营账户",
                        "转账成功", "收款成功", "退款成功", "退款处理完成，微信已入账",
                        "已转入", "到账成功", "充值成功")
                .expense(
                        "支付成功", "付款成功", "交易成功", "提现成功", "已转出",
                        "当前状态")
                .labels(
                        "交易详情", "商品名称", "交易状态", "转账单号", "付款单号", "收款单号",
                        "退款状态", "退款单号", "赔付状态", "赔付单号", "付款商家", "付款备注",
                        "付款方留言", "支付场景", "商户简称", "收款账号", "收款方备注",
                        "二维码收款", "零钱通余额", "支付方式", "收款方式", "退款方式",
                        "支付时间", "转账时间", "收款时间", "到账时间", "退款时间", "交易时间",
                        "优惠", "信用卡还款", "还款")
                .accounts("零钱", "零钱通", "微信钱包", "微信零钱", "微信经营账户", "经营账户")
                .activities(
                        "com.tencent.mm.ui.LauncherUI",
                        "com.tencent.mm.plugin.remittance.ui.RemittanceDetailUI",
                        "com.tencent.mm.plugin.remittance.ui.RemittanceUI",
                        "com.tencent.mm.plugin.remittance.ui.RemittanceBusiUI",
                        "com.tencent.mm.plugin.wallet_index.ui.OrderHandlerUI",
                        "com.tencent.mm.plugin.wallet_index.ui.WalletBrandUI",
                        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI",
                        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewDetailUI",
                        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyDetailUI",
                        "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyPrepareUI",
                        "com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI",
                        "com.tencent.mm.plugin.wallet_core.ui.WalletOrderInfoNewUI",
                        "com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI",
                        "com.tencent.mm.plugin.webview.ui.tools.WebViewUI",
                        "com.tencent.mm.framework.app.UIPageFragmentActivity",
                        "com.tencent.mm.plugin.lite.ui.WxaLiteAppTransparentLiteUI",
                        "com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI",
                        "com.tencent.mm.plugin.aa.ui.PaylistAAUI",
                        "com.tencent.mm.plugin.appbrand.ui.AppBrandUI00",
                        "com.tencent.mm.plugin.appbrand.ui.AppBrandPluginUI",
                        "com.tencent.mm.plugin.scanner.ui.BaseScanUI")
                .build();
        add(PKG_WECHAT, rule);
    }

    /** 支付宝。出处：附件4 base4_report.md R2（action/b），附件1 base1_report.md B1-32/B1-33。 */
    private static void registerAlipay() {
        ChannelRule rule = new ChannelRule.Builder("alipay", "支付宝")
                .category("其他")
                .income(
                        "已收款", "你已收款", "收款成功", "资金待入账", "转账成功",
                        "退款成功", "已全额退款", "退回成功", "赔付成功", "有退款",
                        "领取成功", "充值成功")
                .expense(
                        "支付成功", "付款成功", "交易成功", "代付成功", "自动扣款成功",
                        "自动续费成功", "免密支付成功", "亲情卡付款成功", "支付宝小荷包付款成功",
                        "扣款成功", "缴费中", "派送中", "领取中", "还款成功")
                .labels(
                        "收款方", "付款方式", "付款信息", "交易方式", "退款方式", "支付时间",
                        "收款时间", "创建时间", "订单金额", "订单详情", "交易详情", "商品说明",
                        "商品图片", "订单备注", "缴费说明", "充值说明", "付款备注", "红包说明",
                        "理由", "收款理由", "转账备注", "收款账号", "账户余额", "余额", "可用余额")
                .accounts("余额宝", "花呗", "借呗", "支付宝余额", "账户余额", "余额")
                .activities(
                        "com.eg.android.AlipayGphone.AlipayLogin",
                        "com.alipay.android.msp.ui.views.MspContainerActivity",
                        "com.alipay.android.msp.ui.views.MspUniRenderActivity",
                        "com.alipay.android.phone.discovery.envelope.get.SnsCouponDetailActivity")
                .build();
        add(PKG_ALIPAY, rule);
    }

    /** 云闪付。出处：附件4 base4_report.md R9（action/p），附件1 B1-34。 */
    private static void registerUnionPay() {
        ChannelRule rule = new ChannelRule.Builder("unionpay", "云闪付")
                .category("其他")
                .income("收入金额", "转账成功", "转出成功", "收款成功", "退款成功")
                .expense("支付成功", "付款方式", "本次还款金额", "立即还", "分期还")
                .labels(
                        "支出金额", "订单金额", "实付金额（元）", "实收金额（元）", "收入金额",
                        "商户名称", "乘车线路", "交易类型", "卡号", "尾号", "付款卡", "收款卡",
                        "付款卡号", "时间", "订单时间", "扣款时间", "交易时间", "分类",
                        "优惠信息", "当前状态", "手续费", "转账金额", "信用卡", "收款银行",
                        "信用卡号", "收款方式", "付款银行", "付款方式", "对方卡号", "收款卡号",
                        "创建时间")
                .accounts("信用卡", "借记卡", "储蓄卡", "云闪付", "银联")
                .activities(
                        "com.unionpay.activity.UPActivityMain",
                        "com.unionpay.activity.payment.UPActivityScan",
                        "com.unionpay.activity.payment.UPActivityPaymentQrCodeOut",
                        "com.unionpay.activity.react.UPActivityReactNative")
                .build();
        add(PKG_UNIONPAY, rule);
    }

    /** 京东系（商城 + 金融）。出处：附件4 base4_report.md R5（action/i、w）。 */
    private static void registerJD() {
        ChannelRule mall = new ChannelRule.Builder("jd_mall", "京东购物")
                .category("购物")
                .income("退款成功", "已退款", "已全额退款至", "还款成功")
                .expense("支付成功", "付款成功", "交易成功", "下单成功", "实付")
                .labels(
                        "交易说明：", "交易说明", "支付方式：", "支付方式", "创建时间：",
                        "创建时间", "退款说明：", "退款说明", "退款至：", "退款至", "京东白条",
                        "白条", "实付", "已优惠", "共优惠", "商品名称", "京东自营",
                        "打包费", "送达备注", "确认订单")
                .accounts("京东白条", "白条", "京东钱包", "京东钱包余额", "微信支付", "数字人民币")
                .activities(
                        "com.jd.lib.cashier.complete.view.CashierCompleteActivity",
                        "com.jd.lib.cashier.sdk.complete.view.CashierCompleteActivity",
                        "com.jd.lib.settlement.fillorder.activity.PopupNewFillOrderActivity",
                        "com.jd.lib.settlement.fillorder.activity.NewFillOrderActivity",
                        "com.jd.lib.cart.ShoppingCartNewActivity",
                        "com.jd.lib.cashier.sdk.pay.view.CashierPayActivity",
                        "com.jingdong.app.mall.bundle.cashierfinish.view.CashierUserContentCompleteActivity",
                        "com.jingdong.app.mall.WebActivity",
                        "com.jd.lib.jdpaysdk.JDPayActivity",
                        "com.jd.lib.productdetail.ProductDetailActivity",
                        "com.jingdong.app.mall.MainFrameActivity",
                        "com.wangyin.payment.jdpaysdk.counter.ui.pay.CounterActivity",
                        "com.jingdong.common.jdreactFramework.activities.JDReactNativeCommonActivity",
                        "com.jd.lib.search.view.Activity.ProductListActivity")
                .build();
        add(PKG_JD, mall);

        ChannelRule finance = new ChannelRule.Builder("jd_finance", "京东金融")
                .category("转账")
                .income("还款成功", "退款成功", "已退款", "已全额退款至")
                .expense("交易成功", "支付成功", "向京东商城支付", "京东支付")
                .labels(
                        "交易说明：", "交易说明", "支付方式：", "支付方式", "创建时间：",
                        "创建时间", "京东白条", "支付立减", "收款方")
                .accounts("京东白条", "白条", "金条")
                .activities(
                        "com.jd.jrapp.bm.mainbox.main.MainActivity",
                        "com.jd.jrapp.bm.jrv8.JRCustomDyPageActivity")
                .build();
        add(PKG_JD_FINANCE, finance);
    }

    /** 美团 + 大众点评。出处：附件4 base4_report.md R6（action/k）。 */
    private static void registerMeituan() {
        ChannelRule rule = new ChannelRule.Builder("meituan", "美团")
                .category("餐饮")
                .income("退款成功", "已全额退款 ", "已退款", "退款处理完成，微信已入账",
                        "退款处理完成，支付宝已入账")
                .expense("支付成功", "先用后付自动扣款成功", "极速支付成功", "自动扣款成功")
                .labels(
                        "已优惠¥", "已优惠", "合计", "一口价", "支付渠道", "商家赠送", "准时宝",
                        "美团红包", "优享送", "外卖券", "支付优惠", "提交月付订单", "极速支付",
                        "提交订单", "交易详情", "交易时间", "支付方式", "创建时间",
                        "退款受理时间", "下单时间", "退款至", "退款", "退款-")
                .accounts("美团月付", "月付")
                .activities(
                        "com.dianping.v1.NovaMainActivity",
                        "com.dianping.shopshell.PexusPoiActivity",
                        "com.dianping.nova.picasso.DPPicassoBoxActivity",
                        "com.sankuai.waimai.bussiness.order.confirm.OrderConfirmActivity",
                        "com.sankuai.waimai.bussiness.order.confirm.OrderConfirmNoTransActivity",
                        "com.meituan.android.mrn.container.MRNBaseActivity",
                        "com.meituan.android.mrn.container.MRNStandardActivity",
                        "com.meituan.android.movie.tradebase.activity.PaySeatActivity",
                        "com.sankuai.eh.framework.EHContainerActivity",
                        "com.meituan.android.neohybrid.neo.loading.b",
                        "com.meituan.android.neohybrid.neo.loading.a",
                        "com.meituan.traveltools.mrncontainer.HTMRNBaseActivity",
                        "com.meituan.android.food.deal.FoodDealDetailActivity",
                        "com.meituan.android.pt.homepage.activity.MainActivity",
                        "com.meituan.android.mtgb.business.main.MTGMainActivity",
                        "com.sankuai.meituan.search.result.SearchResultActivity",
                        "com.sankuai.waimai.business.page.homepage.TakeoutActivity",
                        "com.sankuai.waimai.business.restaurant.poicontainer.WMRestaurantActivity",
                        "com.sankuai.waimai.business.page.homepage.MainActivity",
                        "com.meituan.android.hotel.search.HotelSearchResultActivity",
                        "com.meituan.android.hotel.reuse.detail.HotelPoiDetailActivity")
                .build();
        add(PKG_MEITUAN, rule);
        add(PKG_DIANPING, rule);
    }

    /** 拼多多。出处：附件4 base4_report.md R7（action/l）。 */
    private static void registerPinduoduo() {
        ChannelRule rule = new ChannelRule.Builder("pinduoduo", "拼多多")
                .category("购物")
                .income("退款成功", "已退款", "退款-")
                .expense("支付成功", "拼单成功", "已支付", "免拼成功", "下单成功")
                .labels(
                        "账单详情", "商品", "支付时间", "退款时间", "到账时间", "商品详情",
                        "退款商品", "关联商品", "支付方式", "退款至", "优惠",
                        "多多支付立减优惠¥", "当前状态", "交易单号", "已选:", "最高减")
                .accounts("多多钱包", "多多钱包余额")
                .activities(
                        "com.xunmeng.pinduoduo.ui.activity.HomeActivity",
                        "com.xunmeng.pinduoduo.ui.activity.MainFrameActivity",
                        "com.xunmeng.pinduoduo.sku_checkout.a",
                        "com.xunmeng.pinduoduo.activity.NewPageActivity")
                .build();
        add(PKG_PINDUODUO, rule);
    }

    /** 抖音 + 抖省省。出处：附件4 base4_report.md R8（action/o、n）。 */
    private static void registerDouyin() {
        ChannelRule douyin = new ChannelRule.Builder("douyin", "抖音")
                .category("购物")
                .income("退款成功", "已全额退款", "入账成功", "到账成功", "充值成功",
                        "自动还款成功", "还款成功")
                .expense("支付成功", "自动付款成功", "已退款(￥")
                .labels(
                        "支付方式", "付款方式", "充值方式", "到账方式", "退款方式", "交易方式",
                        "入账账户", "退款时间", "充值时间", "到账时间", "入账时间",
                        "过期时间", "支付时间", "商品订单", "在此商户的交易", "查看月付账单")
                .accounts("抖音月付", "抖音支付")
                .activities(
                        "com.ss.android.ugc.aweme.main.MainActivity",
                        "com.ss.android.ugc.aweme.commerce.sdk.MallContainerActivity",
                        "com.bytedance.android.shopping.buynow.container.BuyNowFullscreenActivity",
                        "com.bytedance.android.shopping.buynow.container.BuyNowFullscreenDialog",
                        "com.ss.android.ugc.aweme.newdetail.DitoPoiDetailActivity",
                        "com.ss.android.ugc.aweme.detail.ui.DetailActivity",
                        "com.ss.android.ugc.aweme.bullet.ui.BulletContainerActivity")
                .build();
        add(PKG_DOUYIN, douyin);

        ChannelRule dss = new ChannelRule.Builder("dou_sheng_sheng", "抖省省")
                .category("餐饮")
                .expense("支付成功")
                .labels("已优惠", "¥", "元")
                .activities(
                        "com.ss.android.ugc.aweme.main.MainActivity",
                        "com.bytedance.locallife.page.pdp.LifePdpActivity",
                        "com.bytedance.ies.bullet.service.popup.ui.primary.PrimaryDialog")
                .build();
        add(PKG_DOU_SHENG_SHENG, dss);
    }

    /** 淘宝 / 天猫 / 阿里巴巴 / 闲鱼。出处：附件4 base4_report.md R4（action/a、m、h）。 */
    private static void registerTaobaoFamily() {
        ChannelRule taobao = new ChannelRule.Builder("taobao", "淘宝")
                .category("购物")
                .expense("免密支付成功", "支付成功", "下单成功，商家备餐中",
                        "下单成功，商家正在备餐", "下单成功，商家已接单",
                        "下单成功，商家备货完成", "下单成功，等待商家接单")
                .labels("asset:", "num:", "remark:", "实付价", "券后", "合计:", "合计¥",
                        "确认付款", "确认订单", "提交订单", "七天无理由退换", "蜂鸟准时达")
                .accounts("支付宝", "花呗", "余额宝")
                .activities(
                        "com.taobao.tao.TBMainActivity",
                        "com.taobao.android.tbabilitykit.pop.StdPopContainerActivity",
                        "com.taobao.android.purchase.aura.TBBuyActivity",
                        "com.taobao.themis.container.app.TMSActivity",
                        "com.taobao.search.searchdoor.SearchDoorActivity",
                        "com.taobao.search.sf.MainSearchResultActivity",
                        "com.taobao.android.detail.alittdetail.TTDetailActivity",
                        "com.taobao.android.detail.wrapper.activity.DetailActivity",
                        "com.taobao.android.tbsku.TBXSkuActivity")
                .build();
        add(PKG_TAOBAO, taobao);
        add(PKG_TMALL, taobao);

        ChannelRule alibaba = new ChannelRule.Builder("alibaba", "阿里巴巴购物")
                .category("购物")
                .expense("支付成功", "付款成功", "确认订单", "提交订单", "立即支付")
                .labels("num:", "remark:", "有限公司")
                .accounts("支付宝")
                .activities(
                        "com.alibaba.wireless.launch.home.V5HomeActivity",
                        "com.alibaba.wireless.search.aksearch.resultpage.SearchResultActivity",
                        "com.alibaba.wireless.detail_flow.OfferDetailFlowActivity",
                        "com.alibaba.wireless.container.windvane.AliWindvaneActivity",
                        "com.alibaba.wireless.popwindow.core.PopPageWindow")
                .build();
        add(PKG_ALIBABA, alibaba);

        ChannelRule xianyu = new ChannelRule.Builder("xianyu", "闲鱼")
                .category("购物")
                .expense("支付成功")
                .labels("现价", "remark:", "num:")
                .accounts("支付宝")
                .activities(
                        "com.taobao.idlefish.maincontainer.activity.MainActivity",
                        "com.taobao.idlefish.search_implement.SearchResultActivity",
                        "com.idlefish.flutterbridge.flutterboost.boost.FishFlutterBoostActivity")
                .build();
        add(PKG_XIANYU, xianyu);
    }

    /** 饿了么。出处：附件4 base4_report.md R13（action/d）。 */
    private static void registerEleme() {
        ChannelRule rule = new ChannelRule.Builder("eleme", "饿了么点餐")
                .category("餐饮")
                .expense("提交订单", "下单成功，等待商家接单", "下单成功，商家已接单",
                        "下单成功，商家正在备餐", "下单成功，商家备餐中", "下单成功，商家备货完成")
                .labels("asset:", "num:", "已选")
                .accounts("支付宝")
                .activities(
                        "me.ele.application.ui.Launcher.LauncherActivity",
                        "me.ele.shopdetailv2.lmagex.ShopDetailV3Activity",
                        "me.ele.newbooking.checkout.entrypoint.WMCheckoutActivity",
                        "me.ele.newretail.submit.RetailSubmitActivity",
                        "me.ele.shopdetailv2.ShopDetailV2Activity",
                        "me.ele.android.themis_alsc.eleme.container.EleTMSActivity",
                        "me.ele.android.emagex.container.EMagexPopupActivity")
                .build();
        add(PKG_ELEME, rule);
    }

    /** 盒马。出处：附件4 base4_report.md R12（action/g）。 */
    private static void registerHema() {
        ChannelRule rule = new ChannelRule.Builder("hema", "盒马购物")
                .category("购物")
                .expense("支付成功", "完成")
                .labels("支付成功：¥")
                .activities(
                        "com.wudaokou.hippo.launcher.splash.SplashActivity",
                        "com.wudaokou.hippo.mine.MinePageActivity",
                        "com.wudaokou.hippo.pay.PayCodeActivity")
                .build();
        add(PKG_HEMA, rule);
    }

    /** 快手 / 小红书。出处：附件4 base4_report.md R15（action/e、u）。 */
    private static void registerKuaishouAndXhs() {
        ChannelRule rule = new ChannelRule.Builder("kuaishou", "快手")
                .category("购物")
                .expense("支付成功", "购买成功", "立即支付", "免密支付", "完成")
                .labels("remark:", "num:", "asset:", "实付", "0元下单", "0元下单, 确认收货后付款")
                .activities(
                        "com.yxcorp.gifshow.HomeActivity",
                        "com.kuaishou.merchant.pagedy.page.MerchantEraActivity",
                        "com.kuaishou.merchant.container.base.MerchantKwaiDialog",
                        "com.yxcorp.plugin.search.SearchActivity",
                        "com.yxcorp.gifshow.detail.PhotoDetailActivity",
                        "com.kuaishou.live.core.basic.activity.LivePlayActivity",
                        "com.kuaishou.merchant.transaction.detail.contentdetail.MerchantContentDetailActivity",
                        "com.kuaishou.merchant.transaction.live.dynamic.page.MerchantPurchasePanelContainerV2Activity",
                        "com.kwai.kds.krn.api.page.KwaiRnActivity",
                        "com.kuaishou.merchant.basic.widget.MerchantInterceptOutsideTouchDialog")
                .build();
        add(PKG_KUAISHOU, rule);

        ChannelRule xhs = new ChannelRule.Builder("xiaohongshu", "小红书")
                .category("购物")
                .expense("支付成功", "购买成功", "立即支付", "完成")
                .labels("remark:", "num:", "asset:", "与商家协商一致后留言", "退货包运费", "7天无理由")
                .activities(
                        "com.xingin.xhs.index.v2.IndexActivityV2",
                        "com.xingin.matrix.notedetail.NoteDetailActivity",
                        "com.xingin.commercial.goodsdetail.v2.activity.GoodsDetailActivityV2")
                .build();
        add(PKG_XHS, xhs);
    }

    /** 华为支付。出处：附件4 base4_report.md R11（action/f）。 */
    private static void registerHuaweiWallet() {
        ChannelRule rule = new ChannelRule.Builder("huawei_pay", "华为支付")
                .category("其他")
                .expense("交易成功")
                .labels("商家", "优惠金额", "日期", "付款方式", "付款银行", "商品名称", "交易时间")
                .accounts("华为支付")
                .activities(
                        "com.huawei.wallet.view.MainActivity",
                        "com.huawei.nfc.carrera.ui.swipe.SwipeActivity",
                        "com.huawei.wallet.nfc.bankcard.paymentcode.ui.PaymentCodeActivity",
                        "com.huawei.wallet.nfc.bankcard.scanpay.ui.activity.ScanQrCodePayResultActivity",
                        "com.huawei.petalpay.userapp.function.billdetails.activity.BillDetailInfoActivity",
                        "com.huawei.wallet.nfc.bankcard.transactionhistory.ui.activity.UnCardTransRecordDetailActivity",
                        "com.huawei.nfc.carrera.ui.swipe.SwipeResultActivity")
                .build();
        add(PKG_HUAWEI_WALLET, rule);
    }

    /** 建行生活。出处：附件4 base4_report.md R10（action/j）。 */
    private static void registerCcbLife() {
        ChannelRule rule = new ChannelRule.Builder("ccb_life", "建行生活")
                .category("其他")
                .expense("支付成功")
                .labels("商户名称", "商户名", "支付方式", "交易时间", "商品名称", "交易详情", "订单号")
                .accounts("建设银行", "信用卡", "数字人民币")
                .activities(
                        "com.ccb.longjiLife.MainActivity",
                        "com.ccb.cloudmerchant.wallet.newOne.transactions.TransactionsActivity2",
                        "com.ccb.cloudmerchant.wallet.newOne.WalletActivity",
                        "com.ccb.cloudmerchant.wallet.newOne.view.CodeActivity",
                        "com.ccb.cloudmerchant.wallet.newOne.view.CodeResultActivity",
                        "com.ccb.cloudmerchant.wallet.transactions.TransactionsDetailActivity",
                        "com.ccb.cloudmerchant.view.WebViewActivity")
                .build();
        add(PKG_CCB_LIFE, rule);
    }

    /** 数字人民币 / 网商银行。出处：附件1 base1_report.md B1-34 包名路由表。 */
    private static void registerDigitalRmb() {
        ChannelRule dcep = new ChannelRule.Builder("dcep", "数字人民币")
                .category("其他")
                .expense("支付成功")
                .accounts("数字人民币", "数币")
                .build();
        add(PKG_DCEP, dcep);

        ChannelRule mybank = new ChannelRule.Builder("mybank", "网商银行")
                .category("其他")
                .expense("转账成功", "支付成功")
                .accounts("网商银行", "余利宝")
                .build();
        add(PKG_MYBANK, mybank);
    }

    // ==================== 查询接口 ====================

    private static void add(String pkg, ChannelRule rule) {
        List<ChannelRule> list = BY_PACKAGE.get(pkg);
        if (list == null) {
            list = new ArrayList<>();
            BY_PACKAGE.put(pkg, list);
        }
        if (!list.contains(rule)) list.add(rule);
    }

    /** 按包名取得候选渠道规则列表，未注册返回空列表。 */
    public static List<ChannelRule> forPackage(String packageName) {
        if (packageName == null) return new ArrayList<>();
        List<ChannelRule> direct = BY_PACKAGE.get(packageName);
        if (direct != null) return direct;
        // 前缀匹配兜底：处理 com.kuaishou.* / me.ele.* / com.ccb.* 等多包名渠道
        for (Map.Entry<String, List<ChannelRule>> e : BY_PACKAGE.entrySet()) {
            String key = e.getKey();
            if (key.isEmpty()) continue;
            if (packageName.startsWith(key + ".") || packageName.equals(key)) {
                return e.getValue();
            }
        }
        return new ArrayList<>();
    }

    /** 是否为本模块已注册的渠道包名。 */
    public static boolean isRegisteredPackage(String packageName) {
        return !forPackage(packageName).isEmpty();
    }

    /** 所有已注册包名，供设置页展示与日志过滤使用。 */
    public static List<String> allPackages() {
        return new ArrayList<>(BY_PACKAGE.keySet());
    }

    /** 供单元测试/调试使用的固定包名列表。 */
    static List<String> debugPackages() {
        return Arrays.asList(PKG_WECHAT, PKG_ALIPAY, PKG_UNIONPAY);
    }
}
