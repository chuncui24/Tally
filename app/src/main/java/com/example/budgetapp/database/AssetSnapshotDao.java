package com.example.budgetapp.database;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AssetSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long upsert(AssetSnapshot snapshot);

    @Query("UPDATE asset_snapshots SET active = 0 WHERE snapshotDay = :day")
    void deactivateDay(String day);

    @Query("SELECT * FROM asset_snapshots WHERE snapshotDay = :day")
    List<AssetSnapshot> getByDaySync(String day);

    @Query("SELECT * FROM asset_snapshots ORDER BY snapshotDay ASC, currencySymbol ASC, accountId ASC")
    List<AssetSnapshot> getAllSync();

    @Query("SELECT snapshotDay AS snapshotDay, currencySymbol AS currencySymbol, " +
            "SUM(CASE WHEN accountType IN (0, 2, 3) THEN balance ELSE 0.0 END) AS totalAssets, " +
            "SUM(CASE WHEN accountType IN (1, 4) THEN balance ELSE 0.0 END) AS totalLiabilities, " +
            "SUM(netContribution) AS netWorth " +
            "FROM asset_snapshots WHERE active = 1 AND included = 1 " +
            "GROUP BY snapshotDay, currencySymbol ORDER BY snapshotDay ASC, currencySymbol ASC")
    LiveData<List<AssetSnapshotSummary>> getSummariesLive();

    @Query("SELECT snapshotDay AS snapshotDay, currencySymbol AS currencySymbol, " +
            "SUM(CASE WHEN accountType IN (0, 2, 3) THEN balance ELSE 0.0 END) AS totalAssets, " +
            "SUM(CASE WHEN accountType IN (1, 4) THEN balance ELSE 0.0 END) AS totalLiabilities, " +
            "SUM(netContribution) AS netWorth " +
            "FROM asset_snapshots WHERE active = 1 AND included = 1 " +
            "GROUP BY snapshotDay, currencySymbol ORDER BY snapshotDay ASC, currencySymbol ASC")
    List<AssetSnapshotSummary> getSummariesSync();

    @Query("SELECT COUNT(*) FROM asset_snapshots")
    int countSync();

    @Query("DELETE FROM asset_snapshots")
    void deleteAll();
}
