package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface EntryTemplateDao {
    @Insert
    long insert(EntryTemplate template);

    @Update
    void update(EntryTemplate template);

    @Delete
    void delete(EntryTemplate template);

    @Query("SELECT * FROM entry_templates WHERE archived = 0 ORDER BY lastUsedAt DESC, sortOrder ASC, id ASC")
    LiveData<List<EntryTemplate>> getActiveTemplatesLive();

    @Query("SELECT * FROM entry_templates WHERE archived = 0 ORDER BY lastUsedAt DESC, sortOrder ASC, id ASC")
    List<EntryTemplate> getActiveTemplatesSync();

    /** 备份用：包含已归档模板。 */
    @Query("SELECT * FROM entry_templates ORDER BY id ASC")
    List<EntryTemplate> getAllForBackupSync();

    @Query("DELETE FROM entry_templates")
    void deleteAll();

    @Query("SELECT * FROM entry_templates WHERE id = :id LIMIT 1")
    EntryTemplate getByIdSync(int id);

    @Query("UPDATE entry_templates SET usageCount = usageCount + 1, lastUsedAt = :usedAt WHERE id = :id")
    void markUsed(int id, long usedAt);

    @Query("UPDATE entry_templates SET archived = 1, updatedAt = :updatedAt WHERE id = :id")
    void archive(int id, long updatedAt);
}
