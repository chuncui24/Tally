package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ReimbursementClaimDao {
    @Insert
    long insert(ReimbursementClaim claim);

    @Update
    void update(ReimbursementClaim claim);

    @Query("SELECT * FROM reimbursement_claims WHERE id = :id LIMIT 1")
    ReimbursementClaim getByIdSync(int id);

    @Query("SELECT * FROM reimbursement_claims WHERE archived = 0 ORDER BY CASE WHEN settledAt > 0 THEN 1 ELSE 0 END, createdAt DESC, id DESC")
    LiveData<List<ReimbursementClaim>> getActiveClaimsLive();

    @Query("SELECT * FROM reimbursement_claims WHERE archived = 0 ORDER BY CASE WHEN settledAt > 0 THEN 1 ELSE 0 END, createdAt DESC, id DESC")
    List<ReimbursementClaim> getActiveClaimsSync();

    @Query("SELECT * FROM reimbursement_claims ORDER BY id ASC")
    List<ReimbursementClaim> getAllClaimsSync();

    @Query("DELETE FROM reimbursement_claims")
    void deleteAllClaims();

    @Query("SELECT c.id AS id, c.title AS title, c.payer AS payer, c.currencySymbol AS currencySymbol, " +
            "c.note AS note, c.submittedAt AS submittedAt, c.settledAt AS settledAt, c.archived AS archived, " +
            "c.createdAt AS createdAt, c.updatedAt AS updatedAt, COUNT(i.id) AS itemCount, " +
            "COALESCE(SUM(CASE WHEN t.id IS NULL THEN 0.0 ELSE t.amount END), 0.0) AS totalAmount, " +
            "COALESCE(SUM(CASE WHEN t.id IS NULL THEN 0.0 WHEN t.reimbursedAmount <= 0 THEN 0.0 " +
            "WHEN t.reimbursedAmount >= t.amount THEN t.amount ELSE t.reimbursedAmount END), 0.0) AS reimbursedAmount, " +
            "COALESCE(SUM(CASE WHEN t.id IS NULL THEN 0.0 WHEN t.reimbursedAmount >= t.amount THEN 0.0 " +
            "ELSE t.amount - MAX(0.0, t.reimbursedAmount) END), 0.0) AS remainingAmount " +
            "FROM reimbursement_claims c LEFT JOIN reimbursement_claim_items i ON i.claimId = c.id " +
            "LEFT JOIN transactions t ON t.id = i.transactionId " +
            "WHERE c.archived = 0 GROUP BY c.id " +
            "ORDER BY CASE WHEN c.settledAt > 0 THEN 1 ELSE 0 END, c.createdAt DESC, c.id DESC")
    LiveData<List<ReimbursementClaimSummary>> getActiveSummariesLive();

    @Insert
    long insertItem(ReimbursementClaimItem item);

    @Delete
    void deleteItem(ReimbursementClaimItem item);

    @Query("SELECT * FROM reimbursement_claim_items WHERE claimId = :claimId ORDER BY addedAt ASC, id ASC")
    List<ReimbursementClaimItem> getItemsSync(int claimId);

    @Query("SELECT * FROM reimbursement_claim_items WHERE claimId = :claimId ORDER BY addedAt ASC, id ASC")
    LiveData<List<ReimbursementClaimItem>> getItemsLive(int claimId);

    @Query("SELECT * FROM reimbursement_claim_items WHERE transactionId = :transactionId LIMIT 1")
    ReimbursementClaimItem getItemByTransactionIdSync(int transactionId);

    @Query("SELECT COUNT(*) FROM reimbursement_claim_items WHERE claimId = :claimId")
    int getItemCountSync(int claimId);

    @Query("DELETE FROM reimbursement_claim_items")
    void deleteAllItems();

    @Query("SELECT * FROM reimbursement_claim_items ORDER BY id ASC")
    List<ReimbursementClaimItem> getAllClaimItemsForBackupSync();

    @Insert
    long insertPayout(ReimbursementClaimPayout payout);

    @Delete
    void deletePayout(ReimbursementClaimPayout payout);

    @Query("SELECT * FROM reimbursement_claim_payouts WHERE id = :id LIMIT 1")
    ReimbursementClaimPayout getPayoutByIdSync(long id);

    @Query("SELECT * FROM reimbursement_claim_payouts WHERE claimId = :claimId ORDER BY receivedAt DESC, id DESC")
    LiveData<List<ReimbursementClaimPayout>> getPayoutsLive(int claimId);

    @Query("SELECT * FROM reimbursement_claim_payouts WHERE claimId = :claimId ORDER BY receivedAt DESC, id DESC")
    List<ReimbursementClaimPayout> getPayoutsSync(int claimId);

    @Query("SELECT * FROM reimbursement_claim_payouts ORDER BY id ASC")
    List<ReimbursementClaimPayout> getAllPayoutsSync();

    @Query("DELETE FROM reimbursement_claim_payouts")
    void deleteAllPayouts();

    @Insert
    long insertAllocation(ReimbursementClaimAllocation allocation);

    @Query("SELECT * FROM reimbursement_claim_allocations WHERE payoutId = :payoutId ORDER BY id ASC")
    List<ReimbursementClaimAllocation> getAllocationsSync(long payoutId);

    @Query("SELECT COUNT(*) FROM reimbursement_claim_allocations WHERE transactionId = :transactionId")
    int countAllocationsForTransactionSync(int transactionId);

    @Query("SELECT * FROM reimbursement_claim_allocations ORDER BY id ASC")
    List<ReimbursementClaimAllocation> getAllAllocationsSync();

    @Query("DELETE FROM reimbursement_claim_allocations WHERE payoutId = :payoutId")
    void deleteAllocationsForPayoutSync(long payoutId);

    @Query("DELETE FROM reimbursement_claim_allocations")
    void deleteAllAllocations();
}
