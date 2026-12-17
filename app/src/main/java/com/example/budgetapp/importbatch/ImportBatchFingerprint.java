package com.example.budgetapp.importbatch;

import com.example.budgetapp.database.Transaction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 导入批次的纯 Java 指纹工具：覆盖账单全部持久化字段，用于判断账单在导入后是否被修改。
 * 不依赖 Android，便于 JVM 单元测试锁定行为。
 */
public final class ImportBatchFingerprint {
    private ImportBatchFingerprint() {
    }

    public static String transactionFingerprint(Transaction tx) {
        if (tx == null) return "";
        StringBuilder sb = new StringBuilder(512);
        add(sb, tx.id);
        add(sb, tx.date);
        add(sb, tx.type);
        add(sb, tx.category);
        add(sb, Double.doubleToLongBits(tx.amount));
        add(sb, tx.note);
        add(sb, tx.remark);
        add(sb, tx.assetId);
        add(sb, tx.currencySymbol);
        add(sb, tx.photoPath);
        add(sb, tx.subCategory);
        add(sb, tx.targetObject);
        add(sb, tx.excludeFromBudget);
        add(sb, tx.excludeFromStats);
        add(sb, tx.isSettled);
        add(sb, tx.recurringRuleId);
        add(sb, tx.scheduledExecuteTime);
        add(sb, tx.ledgerId);
        add(sb, tx.reimburseStatus);
        add(sb, Double.doubleToLongBits(tx.reimbursedAmount));
        add(sb, tx.reimburseTime);
        add(sb, tx.reimburseAssetId);
        add(sb, tx.amortizeMonths);
        add(sb, tx.tags);
        return sha256Hex(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(String text) {
        return sha256Hex(text == null ? new byte[0] : text.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes == null ? new byte[0] : bytes);
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                out.append(Character.forDigit((b >> 4) & 0xF, 16));
                out.append(Character.forDigit(b & 0xF, 16));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static void add(StringBuilder sb, Object value) {
        String s = String.valueOf(value);
        sb.append(s.length()).append(':').append(s).append('|');
    }
}
