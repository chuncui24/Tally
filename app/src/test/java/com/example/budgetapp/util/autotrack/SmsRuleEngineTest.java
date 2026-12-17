package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 短信规则引擎单元测试。
 *
 * <p>测试模板逐字取自 {@code app/src/main/assets/sms_rules.json}
 * （921 条规则，877 解析 + 44 过滤，解密自附件2 {@code assets/s}）。
 * 出处：{@code apk_analysis/work/base2_report.md} 第三节。</p>
 *
 * <p><b>字段码对齐语义</b>（由 {@code parser.a.w} 字节码确认）：
 * 模板按 {@code #x;} 切成 literals 后，{@code codes[i]} 对应
 * {@code literals[i]} 与 {@code literals[i+1]} 之间的文本槽位。
 * 因此 codes 数量应等于 literals 数量减 1。</p>
 *
 * <p><b>已知数据问题</b>：规则表中有 10 条规则的字段码数量与占位符数量不一致
 * （4/5、3/4、5/4、4/3 各若干）。原实现按 {@code i < literals.length-1} 循环，
 * 多余的码被忽略；本引擎同样如此，行为与原版一致，不做额外"修正"以免偏离原规则。</p>
 */
public class SmsRuleEngineTest {

    /** 构造一条规则。 */
    private static SmsRuleEngine.Rule rule(String bank, int dir, String codes, String template) {
        SmsRuleEngine.Rule r = new SmsRuleEngine.Rule();
        r.bank = bank;
        r.direction = dir;
        r.fieldCodes = codes;
        r.template = template;
        return r;
    }

    // ==================== 预处理（parser.a.v） ====================

    @Test
    public void preprocess_convertsDigitCommaToFullWidth() {
        // 数字间半角逗号 → 全角，避免 1,234.56 被拆开
        assertEquals("1，234.56", SmsRuleEngine.preprocess("1,234.56"));
        // 非数字间的逗号不动
        assertEquals("您,好", SmsRuleEngine.preprocess("您,好"));
    }

    @Test
    public void preprocess_convertsBrackets() {
        // 字节码确认：仅在短信含 [ 与 ] 时替换为 【 】
        assertEquals("【建设银行】", SmsRuleEngine.preprocess("[建设银行]"));
        // 已是全角则不变
        assertEquals("【建设银行】", SmsRuleEngine.preprocess("【建设银行】"));
    }

    @Test
    public void preprocess_normalizesBankNames() {
        // 信合/农信/信用卡/农商行/农金/农商 → 银行
        assertEquals("【银行】", SmsRuleEngine.preprocess("【信合】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农信】"));
        assertEquals("【信用卡】".replace("信用卡", "银行"),
                SmsRuleEngine.preprocess("【信用卡】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农商行】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农金】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农商】"));
    }

    @Test
    public void preprocess_nullSafe() {
        assertEquals("", SmsRuleEngine.preprocess(null));
    }

    // ==================== 模板匹配（parser.a.u） ====================

    @Test
    public void match_buildBankSavingsExpense() {
        // 模板原文（半角 []）：您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]
        // 注意：该真实规则的 codes=1;d;a;i 中，code[0]='1'(金额) 落在「尾号1234」槽位，
        // 而金额校验（La4.e.t）要求严格数值正则，因此该槽位必然校验失败。
        // 原实现的行为是：校验失败 → 该规则不产出有效金额 → 继续尝试下一条规则。
        // 这里验证的正是这一行为：命中规则但金额无效（amount 保持 -1）。
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行储蓄卡", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您尾号1234的储蓄卡12月08日21:04支出人民币88.50元[建设银行]");
        assertNotNull("模板应命中", m);
        assertFalse(m.isFilter);
        assertEquals(0, m.direction);
        assertEquals("金额槽位是卡号，严格校验应失败", -1d, m.amount, 0.001d);
    }

    @Test
    public void match_amountSlotAlignedExtractsCorrectly() {
        // 用槽位对齐的模板验证金额提取正确性
        // literals: [您尾号, 的储蓄卡, 支出人民币, 元, 【建行】] → 槽位：卡号 | 时间 | 金额 | ""
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建行", 0, "a;d;1;i",
                "您尾号#x;的储蓄卡#x;支出人民币#x;元#x;【建行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您尾号1234的储蓄卡12月08日支出人民币88.50元【建行】");
        assertNotNull(m);
        assertEquals("金额应正确提取", 88.50d, m.amount, 0.001d);
        assertEquals("账户应取卡号槽位", "1234", m.account);
        assertTrue("时间应解析成功", m.time > 0);
    }

    @Test
    public void match_amountFromSecondSlot() {
        // 构造一条金额在第二个槽位的规则，验证槽位对齐
        // literals: [您, 的储蓄卡, 支出人民币, 元, 【建行】] → 槽位：A | B | C | D
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建行", 0, "a;1;d;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;【建行】"));

        // 槽位：尾号1234 | 88.50 | 12月08日 | ""
        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您尾号1234的储蓄卡88.50支出人民币12月08日元【建行】");
        assertNotNull(m);
        assertEquals("金额应取第二个槽位", 88.50d, m.amount, 0.001d);
    }

    @Test
    public void match_filterRuleReturnsIsFilter() {
        // 过滤规则模板原文：#x;参与#x;回#x;退订#x;（r 为空）
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("", 0, "", "#x;参与#x;回#x;退订#x;"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "恭喜您参与抽奖活动，回复T退订");
        assertNotNull(m);
        assertTrue("应识别为营销过滤规则", m.isFilter);
    }

    @Test
    public void match_noMatchReturnsNull() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        assertNull("完全不相关的文本不应命中",
                SmsRuleEngine.matchWithRules(rules, "今天天气不错"));
    }

    @Test
    public void match_segmentsMustAppearInOrder() {
        // 分段顺序错乱不应命中
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        assertNull("分段顺序错乱不应命中",
                SmsRuleEngine.matchWithRules(rules,
                        "支出人民币88元您尾号1234的储蓄卡[建设银行]"));
    }

    @Test
    public void match_emptyInputSafe() {
        assertNull(SmsRuleEngine.matchWithRules(null, "任意"));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), "任意"));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), ""));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), null));
    }

    // ==================== 金额校验（La4.e.t） ====================

    @Test
    public void amount_rejectsOverLimit() {
        // abs(amount) <= 9999999.0
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "1;i", "消费#x;元【测试银行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费99999999元【测试银行】");
        assertNotNull(m);
        assertTrue("超过 9999999 上限应被拒绝", m.amount < 0);
    }

    @Test
    public void amount_acceptsValidValue() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "1;i", "消费#x;元【测试银行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费1234.56元【测试银行】");
        assertNotNull(m);
        assertEquals(1234.56d, m.amount, 0.001d);
    }

    @Test
    public void amount_stripsThousandSeparator() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "1;i", "消费#x;元【测试银行】"));

        // 预处理会把 1,234 转成 1，234，金额解析需去掉全角逗号
        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费1,234.56元【测试银行】");
        assertNotNull(m);
        assertEquals(1234.56d, m.amount, 0.001d);
    }

    // ==================== 常量与规则属性 ====================

    @Test
    public void maxAmountConstant() {
        assertEquals(9999999.0d, SmsRuleEngine.MAX_AMOUNT, 0.001d);
    }

    @Test
    public void rule_isFilterDetection() {
        SmsRuleEngine.Rule parse = rule("建设银行", 0, "1;d;a;i", "模板");
        assertFalse("r 非空不是过滤规则", parse.isFilter());

        SmsRuleEngine.Rule filter = rule("", 0, "", "模板");
        assertTrue("r 为空是过滤规则", filter.isFilter());

        SmsRuleEngine.Rule blank = rule("", 0, "   ", "模板");
        assertTrue("r 全空白也算过滤规则", blank.isFilter());
    }
}
