package com.example.budgetapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetSnapshot;
import com.example.budgetapp.database.EntryTemplate;
import com.example.budgetapp.database.ReimbursementClaim;
import com.example.budgetapp.database.ReimbursementClaimAllocation;
import com.example.budgetapp.database.ReimbursementClaimItem;
import com.example.budgetapp.database.ReimbursementClaimPayout;
import com.example.budgetapp.database.SavingPlan;
import com.example.budgetapp.database.SavingPlanEntry;
import com.google.gson.Gson;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class BackupV9DataTest {
    @Test
    public void newLocalDataRoundTripsThroughBackupJson() {
        BackupData data = new BackupData();
        assertEquals(10, data.version);

        EntryTemplate template = new EntryTemplate();
        template.id = 4;
        template.name = "早餐";
        template.assetId = 2;
        template.amount = 12.5;
        template.tags = "通勤,早餐";
        template.excludeFromBudget = true;
        data.entryTemplates = Collections.singletonList(template);

        SavingPlan plan = new SavingPlan();
        plan.id = 8;
        plan.name = "52周";
        plan.ruleType = SavingPlan.RULE_INCREASE;
        plan.frequency = SavingPlan.FREQ_WEEKLY;
        plan.periodCount = 52;
        plan.startAmountCents = 100;
        plan.stepCents = 100;
        plan.targetCents = 137800;
        plan.sourceAssetId = 2;
        plan.targetAssetId = 3;
        data.savingPlans = Collections.singletonList(plan);

        SavingPlanEntry entry = new SavingPlanEntry();
        entry.id = 11;
        entry.planId = 8;
        entry.periodIndex = 1;
        entry.amountCents = 100;
        entry.direction = 1;
        entry.transactionId = 99;
        data.savingPlanEntries = Collections.singletonList(entry);

        AssetSnapshot snapshot = new AssetSnapshot();
        snapshot.id = 5;
        snapshot.accountId = 3;
        snapshot.accountName = "储蓄卡";
        snapshot.accountType = 0;
        snapshot.snapshotDay = "2026-12-17";
        snapshot.balance = 1000.0;
        snapshot.netContribution = 1000.0;
        data.assetSnapshots = Arrays.asList(snapshot);

        ReimbursementClaim claim = new ReimbursementClaim();
        claim.id = 15;
        claim.title = "北京出差";
        claim.payer = "某某公司";
        claim.currencySymbol = "¥";
        claim.submittedAt = 1700000000000L;
        data.reimbursementClaims = Collections.singletonList(claim);
        ReimbursementClaimItem item = new ReimbursementClaimItem();
        item.id = 21;
        item.claimId = 15;
        item.transactionId = 99;
        data.reimbursementClaimItems = Collections.singletonList(item);
        ReimbursementClaimPayout payout = new ReimbursementClaimPayout();
        payout.id = 30;
        payout.claimId = 15;
        payout.amountCents = 35000;
        payout.assetId = 3;
        data.reimbursementClaimPayouts = Collections.singletonList(payout);
        ReimbursementClaimAllocation allocation = new ReimbursementClaimAllocation();
        allocation.id = 40;
        allocation.payoutId = 30;
        allocation.transactionId = 99;
        allocation.amountCents = 35000;
        data.reimbursementClaimAllocations = Collections.singletonList(allocation);

        Gson gson = new Gson();
        String json = gson.toJson(data);
        BackupData restored = gson.fromJson(json, BackupData.class);

        assertNotNull(restored.entryTemplates);
        assertEquals("早餐", restored.entryTemplates.get(0).name);
        assertEquals("通勤,早餐", restored.entryTemplates.get(0).tags);
        assertTrue(restored.entryTemplates.get(0).excludeFromBudget);
        assertEquals(52, restored.savingPlans.get(0).periodCount);
        assertEquals(137800L, restored.savingPlans.get(0).targetCents);
        assertEquals(99, restored.savingPlanEntries.get(0).transactionId);
        assertEquals("2026-12-17", restored.assetSnapshots.get(0).snapshotDay);
        assertEquals(1000.0, restored.assetSnapshots.get(0).netContribution, 0.0001);
        assertEquals("北京出差", restored.reimbursementClaims.get(0).title);
        assertEquals(21L, restored.reimbursementClaimItems.get(0).id);
        assertEquals(15, restored.reimbursementClaimItems.get(0).claimId);
        assertEquals(35000L, restored.reimbursementClaimPayouts.get(0).amountCents);
        assertEquals(30L, restored.reimbursementClaimAllocations.get(0).payoutId);
    }

    @Test
    public void oldBackupWithoutV9FieldsStillDeserializes() {
        BackupData old = new Gson().fromJson("{\"version\":8,\"records\":[]}", BackupData.class);
        assertEquals(8, old.version);
        assertEquals(null, old.entryTemplates);
        assertEquals(null, old.savingPlans);
        assertEquals(null, old.assetSnapshots);
        assertEquals(null, old.reimbursementClaims);
        assertEquals(null, old.reimbursementClaimAllocations);
    }
}
