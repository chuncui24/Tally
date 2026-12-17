package com.example.budgetapp.entrytemplate;

import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.TagManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 模板的纯校验/转换逻辑。真正落库仍走 FinanceViewModel 的普通记账路径，
 * 因此资产同步、备份触发、AA 分流与手动记账保持一致。
 */
public final class EntryTemplateManager {
    private EntryTemplateManager() {}

    /** 返回 null 表示合法，否则返回可直接展示给用户的原因。 */
    public static String validateForSave(EntryTemplate t) {
        if (t == null) return "模板不存在";
        String name = t.name == null ? "" : t.name.trim();
        if (name.isEmpty()) return "请填写模板名称";
        if (name.length() > 24) return "模板名称最多 24 个字";
        if (t.type != 0 && t.type != 1) return "模板仅支持支出或收入";
        if (t.category == null || t.category.trim().isEmpty()) return "请选择分类";
        if (Double.isNaN(t.amount) || Double.isInfinite(t.amount) || t.amount < 0) return "预设金额不正确";
        if (t.amount > 999999999.99) return "预设金额过大";
        return null;
    }

    /**
     * 把模板转换为一条全新的、尚未入账的 Transaction。amount 必须由用户在确认页确认。
     * Transaction.note 与手动记账一样放时间戳，避免旧版“note 恰好等于负债/借出账户名”
     * 兼容逻辑把模板名称误当成还款/收款，从而在所选 assetId 之外再改一次余额。
     * 模板的商户/用途与本次备注合并进用户可见的 remark。
     */
    public static Transaction buildTransaction(EntryTemplate t, double amount, int assetId,
                                               long timestamp, long ledgerId, String currencySymbol,
                                               String purpose, String remark) {
        if (t == null) throw new IllegalArgumentException("template is null");
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        String internalNote = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(timestamp));
        String fixedPurpose = purpose == null ? "" : purpose.trim();
        String runRemark = remark == null ? "" : remark.trim();
        String safeRemark;
        if (!fixedPurpose.isEmpty() && !runRemark.isEmpty()) {
            safeRemark = fixedPurpose + " · " + runRemark;
        } else if (!fixedPurpose.isEmpty()) {
            safeRemark = fixedPurpose;
        } else {
            safeRemark = runRemark;
        }

        Transaction tx = new Transaction(timestamp, t.type, t.category, amount, internalNote, safeRemark);
        tx.subCategory = t.subCategory == null ? "" : t.subCategory;
        tx.assetId = Math.max(0, assetId);
        tx.currencySymbol = currencySymbol == null || currencySymbol.isEmpty() ? "¥" : currencySymbol;
        tx.excludeFromBudget = t.type == 0 && t.excludeFromBudget;
        tx.targetObject = "";
        tx.photoPath = "";
        tx.isSettled = true;
        tx.ledgerId = ledgerId > 0 ? ledgerId : 1L;
        tx.reimburseStatus = Transaction.REIMBURSE_NONE;
        tx.reimbursedAmount = 0.0;
        List<String> tags = TagManager.mergeTagsWithRemark(TagManager.parseTags(t.tags), safeRemark);
        tx.tags = TagManager.encodeTags(tags);
        return tx;
    }

    /** 模板标签规范化为内部逗号分隔格式；空白输入返回空串。 */
    public static String normalizeTags(String raw) {
        return TagManager.encodeTags(TagManager.parseTags(raw));
    }
}
