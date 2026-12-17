package com.example.budgetapp.batch;

import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.TagManager;

/**
 * 交易多选批量修改描述：每个字段都有独立开关，仅启用项会被写入。
 *
 * <p>安全边界：只允许修改分类、二级分类、标签、备注、不计预算这五类字段。
 * 金额、账户、类型、日期、账本、报销/退款等字段不在此模型中，也不会被 Manager 修改。</p>
 */
public final class BulkEditSpec {

    /** 是否替换一级分类。 */
    public boolean hasCategory;
    /** 新的一级分类；启用时不能为空白。 */
    public String category;

    /** 是否替换二级分类。 */
    public boolean hasSubCategory;
    /** 新的二级分类；启用时留空表示清空。 */
    public String subCategory;

    /** 是否替换场景标签。 */
    public boolean hasTags;
    /** 新标签文本（逗号分隔，可带 #）；启用时留空表示清空。 */
    public String tags;

    /** 是否替换备注。 */
    public boolean hasRemark;
    /** 新备注文本；启用时留空表示清空。仅写 Transaction.remark，不改 note。 */
    public String remark;

    /** 是否替换“不计入预算”标记。 */
    public boolean hasExcludeFromBudget;
    /** 新的 excludeFromBudget 值。 */
    public boolean excludeFromBudget;

    public BulkEditSpec() {
    }

    /** 是否至少启用了一个可修改字段。 */
    public boolean hasAnyEdit() {
        return hasCategory || hasSubCategory || hasTags || hasRemark || hasExcludeFromBudget;
    }

    /**
     * 校验本次修改请求。
     *
     * @return null 表示合法；否则为可直接展示给用户的中文错误信息。
     */
    public String validate() {
        if (!hasAnyEdit()) {
            return "请至少启用一项要修改的内容";
        }
        if (hasCategory && (category == null || category.trim().isEmpty())) {
            return "一级分类不能为空";
        }
        return null;
    }

    /** 轻量快照，避免异步任务执行期间调用方继续改动同一 Spec。 */
    public BulkEditSpec copy() {
        BulkEditSpec copy = new BulkEditSpec();
        copy.hasCategory = hasCategory;
        copy.category = category;
        copy.hasSubCategory = hasSubCategory;
        copy.subCategory = subCategory;
        copy.hasTags = hasTags;
        copy.tags = tags;
        copy.hasRemark = hasRemark;
        copy.remark = remark;
        copy.hasExcludeFromBudget = hasExcludeFromBudget;
        copy.excludeFromBudget = excludeFromBudget;
        return copy;
    }

    /**
     * 只把已启用字段应用到给定交易；其余字段原样保留。
     * 调用方应保证传入的是事务内重新读取的最新 Transaction。
     */
    public void applyTo(Transaction tx) {
        if (tx == null) {
            return;
        }
        if (hasCategory) {
            tx.category = category == null ? "" : category.trim();
        }
        if (hasSubCategory) {
            tx.subCategory = subCategory == null ? "" : subCategory.trim();
        }
        if (hasTags) {
            tx.tags = TagManager.encodeTags(TagManager.parseTags(tags));
        }
        if (hasRemark) {
            // 仅修改用户可见的 remark，绝不触碰用于还款识别/时间说明的 note。
            tx.remark = remark == null ? "" : remark.trim();
        }
        if (hasExcludeFromBudget) {
            tx.excludeFromBudget = excludeFromBudget;
        }
    }
}
