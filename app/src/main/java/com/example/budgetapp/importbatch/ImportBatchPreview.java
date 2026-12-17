package com.example.budgetapp.importbatch;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

/**
 * 纯 Java 的导入预演文案生成，保证预演阶段只读取解析结果、不触碰数据库。
 */
public final class ImportBatchPreview {
    private ImportBatchPreview() {
    }

    public static String buildSummary(BackupData data, String sourceName) {
        int income = 0;
        int expense = 0;
        int other = 0;
        if (data != null && data.records != null) {
            for (Transaction tx : data.records) {
                if (tx == null) {
                    other++;
                } else if (tx.type == 0) {
                    expense++;
                } else if (tx.type == 1) {
                    income++;
                } else {
                    other++;
                }
            }
        }
        int total = data != null && data.records != null ? data.records.size() : 0;
        int assets = data != null && data.assets != null ? data.assets.size() : 0;
        int expenseCategories = data != null && data.expenseCategories != null ? data.expenseCategories.size() : 0;
        int incomeCategories = data != null && data.incomeCategories != null ? data.incomeCategories.size() : 0;

        StringBuilder sb = new StringBuilder();
        sb.append("来源：").append(sourceName == null || sourceName.isEmpty() ? "未知来源" : sourceName).append('\n');
        sb.append("识别到 ").append(total).append(" 条候选账单（支出 ").append(expense)
                .append("、收入 ").append(income);
        if (other > 0) sb.append("、其他 ").append(other);
        sb.append("）\n");
        sb.append("可能新建的账户：").append(assets).append(" 个；同步分类：支出 ")
                .append(expenseCategories).append(" 类 / 收入 ").append(incomeCategories).append(" 类\n");
        sb.append("确认后才会写入数据库；重复记录会自动跳过。\n");
        sb.append("写入后可在「导入批次管理」撤销本次未修改的账单；已修改或受报销等关联保护的账单会保留。");
        return sb.toString();
    }
}
