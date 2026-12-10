package com.example.budgetapp.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssetSpinnerAdapter;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.CurrencyUtils;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;
import com.google.android.flexbox.FlexDirection;
import com.google.android.flexbox.FlexWrap;
import com.google.android.flexbox.FlexboxLayoutManager;
import com.google.android.flexbox.JustifyContent;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * 透明弹窗 Activity：承载自动记账确认卡片。
 * 使用 Activity 承接系统返回手势，确保输入法弹出时第一次返回先收起输入法，
 * 输入法收起后再次返回才最小化到屏幕底部边缘小把手。
 */
public class AutoTrackConfirmActivity extends AppCompatActivity {

    private final List<AssetAccount> loadedAssets = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EditText etAmount;
    private Button btnCurrency;
    private RadioGroup rgType;
    private EditText etCategory;
    private EditText etTarget;
    private EditText etNote;
    private EditText etRemark;
    private Spinner spAsset;
    private Button btnViewPhoto;

    private String selectedCategory = "";
    private String selectedSubCategory = null;
    private boolean isExcludedFromBudget = false;
    private boolean isCurrencyEnabled = false;
    private AssistantConfig config;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AutoTrackConfirmState state = AutoTrackConfirmState.getInstance();
        if (!state.active) {
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        SelectToSpeakService.dismissMinimizedHandle();
        setContentView(R.layout.window_confirm_transaction);

        FrameLayout rootView = findViewById(R.id.window_root);
        View cardContent = findViewById(R.id.window_card_content);
        if (rootView != null) {
            rootView.setBackgroundColor(Color.parseColor("#80000000"));
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
                Insets sysBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
                int bottom = Math.max(sysBars.bottom, ime.bottom);
                v.setPadding(sysBars.left, sysBars.top, sysBars.right, bottom);
                return windowInsets;
            });
            rootView.setOnClickListener(v -> {
                if (isImeVisible(rootView)) {
                    hideIme(rootView);
                } else {
                    minimizeToBottomHandle();
                }
            });
        }
        if (cardContent != null) {
            cardContent.setOnClickListener(v -> {});
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                minimizeToBottomHandle();
            }
        });

        bindViewsAndInit(rootView, state);
    }

    private boolean isImeVisible(View rootView) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(rootView);
        return insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
    }

    private void hideIme(View rootView) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(rootView.getWindowToken(), 0);
        }
    }

    private void bindViewsAndInit(FrameLayout rootView, AutoTrackConfirmState state) {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
        boolean isPhotoBackupEnabled = prefs.getBoolean("enable_photo_backup", false);
        boolean isBudgetFeatureEnabled = prefs.getBoolean("is_budget_enabled", false);
        config = new AssistantConfig(this);

        etAmount = findViewById(R.id.et_window_amount);
        btnCurrency = findViewById(R.id.btn_window_currency);
        rgType = findViewById(R.id.rg_window_type);
        RecyclerView rvCategory = findViewById(R.id.rv_window_category);
        etCategory = findViewById(R.id.et_window_category);
        etTarget = findViewById(R.id.et_window_target);
        etNote = findViewById(R.id.et_window_note);
        etRemark = findViewById(R.id.et_window_remark);
        spAsset = findViewById(R.id.sp_asset);
        Button btnSave = findViewById(R.id.btn_window_save);
        Button btnCancel = findViewById(R.id.btn_window_cancel);
        Button btnTakePhoto = findViewById(R.id.btn_window_take_photo);
        btnViewPhoto = findViewById(R.id.btn_window_view_photo);
        ImageView ivExcludeBudget = findViewById(R.id.iv_window_exclude_budget);

        isExcludedFromBudget = state.excludeFromBudget;
        if (isBudgetFeatureEnabled && ivExcludeBudget != null) {
            ivExcludeBudget.setVisibility(View.VISIBLE);
            Runnable updateDotUi = () -> {
                if (isExcludedFromBudget) {
                    ivExcludeBudget.setColorFilter(ContextCompat.getColor(this, R.color.app_blue));
                    ivExcludeBudget.setImageResource(R.drawable.ic_dot_filled);
                } else {
                    ivExcludeBudget.setColorFilter(Color.parseColor("#888888"));
                    ivExcludeBudget.setImageResource(R.drawable.ic_dot_outline);
                }
            };
            updateDotUi.run();
            ivExcludeBudget.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                isExcludedFromBudget = !isExcludedFromBudget;
                updateDotUi.run();
                Toast.makeText(this, isExcludedFromBudget ? "该笔账单将不计入预算" : "该笔账单正常计入预算", Toast.LENGTH_SHORT).show();
            });
        } else if (ivExcludeBudget != null) {
            ivExcludeBudget.setVisibility(View.GONE);
        }

        etAmount.setText(state.amountText);
        etNote.setText(state.note);
        etRemark.setText(state.remark);
        etTarget.setText(state.targetObject);

        if (isCurrencyEnabled) {
            btnCurrency.setVisibility(View.VISIBLE);
            btnCurrency.setText(state.currencySymbol);
            btnCurrency.setOnClickListener(v -> CurrencyUtils.showCurrencyDialog(this, btnCurrency, true));
        } else {
            btnCurrency.setVisibility(View.GONE);
        }

        if (isPhotoBackupEnabled) {
            btnTakePhoto.setVisibility(View.VISIBLE);
            if (state.photoPath != null && !state.photoPath.isEmpty()) {
                btnViewPhoto.setVisibility(View.VISIBLE);
            }
            btnTakePhoto.setOnClickListener(v -> showLocalPhotoDialog(rootView, actionType -> startPhotoAction(actionType, null)));
            btnViewPhoto.setOnClickListener(v -> {
                if (state.photoPath != null) {
                    startPhotoAction(PhotoActionActivity.ACTION_VIEW, state.photoPath);
                }
            });
        }

        List<String> expenseCategories = CategoryManager.getExpenseCategories(this);
        List<String> incomeCategories = CategoryManager.getIncomeCategories(this);

        if (CategoryManager.isDetailedCategoryEnabled(this)) {
            FlexboxLayoutManager flm = new FlexboxLayoutManager(this);
            flm.setFlexWrap(FlexWrap.WRAP);
            flm.setFlexDirection(FlexDirection.ROW);
            flm.setJustifyContent(JustifyContent.FLEX_START);
            rvCategory.setLayoutManager(flm);
        } else {
            rvCategory.setLayoutManager(new GridLayoutManager(this, 5));
        }

        selectedCategory = state.category;
        selectedSubCategory = state.subCategory;
        List<String> currentList = (state.type == 1) ? incomeCategories : expenseCategories;

        if (state.type == 0 || state.type == 1) {
            if (!currentList.contains(selectedCategory)) {
                if (state.type == 0 && (selectedCategory.equals("微信") || selectedCategory.equals("支付宝")
                        || selectedCategory.equals("淘宝") || selectedCategory.equals("京东") || selectedCategory.equals("拼多多"))) {
                    selectedCategory = "购物";
                } else if (state.type == 0 && selectedCategory.equals("美团")) {
                    selectedCategory = "餐饮";
                } else {
                    String customText = !state.customCategory.isEmpty() ? state.customCategory : selectedCategory;
                    selectedCategory = "自定义";
                    etCategory.setText(customText);
                    etCategory.setVisibility(View.VISIBLE);
                }
            } else if ("自定义".equals(selectedCategory)) {
                etCategory.setText(state.customCategory);
                etCategory.setVisibility(View.VISIBLE);
            }
        }

        CategoryAdapter categoryAdapter = new CategoryAdapter(this, currentList, selectedCategory, cat -> {
            selectedCategory = cat;
            selectedSubCategory = null;
            etCategory.setVisibility("自定义".equals(cat) ? View.VISIBLE : View.GONE);
        });

        categoryAdapter.setOnCategoryLongClickListener(cat -> {
            if (CategoryManager.isSubCategoryEnabled(this) && !"自定义".equals(cat)) {
                if (!cat.equals(selectedCategory)) {
                    categoryAdapter.setSelectedCategory(cat);
                    selectedCategory = cat;
                    selectedSubCategory = null;
                    etCategory.setVisibility(View.GONE);
                }
                showSubCategoryDialog(cat, categoryAdapter);
                return true;
            }
            return false;
        });
        rvCategory.setAdapter(categoryAdapter);

        if (state.type == 1) {
            rgType.check(R.id.rb_window_income);
        } else if (state.type == 3) {
            rgType.check(R.id.rb_window_liability);
            rvCategory.setVisibility(View.GONE);
            etCategory.setVisibility(View.GONE);
            etTarget.setVisibility(View.VISIBLE);
            etTarget.setHint("输入负债对象*");
        } else if (state.type == 4) {
            rgType.check(R.id.rb_window_loan);
            rvCategory.setVisibility(View.GONE);
            etCategory.setVisibility(View.GONE);
            etTarget.setVisibility(View.VISIBLE);
            etTarget.setHint("输入借出对象*");
        } else {
            rgType.check(R.id.rb_window_expense);
        }

        rgType.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_window_income) {
                rvCategory.setVisibility(View.VISIBLE);
                etTarget.setVisibility(View.GONE);
                categoryAdapter.updateData(incomeCategories);
                String first = incomeCategories.isEmpty() ? "自定义" : incomeCategories.get(0);
                categoryAdapter.setSelectedCategory(first);
                selectedCategory = first;
                selectedSubCategory = null;
                etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
            } else if (checkedId == R.id.rb_window_expense) {
                rvCategory.setVisibility(View.VISIBLE);
                etTarget.setVisibility(View.GONE);
                categoryAdapter.updateData(expenseCategories);
                String first = expenseCategories.isEmpty() ? "自定义" : expenseCategories.get(0);
                categoryAdapter.setSelectedCategory(first);
                selectedCategory = first;
                selectedSubCategory = null;
                etCategory.setVisibility("自定义".equals(first) ? View.VISIBLE : View.GONE);
            } else if (checkedId == R.id.rb_window_liability) {
                rvCategory.setVisibility(View.GONE);
                etCategory.setVisibility(View.GONE);
                etTarget.setVisibility(View.VISIBLE);
                etTarget.setHint("输入负债对象*");
                selectedCategory = "借入";
            } else if (checkedId == R.id.rb_window_loan) {
                rvCategory.setVisibility(View.GONE);
                etCategory.setVisibility(View.GONE);
                etTarget.setVisibility(View.VISIBLE);
                etTarget.setHint("输入借出对象*");
                selectedCategory = "借出";
            }
        });

        if (config.isAssetsEnabled()) {
            spAsset.setVisibility(View.VISIBLE);
            AssetSpinnerAdapter adapter = new AssetSpinnerAdapter(this);
            spAsset.setAdapter(adapter);
            AssetSpinnerAdapter.limitDropDownHeight(spAsset);

            AppDatabase.databaseWriteExecutor.execute(() -> {
                List<AssetAccount> assets = AppDatabase.getDatabase(this).assetAccountDao().getAssetsByTypeSync(0);
                List<AssetAccount> liabilities = AppDatabase.getDatabase(this).assetAccountDao().getAssetsByTypeSync(1);

                loadedAssets.clear();
                AssetAccount noAsset = new AssetAccount("不关联资产", 0, 0);
                noAsset.id = 0;
                loadedAssets.add(noAsset);
                if (assets != null) loadedAssets.addAll(assets);
                if (liabilities != null) loadedAssets.addAll(liabilities);

                int targetAssetId = (state.selectedAssetId >= 0)
                        ? state.selectedAssetId
                        : ((state.matchedAssetId > 0) ? state.matchedAssetId : config.getDefaultAssetId());

                mainHandler.post(() -> {
                    adapter.clear();
                    adapter.addAll(loadedAssets);
                    adapter.notifyDataSetChanged();
                    for (int i = 0; i < loadedAssets.size(); i++) {
                        if (loadedAssets.get(i).id == targetAssetId) {
                            spAsset.setSelection(i);
                            break;
                        }
                    }
                });
            });
        } else {
            spAsset.setVisibility(View.GONE);
        }

        btnSave.setOnClickListener(v -> {
            try {
                double finalAmountValue = Double.parseDouble(etAmount.getText().toString());
                String finalNoteText = etNote.getText().toString();
                String finalRemarkText = etRemark.getText().toString().trim();

                int checkedId = rgType.getCheckedRadioButtonId();
                int finalTypeInt = 0;
                if (checkedId == R.id.rb_window_income) finalTypeInt = 1;
                else if (checkedId == R.id.rb_window_liability) finalTypeInt = 3;
                else if (checkedId == R.id.rb_window_loan) finalTypeInt = 4;

                String finalCatName = selectedCategory;
                String targetObject = null;
                int liabilityLoanType = -1;

                if (checkedId == R.id.rb_window_liability) {
                    targetObject = etTarget.getText().toString().trim();
                    if (targetObject.isEmpty()) {
                        Toast.makeText(this, "请输入负债对象", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    liabilityLoanType = 1;
                } else if (checkedId == R.id.rb_window_loan) {
                    targetObject = etTarget.getText().toString().trim();
                    if (targetObject.isEmpty()) {
                        Toast.makeText(this, "请输入借出对象", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    liabilityLoanType = 2;
                } else if ("自定义".equals(finalCatName)) {
                    String customInput = etCategory.getText().toString().trim();
                    finalCatName = !customInput.isEmpty() ? customInput : (finalTypeInt == 1 ? "退款" : "其他");
                }

                int assetIdInt = 0;
                if (config.isAssetsEnabled() && spAsset.getSelectedItemPosition() >= 0
                        && spAsset.getSelectedItemPosition() < loadedAssets.size()) {
                    assetIdInt = loadedAssets.get(spAsset.getSelectedItemPosition()).id;
                }

                String finalSymbol = isCurrencyEnabled ? btnCurrency.getText().toString() : "¥";

                SelectToSpeakService.saveTransactionToDatabase(
                        getApplicationContext(),
                        finalAmountValue,
                        finalTypeInt,
                        finalCatName,
                        selectedSubCategory,
                        finalNoteText,
                        finalRemarkText,
                        assetIdInt,
                        finalSymbol,
                        state.photoPath,
                        state.transactionTime,
                        targetObject,
                        liabilityLoanType,
                        isExcludedFromBudget
                );
                SelectToSpeakService.dismissAutoTrackSession();
                Toast.makeText(this, "已记账", Toast.LENGTH_SHORT).show();
                finish();
                overridePendingTransition(0, 0);
            } catch (Exception e) {
                Toast.makeText(this, "金额错误", Toast.LENGTH_SHORT).show();
            }
        });

        btnCancel.setOnClickListener(v -> {
            SelectToSpeakService.dismissAutoTrackSession();
            finish();
            overridePendingTransition(0, 0);
        });
    }

    private void minimizeToBottomHandle() {
        AutoTrackConfirmState state = AutoTrackConfirmState.getInstance();
        if (etAmount != null) state.amountText = etAmount.getText().toString();
        if (etNote != null) state.note = etNote.getText().toString();
        if (etRemark != null) state.remark = etRemark.getText().toString();
        if (etCategory != null) state.customCategory = etCategory.getText().toString();
        if (etTarget != null) state.targetObject = etTarget.getText().toString();
        if (btnCurrency != null && isCurrencyEnabled) {
            state.currencySymbol = btnCurrency.getText().toString();
        }
        if (rgType != null) {
            int checkedId = rgType.getCheckedRadioButtonId();
            if (checkedId == R.id.rb_window_income) state.type = 1;
            else if (checkedId == R.id.rb_window_liability) state.type = 3;
            else if (checkedId == R.id.rb_window_loan) state.type = 4;
            else state.type = 0;
        }
        if (spAsset != null && config != null && config.isAssetsEnabled()
                && spAsset.getSelectedItemPosition() >= 0
                && spAsset.getSelectedItemPosition() < loadedAssets.size()) {
            state.selectedAssetId = loadedAssets.get(spAsset.getSelectedItemPosition()).id;
        }
        state.category = selectedCategory;
        state.subCategory = selectedSubCategory;
        state.excludeFromBudget = isExcludedFromBudget;

        SelectToSpeakService.showMinimizedHandle(getApplicationContext());
        finish();
        overridePendingTransition(0, 0);
    }

    private void showLocalPhotoDialog(FrameLayout root, java.util.function.IntConsumer listener) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_photo_action, root, false);
        View mask = new View(this);
        mask.setBackgroundColor(Color.parseColor("#80000000"));
        mask.setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
        });
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        root.addView(mask, params);
        android.view.ViewGroup.LayoutParams lp = dialogView.getLayoutParams();
        FrameLayout.LayoutParams dialogParams = new FrameLayout.LayoutParams(lp.width, lp.height);
        dialogParams.gravity = Gravity.CENTER;
        root.addView(dialogView, dialogParams);

        dialogView.findViewById(R.id.btn_action_camera).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
            listener.accept(PhotoActionActivity.ACTION_CAMERA);
        });
        dialogView.findViewById(R.id.btn_action_gallery).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
            listener.accept(PhotoActionActivity.ACTION_GALLERY);
        });
        dialogView.findViewById(R.id.btn_action_cancel).setOnClickListener(v -> {
            root.removeView(mask);
            root.removeView(dialogView);
        });
    }

    private void startPhotoAction(int actionType, String uri) {
        Intent intent = new Intent(this, PhotoActionActivity.class);
        intent.putExtra(PhotoActionActivity.EXTRA_ACTION_TYPE, actionType);
        if (uri != null) intent.putExtra(PhotoActionActivity.EXTRA_IMAGE_URI, uri);
        intent.putExtra(PhotoActionActivity.EXTRA_RECEIVER, new ResultReceiver(mainHandler) {
            @Override
            protected void onReceiveResult(int resultCode, Bundle resultData) {
                if (resultCode == 1 && resultData != null) {
                    String resultUri = resultData.getString(PhotoActionActivity.KEY_RESULT_URI);
                    AutoTrackConfirmState.getInstance().photoPath = resultUri;
                    if (resultUri != null && btnViewPhoto != null) {
                        btnViewPhoto.setVisibility(View.VISIBLE);
                    }
                }
            }
        });
        startActivity(intent);
    }

    private void showSubCategoryDialog(String parentCategory, CategoryAdapter adapter) {
        List<String> subCats = CategoryManager.getSubCategories(this, parentCategory);
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View subCatView = LayoutInflater.from(this).inflate(R.layout.dialog_select_sub_category, null);
        builder.setView(subCatView);
        AlertDialog subCatDialog = builder.create();
        if (subCatDialog.getWindow() != null) {
            subCatDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        TextView tvTitle = subCatView.findViewById(R.id.tv_title);
        tvTitle.setText(parentCategory + " - 选择细分");
        ChipGroup cgSubCategories = subCatView.findViewById(R.id.cg_sub_categories);
        TextView tvEmpty = subCatView.findViewById(R.id.tv_empty);
        View nsvContainer = subCatView.findViewById(R.id.nsv_container);
        Button btnCancel = subCatView.findViewById(R.id.btn_cancel);

        if (subCats.isEmpty()) {
            cgSubCategories.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            nsvContainer.setMinimumHeight(150);
        } else {
            cgSubCategories.setVisibility(View.VISIBLE);
            tvEmpty.setVisibility(View.GONE);
            int bgDefault = ContextCompat.getColor(this, R.color.cat_unselected_bg);
            int bgChecked = ContextCompat.getColor(this, R.color.app_blue);
            int textDefault = ContextCompat.getColor(this, R.color.text_primary);
            int textChecked = ContextCompat.getColor(this, R.color.cat_selected_text);
            int[][] states = new int[][] { new int[] { android.R.attr.state_checked }, new int[] { } };
            ColorStateList bgStateList = new ColorStateList(states, new int[] { bgChecked, bgDefault });
            ColorStateList textStateList = new ColorStateList(states, new int[] { textChecked, textDefault });
            for (String subCatName : subCats) {
                Chip chip = new Chip(this);
                chip.setText(subCatName);
                chip.setCheckable(true);
                chip.setClickable(true);
                chip.setChipBackgroundColor(bgStateList);
                chip.setTextColor(textStateList);
                chip.setChipStrokeWidth(0);
                chip.setCheckedIconVisible(false);
                if (subCatName.equals(selectedSubCategory)) {
                    chip.setChecked(true);
                }
                chip.setOnClickListener(v -> {
                    if (subCatName.equals(selectedSubCategory)) {
                        selectedSubCategory = null;
                        Toast.makeText(this, "已取消细分", Toast.LENGTH_SHORT).show();
                    } else {
                        selectedSubCategory = subCatName;
                        Toast.makeText(this, "已选择: " + subCatName, Toast.LENGTH_SHORT).show();
                    }
                    if (adapter != null) adapter.setSelectedCategory(parentCategory);
                    subCatDialog.dismiss();
                });
                cgSubCategories.addView(chip);
            }
        }
        btnCancel.setOnClickListener(v -> subCatDialog.dismiss());
        subCatDialog.show();
    }
}
