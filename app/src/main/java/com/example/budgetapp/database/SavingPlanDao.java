package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface SavingPlanDao {
    @Insert
    long insert(SavingPlan plan);

    @Update
    void update(SavingPlan plan);

    @Delete
    void delete(SavingPlan plan);

    @Query("SELECT * FROM saving_plans WHERE status != 3 ORDER BY CASE WHEN status = 0 THEN 0 WHEN status = 1 THEN 1 ELSE 2 END, createdAt DESC")
    LiveData<List<SavingPlan>> getVisiblePlansLive();

    @Query("SELECT * FROM saving_plans ORDER BY createdAt DESC")
    List<SavingPlan> getAllSync();

    @Query("SELECT * FROM saving_plans ORDER BY id ASC")
    List<SavingPlan> getAllForBackupSync();

    @Query("DELETE FROM saving_plans")
    void deleteAllPlans();

    @Query("DELETE FROM saving_plan_entries")
    void deleteAllEntries();

    @Query("SELECT * FROM saving_plans WHERE id = :id LIMIT 1")
    SavingPlan getByIdSync(int id);

    @Insert
    long insertEntry(SavingPlanEntry entry);

    @Update
    void updateEntry(SavingPlanEntry entry);

    @Delete
    void deleteEntry(SavingPlanEntry entry);

    @Query("SELECT * FROM saving_plan_entries WHERE planId = :planId ORDER BY occurredAt DESC, id DESC")
    LiveData<List<SavingPlanEntry>> getEntriesLive(int planId);

    @Query("SELECT * FROM saving_plan_entries WHERE planId = :planId ORDER BY occurredAt DESC, id DESC")
    List<SavingPlanEntry> getEntriesSync(int planId);

    @Query("SELECT * FROM saving_plan_entries WHERE planId = :planId AND periodIndex = :periodIndex AND direction = 1 LIMIT 1")
    SavingPlanEntry getCompletedPeriod(int planId, int periodIndex);

    @Query("SELECT COALESCE(SUM(direction * amountCents), 0) FROM saving_plan_entries WHERE planId = :planId")
    long getSavedCentsSync(int planId);

    @Query("SELECT COUNT(*) FROM saving_plan_entries WHERE planId = :planId AND direction = 1 AND periodIndex > 0")
    int getCompletedPeriodCountSync(int planId);

    @Query("SELECT COUNT(*) FROM saving_plan_entries WHERE planId = :planId")
    int getEntryCountSync(int planId);

    @Query("SELECT COUNT(*) FROM saving_plan_entries WHERE planId = :planId AND transactionId = :transactionId")
    int countLinkedTransaction(int planId, int transactionId);
}
