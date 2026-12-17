package com.example.budgetapp;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.miuix.MiuixDialogHelper;
import com.example.budgetapp.miuix.MiuixMainShellController;
import com.example.budgetapp.miuix.MiuixOs4SystemBars;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.RecurringTransactionManager;
import com.example.budgetapp.util.ThemeConfig;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private FinanceViewModel financeViewModel;
    private List<AssetAccount> allAssets = new ArrayList<>();
    private int attachedMiuixColorMode = ThemeConfig.MIUIX_COLOR_SYSTEM;
    private int attachedMiuixTopBarStyle = ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR;
    private String attachedMiuixCustomBgSig = "";
    private MiuixMainShellController shellController;

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            AppDatabase db = AppDatabase.getDatabase(getApplicationContext());
                            List<Transaction> fullTransactions = db.transactionDao().getAllTransactionsSync();
                            List<Goal> allGoals = db.goalDao().getAllGoalsSync();
                            BackupManager.exportToZip(MainActivity.this, uri, fullTransactions, allAssets, allGoals);
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "导出成功", Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            BackupData data = BackupManager.importFromZip(this, uri);
                            BackupManager.ImportResult result = BackupManager.importBackupDataToDb(this, data, false);
                            runOnUiThread(() -> {
                                if (result.recordCount > 0 || result.assetCount > 0) {
                                    Toast.makeText(this,
                                            String.format("成功导入: %d条账单, %d个资产", result.recordCount, result.assetCount),
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(this, "备份文件中未发现数据", Toast.LENGTH_SHORT).show();
                                }
                            });
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(this, "导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        ThemeConfig.applyNightMode(this);

        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);

        attachedMiuixColorMode = ThemeConfig.getMiuixColorMode(this);
        attachedMiuixTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        attachedMiuixCustomBgSig = ThemeConfig.getMiuixCustomBgStateSignature(this);

        MiuixOs4SystemBars.apply(this);

        financeViewModel.getAllAssets().observe(this, assets -> {
            this.allAssets = assets != null ? assets : new ArrayList<>();
        });

        int defaultPage = prefs.getInt("default_page", 0);
        int targetNavId = R.id.nav_record;
        switch (defaultPage) {
            case 1:
                targetNavId = R.id.nav_details;
                break;
            case 2:
                targetNavId = R.id.nav_budget;
                break;
            case 3:
                targetNavId = R.id.nav_assets;
                break;
            case 4:
                targetNavId = R.id.nav_stats;
                break;
            default:
                targetNavId = R.id.nav_record;
                break;
        }
        if (savedInstanceState != null) {
            targetNavId = savedInstanceState.getInt("current_tab_id", targetNavId);
        }

        shellController = MiuixMainShellController.attach(this, financeViewModel, targetNavId);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (shellController != null && shellController.getCurrentTabId() == R.id.nav_budget) {
                    shellController.selectTab(R.id.nav_record);
                } else {
                    finish();
                }
            }
        });

        checkPermissions();
        maybeLaunchOnboarding();
    }

    private void maybeLaunchOnboarding() {
        if (com.example.budgetapp.miuix.MiuixOnboardingActivity.isCompleted(this)) {
            return;
        }
        new Thread(() -> {
            try {
                int count = com.example.budgetapp.database.AppDatabase
                        .getDatabase(getApplicationContext())
                        .transactionDao()
                        .getTotalCountSync();
                if (count > 0) {
                    // 老用户升级已有历史数据，静默标记已完成引导，不打扰
                    com.example.budgetapp.miuix.MiuixOnboardingActivity.markCompleted(getApplicationContext());
                } else {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            com.example.budgetapp.miuix.MiuixOnboardingActivity.start(MainActivity.this, false);
                        }
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    private void checkPermissions() {
        AssistantConfig config = new AssistantConfig(this);
        if (config.isEnabled() && !isAccessibilitySettingsOn()) {
            showPermissionDialog(
                    "开启屏幕同步助手",
                    "为了提取屏幕上的支付金额，请开启‘记账屏幕同步助手’。",
                    Settings.ACTION_ACCESSIBILITY_SETTINGS
            );
        } else if (config.isEnabled() && !Settings.canDrawOverlays(this)) {
            showPermissionDialog(
                    "开启悬浮窗权限",
                    "为了在记账时显示确认弹窗，请授予‘显示在其他应用上层’权限。",
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION
            );
        }
    }

    private void showPermissionDialog(String title, String message, String action) {
        MiuixDialogHelper.showConfirmDialog(
                this,
                title,
                message,
                "去授权",
                "取消",
                false,
                () -> {
                    try {
                        Intent intent = new Intent(action);
                        if (Settings.ACTION_MANAGE_OVERLAY_PERMISSION.equals(action)) {
                            intent.setData(Uri.parse("package:" + getPackageName()));
                        }
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "无法打开设置页，请手动前往设置", Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private boolean isAccessibilitySettingsOn() {
        int accessibilityEnabled = 0;
        final String service = getPackageName() + "/" + SelectToSpeakService.class.getCanonicalName();
        try {
            accessibilityEnabled = Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Settings.SettingNotFoundException ignored) {
        }

        if (accessibilityEnabled == 1) {
            String settingValue = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (settingValue != null) {
                return settingValue.contains(service);
            }
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();

        // 【资产快照】前台补采节流执行；写入在后台线程，失败不影响首页。
        com.example.budgetapp.assets.AssetSnapshotManager.captureIfDue(getApplicationContext());

        int nowColorMode = ThemeConfig.getMiuixColorMode(this);
        int nowTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        String nowCustomBgSig = ThemeConfig.getMiuixCustomBgStateSignature(this);
        if (nowColorMode != attachedMiuixColorMode
                || nowTopBarStyle != attachedMiuixTopBarStyle
                || !nowCustomBgSig.equals(attachedMiuixCustomBgSig)) {
            recreate();
            return;
        }

        new Thread(() -> {
            try {
                RecurringTransactionManager.activatePendingTransactions(this);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();

        if (shellController != null) {
            shellController.refreshFromPrefs(this);
        }
    }

    public void switchToRecordPage() {
        if (shellController != null) {
            shellController.selectTab(R.id.nav_record);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (shellController != null) {
            outState.putInt("current_tab_id", shellController.getCurrentTabId());
        }
    }
}