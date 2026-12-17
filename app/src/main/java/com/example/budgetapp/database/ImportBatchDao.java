package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ImportBatchDao {
    @Insert
    long insert(ImportBatch batch);

    @Update
    void update(ImportBatch batch);

    @Insert
    long insertItem(ImportBatchItem item);

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC, id DESC")
    LiveData<List<ImportBatch>> getAllLive();

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC, id DESC")
    List<ImportBatch> getAllSync();

    @Query("SELECT * FROM import_batches WHERE id = :id LIMIT 1")
    ImportBatch getByIdSync(long id);

    @Query("SELECT * FROM import_batch_items WHERE batchId = :batchId AND state = 0 ORDER BY id ASC")
    List<ImportBatchItem> getPendingItemsSync(long batchId);

    @Query("SELECT COUNT(*) FROM import_batch_items WHERE batchId = :batchId AND state = :state")
    int countByState(long batchId, int state);

    @Query("UPDATE import_batch_items SET state = :state WHERE id = :id")
    void updateItemState(long id, int state);

    @Query("DELETE FROM import_batch_items")
    void deleteAllItems();

    @Query("DELETE FROM import_batches")
    void deleteAll();
}
