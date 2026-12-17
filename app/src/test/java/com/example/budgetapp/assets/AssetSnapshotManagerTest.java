package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.AssetSnapshot;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;

/**
 * 仅验证可在 JVM 上直接运行的快照净额公式、快照映射、本地日期与自动采样策略。
 */
public class AssetSnapshotManagerTest {
    private static final double EPS = 0.000_001;
    private static final long MINUTE_MS = 60_000L;

    @Test
    public void positiveAssetTypesContributePositiveBalanceOnlyWhenIncluded() {
        for (int type : new int[]{0, 2, 3}) {
            assertEquals(1234.5, AssetSnapshotManager.netContributionFor(type, 1234.5, true), EPS);
            assertEquals(0.0, AssetSnapshotManager.netContributionFor(type, 1234.5, false), EPS);
        }
    }

    @Test
    public void liabilityAndInstallmentContributeNegativelyOnlyWhenIncluded() {
        for (int type : new int[]{1, 4}) {
            assertEquals(-500.25, AssetSnapshotManager.netContributionFor(type, 500.25, true), EPS);
            assertEquals(0.0, AssetSnapshotManager.netContributionFor(type, 500.25, false), EPS);
        }
    }

    @Test
    public void signedBalancesAreNotForcedToAbsoluteValues() {
        assertEquals(-40.0, AssetSnapshotManager.netContributionFor(0, -40.0, true), EPS);
        assertEquals(40.0, AssetSnapshotManager.netContributionFor(1, -40.0, true), EPS);
    }

    @Test
    public void installmentSnapshotBalanceUsesRemainingAmountInsteadOfSurfaceAmount() {
        double remaining = AssetSnapshotManager.balanceForSnapshot(4, 3000.0, 750.0);
        assertEquals(750.0, remaining, EPS);
        assertEquals(-750.0, AssetSnapshotManager.netContributionFor(4, remaining, true), EPS);
        assertEquals(0.0, AssetSnapshotManager.netContributionFor(4, remaining, false), EPS);
    }

    @Test
    public void nonInstallmentSnapshotBalanceKeepsAccountAmount() {
        for (int type : new int[]{0, 1, 2, 3}) {
            assertEquals(88.5, AssetSnapshotManager.balanceForSnapshot(type, 88.5, 999.0), EPS);
        }
    }

    @Test
    public void accountOverloadsMirrorScalarRulesForEveryNonInstallmentType() {
        AssetAccount asset = account("招商银行", 1000.0, 0);
        AssetAccount liability = account("信用卡", 250.0, 1);
        AssetAccount lent = account("借给朋友", 120.0, 2);
        AssetAccount investment = account("基金账户", 300.0, 3);

        assertEquals(1000.0, AssetSnapshotManager.balanceForSnapshot(asset), EPS);
        assertEquals(1000.0, AssetSnapshotManager.netContributionFor(asset), EPS);
        assertEquals(-250.0, AssetSnapshotManager.netContributionFor(liability), EPS);
        assertEquals(120.0, AssetSnapshotManager.netContributionFor(lent), EPS);
        assertEquals(300.0, AssetSnapshotManager.netContributionFor(investment), EPS);

        investment.isIncludedInTotal = false;
        assertEquals(300.0, AssetSnapshotManager.balanceForSnapshot(investment), EPS);
        assertEquals(0.0, AssetSnapshotManager.netContributionFor(investment), EPS);
        assertEquals(0.0, AssetSnapshotManager.netContributionFor((AssetAccount) null), EPS);
        assertEquals(0.0, AssetSnapshotManager.balanceForSnapshot((AssetAccount) null), EPS);
    }

    @Test
    public void buildSnapshotCarriesOriginalCurrencyAndAccountFacts() {
        AssetAccount account = account("旅行基金", 880.5, 3);
        account.id = 42;
        account.currencySymbol = " US$ ";

        AssetSnapshot snapshot = AssetSnapshotManager.buildSnapshot(
                account, "2026-12-17", 123456789L, " manual "
        );

        assertEquals(0L, snapshot.id);
        assertEquals(42, snapshot.accountId);
        assertEquals("旅行基金", snapshot.accountName);
        assertEquals(3, snapshot.accountType);
        assertEquals("2026-12-17", snapshot.snapshotDay);
        assertEquals("US$", snapshot.currencySymbol);
        assertEquals(880.5, snapshot.balance, EPS);
        assertEquals(880.5, snapshot.netContribution, EPS);
        assertTrue(snapshot.included);
        assertTrue(snapshot.active);
        assertEquals(123456789L, snapshot.capturedAt);
        assertEquals("MANUAL", snapshot.source);
    }

    @Test
    public void excludedLiabilityKeepsBalanceButHasZeroContributionAndSafeDefaults() {
        AssetAccount account = account(null, 500.0, 1);
        account.id = 7;
        account.currencySymbol = "   ";
        account.isIncludedInTotal = false;

        AssetSnapshot snapshot = AssetSnapshotManager.buildSnapshot(
                account, "2026-12-17", 1L, "unknown-source"
        );

        assertEquals("", snapshot.accountName);
        assertEquals("¥", snapshot.currencySymbol);
        assertEquals(500.0, snapshot.balance, EPS);
        assertEquals(0.0, snapshot.netContribution, EPS);
        assertFalse(snapshot.included);
        assertTrue(snapshot.active);
        assertEquals("AUTO", snapshot.source);
    }

    @Test
    public void sourceIsNormalizedToAutoOrManual() {
        assertEquals("AUTO", AssetSnapshotManager.normalizeSource(null));
        assertEquals("AUTO", AssetSnapshotManager.normalizeSource("auto"));
        assertEquals("AUTO", AssetSnapshotManager.normalizeSource("other"));
        assertEquals("AUTO", AssetSnapshotManager.normalizeSource("   "));
        assertEquals("MANUAL", AssetSnapshotManager.normalizeSource(" MANUAL "));
        assertEquals("MANUAL", AssetSnapshotManager.normalizeSource("manual"));
    }

    @Test
    public void snapshotDayUsesTheProvidedLocalTimezoneAtUtcBoundary() {
        long timestamp = Instant.parse("2026-12-16T16:30:00Z").toEpochMilli();

        assertEquals("2026-12-17", AssetSnapshotManager.snapshotDayFor(timestamp, ZoneId.of("Asia/Shanghai")));
        assertEquals("2026-12-16", AssetSnapshotManager.snapshotDayFor(timestamp, ZoneId.of("UTC")));
        assertEquals("2026-12-16", AssetSnapshotManager.snapshotDayFor(timestamp, ZoneId.of("America/Los_Angeles")));
    }

    @Test
    public void autoCaptureIsDueOnFirstUseEveryIntervalAndClockRollback() {
        ZoneId utc = ZoneId.of("UTC");
        long now = Instant.parse("2026-12-17T04:00:00Z").toEpochMilli();

        assertTrue(AssetSnapshotManager.isAutoCaptureDue(
                now, 0L, AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, utc
        ));
        assertFalse(AssetSnapshotManager.isAutoCaptureDue(
                now, now - (14L * MINUTE_MS + 59_000L), AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, utc
        ));
        assertTrue(AssetSnapshotManager.isAutoCaptureDue(
                now, now - AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, utc
        ));
        assertTrue(AssetSnapshotManager.isAutoCaptureDue(
                now, now + 1L, AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, utc
        ));
    }

    @Test
    public void localDateChangeTriggersCaptureEvenBeforeTheIntervalElapsed() {
        ZoneId shanghai = ZoneId.of("Asia/Shanghai");
        // 上海时间 2026-12-16 23:50 → 2026-12-17 00:01，仅 11 分钟；UTC 仍是同一天。
        long last = Instant.parse("2026-12-16T15:50:00Z").toEpochMilli();
        long now = Instant.parse("2026-12-16T16:01:00Z").toEpochMilli();

        assertTrue(AssetSnapshotManager.isAutoCaptureDue(
                now, last, AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, shanghai
        ));
        assertFalse(AssetSnapshotManager.isAutoCaptureDue(
                now, last, AssetSnapshotManager.AUTO_CAPTURE_INTERVAL_MS, ZoneId.of("UTC")
        ));
    }

    private static AssetAccount account(String name, double amount, int type) {
        return new AssetAccount(name, amount, type);
    }
}
