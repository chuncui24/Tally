package com.example.budgetapp.ui;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.miuix.MiuixDialogHelper;
import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssetIconHelper;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.CurrencyUtils;
import com.example.budgetapp.vector.SampleFilter;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 透明弹窗 Activity：承载小星记账风格的底部 BottomSheet 自动记账确认卡片。
 * 使用 Activity 承接系统返回手势，确保输入法弹出时第一次返回先收起输入法，
 * 输入法收起后再次返回才最小化到屏幕边缘小把手。
 */
public class AutoTrackConfirmActivity extends AppCompatActivity {

    public static final String EXTRA_FROM_PEEK = "extra_from_peek";
    private static final PathInterpolator HYPEROS_CURVE = new PathInterpolator(0.2f, 0.9f, 0.2f, 1f);
    private static final long ANIM_POP_MS = 320L;
    private static final long ANIM_EXPAND_MS = 340L;
    private static final long ANIM_COLLAPSE_MS = 280L;
    private static final long ANIM_SUBPAGE_MS = 260L;
    private static final float TOP_GRADIENT_MAX_ALPHA = 0.85f;

    private static final int PAGE_MAIN = 0;
    private static final int PAGE_CATEGORY_PICKER = 1;
    private static final int PAGE_ASSET_PICKER = 2;

    private final List<AssetAccount> loadedAssets = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FrameLayout rootView;
    private View viewScrim;
    private View cardContent;
    private View viewTopGradient;
    private VelocityTracker dragVelocityTracker;
    private View pageMain;
    private View pageCategoryPicker;
    private View pageAssetPicker;
    private int currentPage = PAGE_MAIN;

    private EditText etAmount;
    private Button btnCurrency;
    private TextView tabExpenseText, tabIncomeText, tabLiabilityText, tabLoanText;
    private View tabExpenseIndicator, tabIncomeIndicator, tabLiabilityIndicator, tabLoanIndicator;
    private TextView tvCategorySummary;
    private RecyclerView rvParentCategory;
    private RecyclerView rvSubCategory;
    private EditText etCategory;
    private EditText etTarget;
    private EditText etNote;
    private EditText etRemark;
    private ImageView ivAssetBankIcon;
    private ImageView ivAssetNetworkBadge;
    private TextView tvAssetValue;
    private TextView chipNoteTime;
    private TextView chipTxTime;
    private TextView chipExcludeBudget;
    private TextView chipReimburse;
    private ImageButton btnViewPhoto;

    // Page 1: 双栏分类选择页
    private View layoutCatPickerTitleGroup;
    private TextView tvCatPickerTitle;
    private TextView tvCatPickerSubtitle;
    private ImageButton btnCatPickerSearch;
    private EditText etCatPickerSearch;
    private RecyclerView rvCatPickerParents;
    private RecyclerView rvCatPickerSubs;
    private PickerParentAdapter catParentAdapter;
    private PickerSubAdapter catSubAdapter;
    private String pickerFocusedParent = "";
    private boolean isCatSearchOpen = false;

    // Page 2: 分组账户选择页
    private View layoutAssetPickerTitleGroup;
    private TextView tvAssetPickerSubtitle;
    private ImageButton btnAssetPickerSearch;
    private EditText etAssetPickerSearch;
    private RecyclerView rvAssetPickerList;
    private AssetPickerAdapter assetPickerAdapter;
    private boolean assetSectionExpanded = true;
    private boolean liabilitySectionExpanded = true;
    private boolean isAssetSearchOpen = false;

    private PillAdapter parentAdapter;
    private PillAdapter subAdapter;

    private List<String> expenseCategories = new ArrayList<>();
    private List<String> incomeCategories = new ArrayList<>();

    private int currentType = 0; // 0支出, 1收入, 3负债, 4借出
    private String selectedCategory = "";
    private String selectedSubCategory = null;
    private int selectedAssetId = 0;
    private long currentTransactionTime = 0L;
    private boolean isExcludedFromBudget = false;
    private boolean isReimbursable = false;
    private boolean isCurrencyEnabled = false;
    private boolean isMinimizing = false;
    private boolean minimizedBySelf = false;
    private boolean dismissedBySelf = false;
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

        boolean fromPeek = getIntent().getBooleanExtra(EXTRA_FROM_PEEK, false);
        if (!fromPeek) {
            SelectToSpeakService.dismissMinimizedHandle();
        }
        setContentView(R.layout.activity_auto_track_confirm);

        rootView = findViewById(R.id.window_root);
        viewScrim = findViewById(R.id.view_window_scrim);
        cardContent = findViewById(R.id.window_card_content);
        viewTopGradient = findViewById(R.id.view_top_feather_gradient);
        if (viewTopGradient != null) {
            int surfaceColor = ContextCompat.getColor(this, R.color.app_background);
            GradientDrawable topGrad = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{surfaceColor, ColorUtils.setAlphaComponent(surfaceColor, 0)}
            );
            viewTopGradient.setBackground(topGrad);
            viewTopGradient.setAlpha(0f);
        }
        View cardContainer = findViewById(R.id.card_window_container);
        View.OnClickListener backdropClickListener = v -> {
            if (rootView != null && isImeVisible(rootView)) {
                hideIme(rootView);
            } else {
                minimizeToBottomHandle();
            }
        };
        if (rootView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, windowInsets) -> {
                Insets sysBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
                int bottom = Math.max(sysBars.bottom, ime.bottom);
                if (cardContainer != null && cardContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) cardContainer.getLayoutParams();
                    if (lp.leftMargin != sysBars.left
                            || lp.topMargin != sysBars.top
                            || lp.rightMargin != sysBars.right
                            || lp.bottomMargin != bottom) {
                        lp.leftMargin = sysBars.left;
                        lp.topMargin = sysBars.top;
                        lp.rightMargin = sysBars.right;
                        lp.bottomMargin = bottom;
                        cardContainer.setLayoutParams(lp);
                    }
                } else {
                    v.setPadding(sysBars.left, sysBars.top, sysBars.right, bottom);
                }
                return windowInsets;
            });
            rootView.setOnClickListener(backdropClickListener);
        }
        if (viewScrim != null) {
            viewScrim.setOnClickListener(backdropClickListener);
        }
        if (cardContent != null) {
            cardContent.setOnClickListener(v -> {});
            cardContent.setAlpha(1f);
            if (viewScrim != null) {
                viewScrim.setAlpha(0f);
            }
            cardContent.setVisibility(View.INVISIBLE);
            if (fromPeek) {
                cardContent.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    int peekPx = MinimizedAutoTrackHandle.getPeekContentHeightPx(this);
                    cardContent.setAlpha(1f);
                    cardContent.setTranslationY(Math.max(0f, cardContent.getHeight() - peekPx));
                    cardContent.setVisibility(View.VISIBLE);
                    cardContent.animate()
                            .translationY(0f)
                            .setDuration(ANIM_EXPAND_MS)
                            .setInterpolator(HYPEROS_CURVE)
                            .start();
                    if (viewScrim != null) {
                        viewScrim.setAlpha(0f);
                        viewScrim.animate()
                                .alpha(1f)
                                .setDuration(300L)
                                .setInterpolator(HYPEROS_CURVE)
                                .start();
                    }
                    if (viewTopGradient != null) {
                        viewTopGradient.setAlpha(TOP_GRADIENT_MAX_ALPHA);
                        viewTopGradient.animate()
                                .alpha(0f)
                                .setDuration(280L)
                                .setInterpolator(HYPEROS_CURVE)
                                .start();
                    }
                    cardContent.postOnAnimation(SelectToSpeakService::dismissMinimizedHandle);
                });
            } else {
                cardContent.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    cardContent.setAlpha(1f);
                    cardContent.setTranslationY(Math.max(240f, cardContent.getHeight() * 0.75f));
                    cardContent.setVisibility(View.VISIBLE);
                    cardContent.animate()
                            .translationY(0f)
                            .setDuration(ANIM_POP_MS)
                            .setInterpolator(HYPEROS_CURVE)
                            .start();
                    if (viewScrim != null) {
                        viewScrim.setAlpha(0f);
                        viewScrim.animate()
                                .alpha(1f)
                                .setDuration(280L)
                                .setInterpolator(HYPEROS_CURVE)
                                .start();
                    }
                    if (viewTopGradient != null) {
                        viewTopGradient.setAlpha(TOP_GRADIENT_MAX_ALPHA * 0.65f);
                        viewTopGradient.animate()
                                .alpha(0f)
                                .setDuration(240L)
                                .setInterpolator(HYPEROS_CURVE)
                                .start();
                    }
                });
            }
        } else if (fromPeek) {
            SelectToSpeakService.dismissMinimizedHandle();
        }
        setupPullDownToMinimize(viewScrim, cardContent, findViewById(R.id.drag_handle_area));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (rootView != null && isImeVisible(rootView)) {
                    hideIme(rootView);
                } else if (currentPage == PAGE_CATEGORY_PICKER && isCatSearchOpen) {
                    setCatSearchOpen(false, true);
                } else if (currentPage == PAGE_ASSET_PICKER && isAssetSearchOpen) {
                    setAssetSearchOpen(false, true);
                } else if (currentPage != PAGE_MAIN) {
                    switchToPage(PAGE_MAIN);
                } else {
                    minimizeToBottomHandle();
                }
            }
        });

        bindViewsAndInit(rootView, state);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SelectToSpeakService.setConfirmActivityVisible(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        SelectToSpeakService.setConfirmActivityVisible(false);
    }

    @Override
    protected void onDestroy() {
        cancelViewAnimation(viewScrim);
        cancelViewAnimation(cardContent);
        cancelViewAnimation(viewTopGradient);
        cancelViewAnimation(layoutCatPickerTitleGroup);
        cancelViewAnimation(etCatPickerSearch);
        cancelViewAnimation(layoutAssetPickerTitleGroup);
        cancelViewAnimation(etAssetPickerSearch);
        if (dragVelocityTracker != null) {
            dragVelocityTracker.recycle();
            dragVelocityTracker = null;
        }
        super.onDestroy();
        SelectToSpeakService.setConfirmActivityVisible(false);
        if (!minimizedBySelf && !dismissedBySelf && !isChangingConfigurations()) {
            SelectToSpeakService.dismissAutoTrackSession();
        }
    }

    private boolean isImeVisible(View rootView) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(rootView);
        return insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
    }

    private void hideIme(View rootView) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && rootView != null) {
            imm.hideSoftInputFromWindow(rootView.getWindowToken(), 0);
        }
    }

    private void showIme(View target) {
        if (target == null) return;
        target.requestFocus();
        target.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    private void bindViewsAndInit(FrameLayout rootView, AutoTrackConfirmState state) {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        isCurrencyEnabled = prefs.getBoolean("enable_currency", false);
        boolean isPhotoBackupEnabled = prefs.getBoolean("enable_photo_backup", false);
        boolean isBudgetFeatureEnabled = prefs.getBoolean("is_budget_enabled", false);
        config = new AssistantConfig(this);

        pageMain = findViewById(R.id.page_main);
        pageCategoryPicker = findViewById(R.id.page_category_picker);
        pageAssetPicker = findViewById(R.id.page_asset_picker);

        etAmount = findViewById(R.id.et_window_amount);
        if (etAmount != null) {
            etAmount.setTag(R.id.tag_miuix_text_styled, true);
            etAmount.setBackground(null);
        }
        btnCurrency = findViewById(R.id.btn_window_currency);
        View tabExpense = findViewById(R.id.tab_expense);
        View tabIncome = findViewById(R.id.tab_income);
        View tabLiability = findViewById(R.id.tab_liability);
        View tabLoan = findViewById(R.id.tab_loan);
        tabExpenseText = findViewById(R.id.tab_expense_text);
        tabIncomeText = findViewById(R.id.tab_income_text);
        tabLiabilityText = findViewById(R.id.tab_liability_text);
        tabLoanText = findViewById(R.id.tab_loan_text);
        tabExpenseIndicator = findViewById(R.id.tab_expense_indicator);
        tabIncomeIndicator = findViewById(R.id.tab_income_indicator);
        tabLiabilityIndicator = findViewById(R.id.tab_liability_indicator);
        tabLoanIndicator = findViewById(R.id.tab_loan_indicator);

        View layoutCategoryPill = findViewById(R.id.layout_category_pill);
        tvCategorySummary = findViewById(R.id.tv_window_category_summary);
        rvParentCategory = findViewById(R.id.rv_window_parent_category);
        rvSubCategory = findViewById(R.id.rv_window_sub_category);
        etCategory = findViewById(R.id.et_window_category);
        etTarget = findViewById(R.id.et_window_target);
        etNote = findViewById(R.id.et_window_note);
        etRemark = findViewById(R.id.et_window_remark);
        View layoutAssetRow = findViewById(R.id.layout_asset_row);
        View btnSelectAsset = findViewById(R.id.btn_select_asset);
        ivAssetBankIcon = findViewById(R.id.iv_asset_bank_icon);
        ivAssetNetworkBadge = findViewById(R.id.iv_asset_network_badge);
        tvAssetValue = findViewById(R.id.tv_asset_value);
        chipNoteTime = findViewById(R.id.chip_note_time);
        chipTxTime = findViewById(R.id.chip_tx_time);
        chipExcludeBudget = findViewById(R.id.chip_exclude_budget);
        chipReimburse = findViewById(R.id.chip_reimburse);
        ImageButton btnToggleNote = findViewById(R.id.btn_window_toggle_note);
        ImageButton btnTakePhoto = findViewById(R.id.btn_window_take_photo);
        btnViewPhoto = findViewById(R.id.btn_window_view_photo);
        Button btnSave = findViewById(R.id.btn_window_save);
        Button btnCancel = findViewById(R.id.btn_window_cancel);

        etAmount.setText(state.amountText);
        etNote.setText(state.note);
        etRemark.setText(state.remark);
        etTarget.setText(state.targetObject);

        updateNoteChipText();
        etNote.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateNoteChipText(); }
        });

        View.OnClickListener toggleNoteListener = v -> {
            boolean show = etNote.getVisibility() != View.VISIBLE;
            etNote.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                etNote.requestFocus();
            } else {
                hideIme(rootView);
            }
        };
        if (btnToggleNote != null) btnToggleNote.setOnClickListener(toggleNoteListener);
        if (chipNoteTime != null) chipNoteTime.setOnClickListener(toggleNoteListener);

        currentTransactionTime = state.transactionTime > 0 ? state.transactionTime : System.currentTimeMillis();
        updateTxTimeChipUi();
        if (chipTxTime != null) {
            chipTxTime.setOnClickListener(v -> {
                Calendar cal = Calendar.getInstance();
                cal.setTimeInMillis(currentTransactionTime);
                new DatePickerDialog(this, (dateView, year, month, dayOfMonth) -> {
                    cal.set(Calendar.YEAR, year);
                    cal.set(Calendar.MONTH, month);
                    cal.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    new TimePickerDialog(this, (timeView, hourOfDay, minute) -> {
                        cal.set(Calendar.HOUR_OF_DAY, hourOfDay);
                        cal.set(Calendar.MINUTE, minute);
                        currentTransactionTime = cal.getTimeInMillis();
                        updateTxTimeChipUi();
                    }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show();
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
            });
        }

        isExcludedFromBudget = state.excludeFromBudget;
        if (chipExcludeBudget != null) {
            chipExcludeBudget.setVisibility(View.VISIBLE);
            updateBudgetChipUi();
            chipExcludeBudget.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                isExcludedFromBudget = !isExcludedFromBudget;
                updateBudgetChipUi();
                if (!isBudgetFeatureEnabled && isExcludedFromBudget) {
                    Toast.makeText(this, "已标记为不计入预算", Toast.LENGTH_SHORT).show();
                }
            });
        }

        isReimbursable = state.isReimbursable;
        if (chipReimburse != null) {
            updateReimburseChipUi();
            chipReimburse.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                isReimbursable = !isReimbursable;
                updateReimburseChipUi();
            });
        }

        if (isCurrencyEnabled) {
            btnCurrency.setVisibility(View.VISIBLE);
            btnCurrency.setText(state.currencySymbol);
            btnCurrency.setOnClickListener(v -> CurrencyUtils.showCurrencyDialog(this, btnCurrency, true));
        } else {
            btnCurrency.setVisibility(View.GONE);
        }

        if (isPhotoBackupEnabled) {
            btnTakePhoto.setVisibility(View.VISIBLE);
            if (!TextUtils.isEmpty(state.photoPath)) {
                btnViewPhoto.setVisibility(View.VISIBLE);
            }
            btnTakePhoto.setOnClickListener(v -> showLocalPhotoDialog(rootView, actionType -> startPhotoAction(actionType, null)));
            btnViewPhoto.setOnClickListener(v -> {
                if (state.photoPath != null) {
                    startPhotoAction(PhotoActionActivity.ACTION_VIEW, state.photoPath);
                }
            });
        }

        reloadCategories();

        selectedCategory = state.category;
        selectedSubCategory = state.subCategory;
        List<String> currentList = (state.type == 1) ? incomeCategories : expenseCategories;

        if (state.type == 0 || state.type == 1) {
            matchInitialCategory(state, currentList);
        }

        parentAdapter = new PillAdapter(true, true, cat -> {
            selectedCategory = cat;
            selectedSubCategory = null;
            etCategory.setVisibility("自定义".equals(cat) ? View.VISIBLE : View.GONE);
            refreshCategorySection(getCurrentCategoryList());
        });

        subAdapter = new PillAdapter(false, false, sub -> {
            if (sub.equals(selectedSubCategory)) {
                selectedSubCategory = null;
            } else {
                selectedSubCategory = sub;
            }
            subAdapter.setSelected(selectedSubCategory);
            updateCategorySummaryAndAmountColor();
        });
        rvParentCategory.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvParentCategory.setAdapter(parentAdapter);
        rvSubCategory.setLayoutManager(new GridLayoutManager(this, 4));
        rvSubCategory.setAdapter(subAdapter);

        if (layoutCategoryPill != null) {
            layoutCategoryPill.setOnClickListener(v -> {
                if (currentType == 3 || currentType == 4) {
                    return;
                }
                openCategoryPickerPage();
            });
        }

        setupCategoryPickerPage();
        setupAssetPickerPage();

        if (tabExpense != null) tabExpense.setOnClickListener(v -> selectTabType(0, true));
        if (tabIncome != null) tabIncome.setOnClickListener(v -> selectTabType(1, true));
        if (tabLiability != null) tabLiability.setOnClickListener(v -> selectTabType(3, true));
        if (tabLoan != null) tabLoan.setOnClickListener(v -> selectTabType(4, true));

        selectTabType(state.type, false);

        if (config.isAssetsEnabled() && layoutAssetRow != null) {
            layoutAssetRow.setVisibility(View.VISIBLE);
            btnSelectAsset.setOnClickListener(v -> openAssetPickerPage());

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
                    selectedAssetId = targetAssetId;
                    updateAssetValueText();
                    if (assetPickerAdapter != null) {
                        refreshAssetPickerList();
                    }
                });
            });
        } else if (layoutAssetRow != null) {
            layoutAssetRow.setVisibility(View.GONE);
        }

        btnSave.setOnClickListener(v -> {
            try {
                double finalAmountValue = Double.parseDouble(etAmount.getText().toString().trim());
                String finalNoteText = etNote.getText().toString();
                String finalRemarkText = etRemark.getText().toString().trim();

                int finalTypeInt = currentType;
                String finalCatName = selectedCategory;
                String targetObject = null;
                int liabilityLoanType = -1;

                if (finalTypeInt == 3) {
                    targetObject = etTarget.getText().toString().trim();
                    if (targetObject.isEmpty()) {
                        Toast.makeText(this, "请输入负债对象", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    liabilityLoanType = 1;
                } else if (finalTypeInt == 4) {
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

                if (isReimbursable && !finalRemarkText.contains("报销")) {
                    finalRemarkText = finalRemarkText.isEmpty() ? "[可报销]" : (finalRemarkText + " [可报销]");
                }

                int assetIdInt = config.isAssetsEnabled() ? selectedAssetId : 0;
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
                        currentTransactionTime,
                        targetObject,
                        liabilityLoanType,
                        isExcludedFromBudget
                );
                dismissedBySelf = true;
                SelectToSpeakService.dismissAutoTrackSession();
                Toast.makeText(this, "已记账", Toast.LENGTH_SHORT).show();
                finish();
                overridePendingTransition(0, 0);
            } catch (Exception e) {
                Toast.makeText(this, "金额错误", Toast.LENGTH_SHORT).show();
            }
        });

        btnCancel.setOnClickListener(v -> {
            dismissedBySelf = true;
            SelectToSpeakService.clearLastContentSignature();
            SelectToSpeakService.dismissAutoTrackSession();
            finish();
            overridePendingTransition(0, 0);
        });
    }

    private void setupPullDownToMinimize(View scrimView, View cardContent, View dragHandle) {
        if (cardContent == null || dragHandle == null) return;
        final float density = getResources().getDisplayMetrics().density;
        final float touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float dismissThreshold = 64f * density;

        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            float downY = 0f;
            float startTranslationY = 0f;
            boolean dragging = false;

            private void trackVelocity(MotionEvent event) {
                if (dragVelocityTracker == null) return;
                MotionEvent rawEvent = MotionEvent.obtain(event);
                rawEvent.setLocation(event.getRawX(), event.getRawY());
                dragVelocityTracker.addMovement(rawEvent);
                rawEvent.recycle();
            }

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isMinimizing) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        cardContent.animate().cancel();
                        if (scrimView != null) {
                            scrimView.animate().cancel();
                        }
                        if (viewTopGradient != null) {
                            viewTopGradient.animate().cancel();
                        }
                        downY = event.getRawY();
                        startTranslationY = Math.max(0f, cardContent.getTranslationY());
                        dragging = false;
                        if (dragVelocityTracker != null) {
                            dragVelocityTracker.recycle();
                        }
                        dragVelocityTracker = VelocityTracker.obtain();
                        trackVelocity(event);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        trackVelocity(event);
                        float dy = event.getRawY() - downY;
                        if (dy > touchSlop || startTranslationY > 0f) dragging = true;
                        if (dragging) {
                            int peekPx = MinimizedAutoTrackHandle.getPeekContentHeightPx(AutoTrackConfirmActivity.this);
                            float maxCollapseY = Math.max(dismissThreshold, cardContent.getHeight() - peekPx);
                            float clamped = Math.max(0f, Math.min(startTranslationY + dy, maxCollapseY));
                            float progress = maxCollapseY > 0f ? (clamped / maxCollapseY) : 0f;
                            cardContent.setTranslationY(clamped);
                            if (scrimView != null) {
                                scrimView.setAlpha(Math.max(0f, 1f - progress));
                            }
                            if (viewTopGradient != null) {
                                viewTopGradient.setAlpha(Math.min(1f, progress * 1.4f) * TOP_GRADIENT_MAX_ALPHA);
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float totalDy = event.getRawY() - downY;
                        float velocityY = 0f;
                        if (dragVelocityTracker != null) {
                            trackVelocity(event);
                            dragVelocityTracker.computeCurrentVelocity(1000);
                            velocityY = dragVelocityTracker.getYVelocity();
                            dragVelocityTracker.recycle();
                            dragVelocityTracker = null;
                        }
                        dragging = false;
                        boolean fastFlick = event.getActionMasked() == MotionEvent.ACTION_UP
                                && velocityY > 900f
                                && totalDy > 16f * density;
                        if (totalDy > dismissThreshold || fastFlick) {
                            minimizeToBottomHandle();
                        } else {
                            cardContent.animate()
                                    .translationY(0f)
                                    .setDuration(ANIM_POP_MS)
                                    .setInterpolator(HYPEROS_CURVE)
                                    .start();
                            if (scrimView != null) {
                                scrimView.animate()
                                        .alpha(1f)
                                        .setDuration(280L)
                                        .setInterpolator(HYPEROS_CURVE)
                                        .start();
                            }
                            if (viewTopGradient != null) {
                                viewTopGradient.animate()
                                        .alpha(0f)
                                        .setDuration(240L)
                                        .setInterpolator(HYPEROS_CURVE)
                                        .start();
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void matchInitialCategory(AutoTrackConfirmState state, List<String> currentList) {
        String rawCat = state.category != null ? state.category.trim() : "";
        String rawSub = state.subCategory != null ? state.subCategory.trim() : "";

        // 1. 优先匹配用户已录入的一级分类
        if (currentList.contains(rawCat)) {
            selectedCategory = rawCat;
            if ("自定义".equals(selectedCategory)) {
                etCategory.setText(state.customCategory);
                etCategory.setVisibility(View.VISIBLE);
            }
            return;
        }

        // 2. 优先匹配用户在分类设置里已录入的二级小分类
        for (String parent : currentList) {
            List<String> userSubs = CategoryManager.getSubCategories(this, parent);
            if (userSubs != null) {
                if (!rawSub.isEmpty() && userSubs.contains(rawSub)) {
                    selectedCategory = parent;
                    selectedSubCategory = rawSub;
                    return;
                }
                if (!rawCat.isEmpty() && userSubs.contains(rawCat)) {
                    selectedCategory = parent;
                    selectedSubCategory = rawCat;
                    return;
                }
            }
        }

        // 3. 匹配内置细分小分类
        for (String parent : currentList) {
            List<String> builtInSubs = getSubCategoriesForParent(parent, state.type);
            if (!rawSub.isEmpty() && builtInSubs.contains(rawSub)) {
                selectedCategory = parent;
                selectedSubCategory = rawSub;
                return;
            }
            if (!rawCat.isEmpty() && builtInSubs.contains(rawCat)) {
                selectedCategory = parent;
                selectedSubCategory = rawCat;
                return;
            }
        }

        // 4. 常见平台/商户回退
        if (state.type == 0 && (rawCat.equals("微信") || rawCat.equals("支付宝")
                || rawCat.equals("淘宝") || rawCat.equals("京东") || rawCat.equals("拼多多"))) {
            selectedCategory = currentList.contains("购物") ? "购物" : (currentList.isEmpty() ? "自定义" : currentList.get(0));
        } else if (state.type == 0 && rawCat.equals("美团")) {
            selectedCategory = currentList.contains("餐饮") ? "餐饮" : (currentList.isEmpty() ? "自定义" : currentList.get(0));
        } else {
            String customText = !state.customCategory.isEmpty() ? state.customCategory : rawCat;
            selectedCategory = currentList.contains("自定义") ? "自定义" : (currentList.isEmpty() ? "自定义" : currentList.get(0));
            if ("自定义".equals(selectedCategory)) {
                etCategory.setText(customText);
                etCategory.setVisibility(View.VISIBLE);
            }
        }
    }

    private List<String> getSubCategoriesForParent(String parent, int type) {
        List<String> result = new ArrayList<>();
        if (parent != null && !"自定义".equals(parent)) {
            List<String> userSubs = CategoryManager.getSubCategories(this, parent);
            if (userSubs != null && !userSubs.isEmpty()) {
                result.addAll(userSubs);
            } else {
                result.addAll(getDefaultSubCategories(parent, type));
            }
        }
        if (!result.contains("其他")) {
            result.add("其他");
        }
        return result;
    }

    private List<String> getDefaultSubCategories(String parent, int type) {
        if (type == 1) {
            switch (parent) {
                case "工资": return Arrays.asList("基本工资", "绩效奖金", "加班补贴");
                case "奖金": return Arrays.asList("年终奖", "项目奖金", "节日福利");
                case "投资": return Arrays.asList("理财收益", "基金股票", "利息收入");
                case "兼职": return Arrays.asList("副业收入", "劳务报酬");
                case "礼金": return Arrays.asList("红包礼金", "转账收款", "退款");
                default: return Arrays.asList("日常收入", "转账收款");
            }
        }
        switch (parent) {
            case "餐饮": return Arrays.asList("早餐", "午餐", "晚餐", "夜宵", "饮料", "水果", "买菜原料", "零食", "聚餐");
            case "交通": return Arrays.asList("公交", "地铁", "打车", "加油", "停车", "高铁飞机");
            case "购物": return Arrays.asList("生活用品", "服饰鞋包", "数码家电", "美妆护肤", "网购");
            case "娱乐": return Arrays.asList("电影演出", "游戏充值", "会员订阅", "旅游玩乐", "运动健身");
            case "医疗": return Arrays.asList("挂号问诊", "买药", "体检");
            case "教育": return Arrays.asList("书籍文具", "培训课程", "考试考证");
            case "居家": return Arrays.asList("水电燃气", "房租物业", "话费网费", "家居维修");
            default: return Arrays.asList("日常消费", "服务费");
        }
    }

    private List<String> getCurrentCategoryList() {
        return (currentType == 1) ? incomeCategories : expenseCategories;
    }

    private void selectTabType(int type, boolean resetSelection) {
        if (type != 1 && type != 3 && type != 4) {
            type = 0;
        }
        currentType = type;
        updateTabIndicators(type);

        if (type == 3) {
            rvParentCategory.setVisibility(View.GONE);
            rvSubCategory.setVisibility(View.GONE);
            etCategory.setVisibility(View.GONE);
            etTarget.setVisibility(View.VISIBLE);
            etTarget.setHint("输入负债对象*");
            selectedCategory = "借入";
            selectedSubCategory = null;
        } else if (type == 4) {
            rvParentCategory.setVisibility(View.GONE);
            rvSubCategory.setVisibility(View.GONE);
            etCategory.setVisibility(View.GONE);
            etTarget.setVisibility(View.VISIBLE);
            etTarget.setHint("输入借出对象*");
            selectedCategory = "借出";
            selectedSubCategory = null;
        } else {
            rvParentCategory.setVisibility(View.VISIBLE);
            rvSubCategory.setVisibility(View.VISIBLE);
            etTarget.setVisibility(View.GONE);
            List<String> list = getCurrentCategoryList();
            if (resetSelection) {
                selectedCategory = list.isEmpty() ? "自定义" : list.get(0);
                selectedSubCategory = null;
            }
            etCategory.setVisibility("自定义".equals(selectedCategory) ? View.VISIBLE : View.GONE);
            refreshCategorySection(list);
        }
        updateCategorySummaryAndAmountColor();
    }

    private void updateTabIndicators(int type) {
        int accent = ContextCompat.getColor(this, R.color.app_blue);
        int textSec = ContextCompat.getColor(this, R.color.text_secondary);

        updateSingleTab(tabExpenseText, tabExpenseIndicator, type == 0, accent, textSec);
        updateSingleTab(tabIncomeText, tabIncomeIndicator, type == 1, accent, textSec);
        updateSingleTab(tabLiabilityText, tabLiabilityIndicator, type == 3, accent, textSec);
        updateSingleTab(tabLoanText, tabLoanIndicator, type == 4, accent, textSec);
    }

    private void updateSingleTab(TextView text, View indicator, boolean selected, int accent, int textSec) {
        if (text != null) {
            text.setTextColor(selected ? accent : textSec);
            text.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (indicator != null) {
            indicator.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void refreshCategorySection(List<String> parentList) {
        parentAdapter.update(parentList, selectedCategory);
        int idx = parentList.indexOf(selectedCategory);
        if (idx >= 0) rvParentCategory.scrollToPosition(idx);

        List<String> subCats = getSubCategoriesForParent(selectedCategory, currentType);
        rvSubCategory.setVisibility(View.VISIBLE);
        subAdapter.update(subCats, selectedSubCategory);

        updateCategorySummaryAndAmountColor();
    }

    private void updateCategorySummaryAndAmountColor() {
        if (tvCategorySummary != null) {
            if (currentType == 3) {
                tvCategorySummary.setText("借入 / 负债");
            } else if (currentType == 4) {
                tvCategorySummary.setText("借出");
            } else if (!TextUtils.isEmpty(selectedSubCategory)) {
                tvCategorySummary.setText(selectedSubCategory);
            } else {
                tvCategorySummary.setText(TextUtils.isEmpty(selectedCategory) ? "选择分类" : selectedCategory);
            }
        }
        View categoryPill = findViewById(R.id.layout_category_pill);
        if (categoryPill != null) {
            int accent = ContextCompat.getColor(this, R.color.app_blue);
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(999f);
            pillBg.setColor(ColorUtils.setAlphaComponent(accent, 36));
            categoryPill.setBackground(pillBg);
        }
        if (etAmount != null) {
            int colorRes = R.color.income_red;
            if (currentType == 1) colorRes = R.color.expense_green;
            else if (currentType == 3 || currentType == 4) colorRes = R.color.text_primary;
            etAmount.setTextColor(ContextCompat.getColor(this, colorRes));
        }
    }

    private void updateAssetValueText() {
        if (tvAssetValue == null) return;
        String display = "不关联资产";
        AssetAccount matched = null;
        for (AssetAccount a : loadedAssets) {
            if (a.id == selectedAssetId) {
                display = a.name;
                matched = a;
                break;
            }
        }
        tvAssetValue.setText(display + " ›");
        updateAssetCompositeIcon(matched);
    }

    private void updateAssetCompositeIcon(AssetAccount account) {
        if (ivAssetBankIcon == null) return;
        boolean hasAsset = account != null && account.id > 0;
        ivAssetBankIcon.setVisibility(View.VISIBLE);
        ivAssetBankIcon.setAlpha(hasAsset ? 1.0f : 0.45f);
        if (hasAsset && AssetIconHelper.hasSvgIcon(account.svgIcon)
                && AssetIconHelper.bindSvgIcon(ivAssetBankIcon, account.svgIcon)) {
            ivAssetBankIcon.clearColorFilter();
        } else {
            ivAssetBankIcon.setLayerType(View.LAYER_TYPE_NONE, null);
            ivAssetBankIcon.setImageResource(R.drawable.ic_account_card);
            ivAssetBankIcon.setColorFilter(ContextCompat.getColor(this, R.color.app_blue));
        }
        if (ivAssetNetworkBadge != null) {
            // 预留右下角卡组织角标位，后续接入具体银行与卡组织图标映射时直接显示
            ivAssetNetworkBadge.setVisibility(View.GONE);
        }
    }

    private void reloadCategories() {
        expenseCategories = new ArrayList<>();
        for (String cat : CategoryManager.getExpenseCategories(this)) {
            if (!"自定义".equals(cat) && !SampleFilter.isExcludedChannelCategory(cat)) {
                expenseCategories.add(cat);
            }
        }
        incomeCategories = new ArrayList<>();
        for (String cat : CategoryManager.getIncomeCategories(this)) {
            if (!SampleFilter.isExcludedChannelCategory(cat)) {
                incomeCategories.add(cat);
            }
        }
    }

    private List<String> getPickerParents(int type) {
        List<String> src = (type == 1) ? incomeCategories : expenseCategories;
        List<String> result = new ArrayList<>();
        for (String cat : src) {
            if (!"自定义".equals(cat) && !SampleFilter.isExcludedChannelCategory(cat)) {
                result.add(cat);
            }
        }
        return result;
    }

    private View getPageView(int page) {
        if (page == PAGE_CATEGORY_PICKER) return pageCategoryPicker;
        if (page == PAGE_ASSET_PICKER) return pageAssetPicker;
        return pageMain;
    }

    private void switchToPage(int targetPage) {
        if (targetPage == currentPage) return;
        View fromView = getPageView(currentPage);
        View toView = getPageView(targetPage);
        if (toView == null) return;

        if (targetPage == PAGE_MAIN) {
            if (rootView != null) {
                hideIme(rootView);
            }
            setCatSearchOpen(false, false);
            setAssetSearchOpen(false, false);
        }

        boolean forward = (currentPage == PAGE_MAIN && targetPage != PAGE_MAIN);
        currentPage = targetPage;

        View[] allPages = {pageMain, pageCategoryPicker, pageAssetPicker};
        for (View p : allPages) {
            if (p != null) {
                p.animate().cancel();
                if (p != fromView && p != toView) {
                    p.setVisibility(View.GONE);
                    p.setTranslationX(0f);
                    p.setAlpha(1f);
                }
            }
        }

        float shift = 36f * getResources().getDisplayMetrics().density;

        if (fromView != null && fromView.getVisibility() == View.VISIBLE) {
            final int leavingPage = (fromView == pageMain) ? PAGE_MAIN
                    : (fromView == pageCategoryPicker ? PAGE_CATEGORY_PICKER : PAGE_ASSET_PICKER);
            fromView.animate()
                    .translationX(forward ? -shift : shift)
                    .alpha(0f)
                    .setDuration(ANIM_SUBPAGE_MS)
                    .setInterpolator(HYPEROS_CURVE)
                    .withEndAction(() -> {
                        if (currentPage != leavingPage) {
                            fromView.setVisibility(View.GONE);
                            fromView.setTranslationX(0f);
                            fromView.setAlpha(1f);
                        }
                    })
                    .start();
        }

        toView.setVisibility(View.VISIBLE);
        toView.setTranslationX(forward ? shift : -shift);
        toView.setAlpha(0f);
        toView.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(ANIM_SUBPAGE_MS)
                .setInterpolator(HYPEROS_CURVE)
                .start();
    }

    private void setupCategoryPickerPage() {
        View btnBack = findViewById(R.id.btn_cat_picker_back);
        btnCatPickerSearch = findViewById(R.id.btn_cat_picker_search);
        layoutCatPickerTitleGroup = findViewById(R.id.layout_cat_picker_title_group);
        tvCatPickerTitle = findViewById(R.id.tv_cat_picker_title);
        tvCatPickerSubtitle = findViewById(R.id.tv_cat_picker_subtitle);
        etCatPickerSearch = findViewById(R.id.et_cat_picker_search);
        rvCatPickerParents = findViewById(R.id.rv_cat_picker_parents);
        rvCatPickerSubs = findViewById(R.id.rv_cat_picker_subs);
        View btnAddParent = findViewById(R.id.btn_add_parent_cat);
        View btnAddSub = findViewById(R.id.btn_add_sub_cat);

        if (btnBack != null) {
            btnBack.setOnClickListener(v -> switchToPage(PAGE_MAIN));
        }

        bindInlineHeaderSearch(
                btnCatPickerSearch,
                etCatPickerSearch,
                () -> setCatSearchOpen(!isCatSearchOpen, true),
                this::refreshCategoryPickerLists
        );

        catParentAdapter = new PickerParentAdapter(parent -> {
            pickerFocusedParent = parent;
            if (etCatPickerSearch != null && !TextUtils.isEmpty(etCatPickerSearch.getText())) {
                etCatPickerSearch.setText("");
            }
            refreshCategoryPickerLists();
        });
        if (rvCatPickerParents != null) {
            rvCatPickerParents.setLayoutManager(new LinearLayoutManager(this));
            rvCatPickerParents.setAdapter(catParentAdapter);
        }

        catSubAdapter = new PickerSubAdapter(item -> {
            selectedCategory = item.parent;
            selectedSubCategory = item.isOther ? "其他" : item.sub;
            if (etCategory != null) {
                etCategory.setVisibility(View.GONE);
            }
            refreshCategorySection(getCurrentCategoryList());
            switchToPage(PAGE_MAIN);
        });
        if (rvCatPickerSubs != null) {
            rvCatPickerSubs.setLayoutManager(new LinearLayoutManager(this));
            rvCatPickerSubs.setAdapter(catSubAdapter);
        }

        if (btnAddParent != null) {
            btnAddParent.setOnClickListener(v -> showAddParentCategoryDialog());
        }
        if (btnAddSub != null) {
            btnAddSub.setOnClickListener(v -> showAddSubCategoryDialog());
        }
    }

    private void openCategoryPickerPage() {
        if (tvCatPickerTitle != null) {
            tvCatPickerTitle.setText(currentType == 1 ? "收入" : "支出");
        }
        if (tvCatPickerSubtitle != null) {
            String noteCtx = etNote != null ? etNote.getText().toString().trim() : "";
            String remarkCtx = etRemark != null ? etRemark.getText().toString().trim() : "";
            String subtitle = !noteCtx.isEmpty() ? noteCtx : (!remarkCtx.isEmpty() ? remarkCtx : "选择一级大类或细分小类");
            tvCatPickerSubtitle.setText(subtitle);
        }
        setCatSearchOpen(false, false);

        List<String> parents = getPickerParents(currentType);
        if (!TextUtils.isEmpty(selectedCategory) && parents.contains(selectedCategory)) {
            pickerFocusedParent = selectedCategory;
        } else {
            pickerFocusedParent = parents.isEmpty() ? "" : parents.get(0);
        }

        refreshCategoryPickerLists();
        if (rvCatPickerParents != null) {
            int idx = parents.indexOf(pickerFocusedParent);
            if (idx >= 0) rvCatPickerParents.scrollToPosition(idx);
        }
        switchToPage(PAGE_CATEGORY_PICKER);
    }

    private void refreshCategoryPickerLists() {
        if (catParentAdapter == null || catSubAdapter == null) return;
        List<String> parents = getPickerParents(currentType);
        if (!parents.contains(pickerFocusedParent)) {
            pickerFocusedParent = parents.isEmpty() ? "" : parents.get(0);
        }
        catParentAdapter.update(parents, pickerFocusedParent);

        String query = etCatPickerSearch != null ? etCatPickerSearch.getText().toString().trim() : "";
        List<SubPickerItem> subItems = new ArrayList<>();
        if (query.isEmpty()) {
            if (!TextUtils.isEmpty(pickerFocusedParent)) {
                List<String> subs = getSubCategoriesForParent(pickerFocusedParent, currentType);
                for (String s : subs) {
                    if (!"其他".equals(s)) {
                        subItems.add(new SubPickerItem(pickerFocusedParent, s, s, false));
                    }
                }
                subItems.add(new SubPickerItem(pickerFocusedParent, "其他", pickerFocusedParent + "其它", true));
            }
        } else {
            String qLower = query.toLowerCase(Locale.ROOT);
            for (String parent : parents) {
                List<String> subs = getSubCategoriesForParent(parent, currentType);
                for (String s : subs) {
                    boolean isOther = "其他".equals(s);
                    String label = isOther ? (parent + "其它") : (parent + " · " + s);
                    if (parent.toLowerCase(Locale.ROOT).contains(qLower)
                            || s.toLowerCase(Locale.ROOT).contains(qLower)
                            || label.toLowerCase(Locale.ROOT).contains(qLower)) {
                        subItems.add(new SubPickerItem(parent, s, label, isOther));
                    }
                }
            }
        }
        catSubAdapter.update(subItems, selectedCategory, selectedSubCategory);
    }

    private void showAddParentCategoryDialog() {
        String typeLabel = currentType == 1 ? "收入" : "支出";
        showTextInputDialog("新增" + typeLabel + "大类", "输入大类名称", name -> {
            if ("自定义".equals(name) || SampleFilter.isExcludedChannelCategory(name)) {
                Toast.makeText(this, "该名称不可作为分类", Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> fullList = currentType == 1
                    ? CategoryManager.getIncomeCategories(this)
                    : CategoryManager.getExpenseCategories(this);
            if (!fullList.contains(name)) {
                int customIdx = fullList.indexOf("自定义");
                if (customIdx >= 0) {
                    fullList.add(customIdx, name);
                } else {
                    fullList.add(name);
                }
                if (currentType == 1) {
                    CategoryManager.saveIncomeCategories(this, fullList);
                } else {
                    CategoryManager.saveExpenseCategories(this, fullList);
                }
                reloadCategories();
            } else {
                Toast.makeText(this, "分类已存在", Toast.LENGTH_SHORT).show();
            }
            pickerFocusedParent = name;
            selectedCategory = name;
            selectedSubCategory = null;
            if (etCategory != null) {
                etCategory.setVisibility(View.GONE);
            }
            if (etCatPickerSearch != null) {
                etCatPickerSearch.setText("");
            }
            refreshCategorySection(getCurrentCategoryList());
            refreshCategoryPickerLists();
            if (rvCatPickerParents != null) {
                int idx = getPickerParents(currentType).indexOf(name);
                if (idx >= 0) rvCatPickerParents.scrollToPosition(idx);
            }
        });
    }

    private void showAddSubCategoryDialog() {
        if (TextUtils.isEmpty(pickerFocusedParent) || "自定义".equals(pickerFocusedParent)) {
            Toast.makeText(this, "请先选择一个一级大类", Toast.LENGTH_SHORT).show();
            return;
        }
        final String targetParent = pickerFocusedParent;
        showTextInputDialog("新增小类 - " + targetParent, "输入小类名称", subName -> {
            if ("其他".equals(subName) || "其它".equals(subName)) {
                Toast.makeText(this, "已内置默认其它分类", Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> subs = CategoryManager.getSubCategories(this, targetParent);
            if (subs == null || subs.isEmpty()) {
                subs = new ArrayList<>(getDefaultSubCategories(targetParent, currentType));
            }
            if (!subs.contains(subName)) {
                int otherIdx = subs.indexOf("其他");
                if (otherIdx >= 0) {
                    subs.add(otherIdx, subName);
                } else {
                    subs.add(subName);
                }
                CategoryManager.saveSubCategories(this, targetParent, subs);
            } else {
                Toast.makeText(this, "小类已存在", Toast.LENGTH_SHORT).show();
            }
            if (etCatPickerSearch != null) {
                etCatPickerSearch.setText("");
            }
            refreshCategorySection(getCurrentCategoryList());
            refreshCategoryPickerLists();
        });
    }

    private void showTextInputDialog(String title, String hint, java.util.function.Consumer<String> onConfirm) {
        MiuixDialogHelper.showTextInputDialog(this, title, hint, "确定", "取消", onConfirm);
    }

    private void setupAssetPickerPage() {
        View btnBack = findViewById(R.id.btn_asset_picker_back);
        btnAssetPickerSearch = findViewById(R.id.btn_asset_picker_search);
        layoutAssetPickerTitleGroup = findViewById(R.id.layout_asset_picker_title_group);
        tvAssetPickerSubtitle = findViewById(R.id.tv_asset_picker_subtitle);
        etAssetPickerSearch = findViewById(R.id.et_asset_picker_search);
        rvAssetPickerList = findViewById(R.id.rv_asset_picker_list);

        if (btnBack != null) {
            btnBack.setOnClickListener(v -> switchToPage(PAGE_MAIN));
        }

        bindInlineHeaderSearch(
                btnAssetPickerSearch,
                etAssetPickerSearch,
                () -> setAssetSearchOpen(!isAssetSearchOpen, true),
                this::refreshAssetPickerList
        );

        assetPickerAdapter = new AssetPickerAdapter(
                sectionType -> {
                    if (sectionType == 0) {
                        assetSectionExpanded = !assetSectionExpanded;
                    } else {
                        liabilitySectionExpanded = !liabilitySectionExpanded;
                    }
                    refreshAssetPickerList();
                },
                account -> {
                    selectedAssetId = account.id;
                    updateAssetValueText();
                    switchToPage(PAGE_MAIN);
                }
        );
        if (rvAssetPickerList != null) {
            rvAssetPickerList.setLayoutManager(new LinearLayoutManager(this));
            rvAssetPickerList.setAdapter(assetPickerAdapter);
        }
    }

    private void openAssetPickerPage() {
        if (tvAssetPickerSubtitle != null) {
            String noteCtx = etNote != null ? etNote.getText().toString().trim() : "";
            tvAssetPickerSubtitle.setText(noteCtx.isEmpty() ? "选择关联资产或负债账户" : noteCtx);
        }
        setAssetSearchOpen(false, false);
        refreshAssetPickerList();
        switchToPage(PAGE_ASSET_PICKER);
    }

    private void bindInlineHeaderSearch(ImageButton toggleBtn,
                                        EditText searchInput,
                                        Runnable onToggle,
                                        Runnable onTextChanged) {
        if (toggleBtn != null && searchInput != null) {
            toggleBtn.setOnClickListener(v -> onToggle.run());
        }
        if (searchInput != null) {
            searchInput.setTag(R.id.tag_miuix_text_styled, true);
            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    onTextChanged.run();
                }
            });
            searchInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                    if (rootView != null) hideIme(rootView);
                    return true;
                }
                return false;
            });
        }
    }

    private void setCatSearchOpen(boolean open, boolean animate) {
        isCatSearchOpen = open;
        applyInlineHeaderSearch(
                open,
                animate,
                layoutCatPickerTitleGroup,
                etCatPickerSearch,
                btnCatPickerSearch,
                "搜索分类",
                () -> isCatSearchOpen
        );
    }

    private void setAssetSearchOpen(boolean open, boolean animate) {
        isAssetSearchOpen = open;
        applyInlineHeaderSearch(
                open,
                animate,
                layoutAssetPickerTitleGroup,
                etAssetPickerSearch,
                btnAssetPickerSearch,
                "搜索账户",
                () -> isAssetSearchOpen
        );
    }

    private void applyInlineHeaderSearch(boolean open,
                                         boolean animate,
                                         View titleGroup,
                                         EditText searchInput,
                                         ImageButton toggleBtn,
                                         String searchContentDesc,
                                         java.util.function.BooleanSupplier isOpenSupplier) {
        if (searchInput == null) return;
        cancelViewAnimation(titleGroup);
        cancelViewAnimation(searchInput);

        if (toggleBtn != null) {
            toggleBtn.setImageResource(open
                    ? android.R.drawable.ic_menu_close_clear_cancel
                    : android.R.drawable.ic_menu_search);
            toggleBtn.setContentDescription(open ? "关闭搜索" : searchContentDesc);
        }

        if (!animate) {
            if (open) {
                if (titleGroup != null) {
                    titleGroup.setVisibility(View.GONE);
                    titleGroup.setAlpha(1f);
                    titleGroup.setTranslationX(0f);
                }
                searchInput.setVisibility(View.VISIBLE);
                searchInput.setAlpha(1f);
                searchInput.setTranslationX(0f);
                showIme(searchInput);
            } else {
                if (!TextUtils.isEmpty(searchInput.getText())) {
                    searchInput.setText("");
                }
                searchInput.clearFocus();
                if (rootView != null) hideIme(rootView);
                searchInput.setVisibility(View.GONE);
                searchInput.setAlpha(1f);
                searchInput.setTranslationX(0f);
                if (titleGroup != null) {
                    titleGroup.setVisibility(View.VISIBLE);
                    titleGroup.setAlpha(1f);
                    titleGroup.setTranslationX(0f);
                }
            }
            return;
        }

        float shift = 16f * getResources().getDisplayMetrics().density;
        if (open) {
            if (titleGroup != null && titleGroup.getVisibility() == View.VISIBLE) {
                titleGroup.animate()
                        .alpha(0f)
                        .translationX(-shift)
                        .setDuration(200)
                        .setInterpolator(HYPEROS_CURVE)
                        .withEndAction(() -> {
                            if (!isFinishing() && !isDestroyed() && isOpenSupplier.getAsBoolean()) {
                                titleGroup.setVisibility(View.GONE);
                                titleGroup.setAlpha(1f);
                                titleGroup.setTranslationX(0f);
                            }
                        })
                        .start();
            }
            if (searchInput.getVisibility() != View.VISIBLE) {
                searchInput.setVisibility(View.VISIBLE);
                searchInput.setAlpha(0f);
                searchInput.setTranslationX(shift);
            }
            searchInput.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(200)
                    .setInterpolator(HYPEROS_CURVE)
                    .withEndAction(null)
                    .start();
            showIme(searchInput);
        } else {
            if (!TextUtils.isEmpty(searchInput.getText())) {
                searchInput.setText("");
            }
            searchInput.clearFocus();
            if (rootView != null) hideIme(rootView);

            if (titleGroup != null) {
                if (titleGroup.getVisibility() != View.VISIBLE) {
                    titleGroup.setVisibility(View.VISIBLE);
                    titleGroup.setAlpha(0f);
                    titleGroup.setTranslationX(-shift);
                }
                titleGroup.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(200)
                        .setInterpolator(HYPEROS_CURVE)
                        .withEndAction(null)
                        .start();
            }
            if (searchInput.getVisibility() == View.VISIBLE) {
                searchInput.animate()
                        .alpha(0f)
                        .translationX(shift)
                        .setDuration(200)
                        .setInterpolator(HYPEROS_CURVE)
                        .withEndAction(() -> {
                            if (!isFinishing() && !isDestroyed() && !isOpenSupplier.getAsBoolean()) {
                                searchInput.setVisibility(View.GONE);
                                searchInput.setAlpha(1f);
                                searchInput.setTranslationX(0f);
                            }
                        })
                        .start();
            }
        }
    }

    private void cancelViewAnimation(View v) {
        if (v != null) {
            v.animate().cancel();
        }
    }

    private void refreshAssetPickerList() {
        if (assetPickerAdapter == null) return;
        String query = etAssetPickerSearch != null ? etAssetPickerSearch.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
        boolean isSearching = !query.isEmpty();

        AssetAccount noAssetItem = null;
        List<AssetAccount> assetGroup = new ArrayList<>();
        List<AssetAccount> liabilityGroup = new ArrayList<>();

        for (AssetAccount a : loadedAssets) {
            if (isSearching) {
                String nameLower = a.name != null ? a.name.toLowerCase(Locale.ROOT) : "";
                if (!nameLower.contains(query)) continue;
            }
            if (a.id == 0) {
                noAssetItem = a;
            } else if (a.type == 1) {
                liabilityGroup.add(a);
            } else {
                assetGroup.add(a);
            }
        }

        List<AssetRowItem> rows = new ArrayList<>();
        if (noAssetItem != null) {
            rows.add(AssetRowItem.account(noAssetItem));
        }
        if (!assetGroup.isEmpty()) {
            boolean expanded = isSearching || assetSectionExpanded;
            rows.add(AssetRowItem.header("资产账户", assetGroup.size(), expanded, 0));
            if (expanded) {
                for (AssetAccount a : assetGroup) {
                    rows.add(AssetRowItem.account(a));
                }
            }
        }
        if (!liabilityGroup.isEmpty()) {
            boolean expanded = isSearching || liabilitySectionExpanded;
            rows.add(AssetRowItem.header("负债账户", liabilityGroup.size(), expanded, 1));
            if (expanded) {
                for (AssetAccount a : liabilityGroup) {
                    rows.add(AssetRowItem.account(a));
                }
            }
        }
        assetPickerAdapter.update(rows, selectedAssetId);
    }

    private void updateNoteChipText() {
        if (chipNoteTime == null || etNote == null) return;
        String noteStr = etNote.getText().toString().trim();
        chipNoteTime.setText(noteStr.isEmpty() ? "补充记录商户明细" : noteStr);
    }

    private void updateTxTimeChipUi() {
        if (chipTxTime == null) return;
        Calendar txCal = Calendar.getInstance();
        txCal.setTimeInMillis(currentTransactionTime);
        Calendar nowCal = Calendar.getInstance();
        boolean sameDay = txCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)
                && txCal.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR);
        String timeStr = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(txCal.getTime());
        String dateStr = sameDay ? "今天 " + timeStr
                : new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(txCal.getTime());
        chipTxTime.setText(dateStr);
    }

    private void updateBudgetChipUi() {
        if (chipExcludeBudget == null) return;
        int accent = ContextCompat.getColor(this, R.color.app_blue);
        int textSec = ContextCompat.getColor(this, R.color.text_secondary);
        int inputBg = ContextCompat.getColor(this, R.color.input_bg);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(999f);
        if (isExcludedFromBudget) {
            bg.setColor(ColorUtils.setAlphaComponent(accent, 42));
            chipExcludeBudget.setText("不计入预算");
            chipExcludeBudget.setTextColor(accent);
        } else {
            bg.setColor(inputBg);
            chipExcludeBudget.setText("计入预算");
            chipExcludeBudget.setTextColor(textSec);
        }
        chipExcludeBudget.setBackground(bg);
    }

    private void updateReimburseChipUi() {
        if (chipReimburse == null) return;
        int accent = ContextCompat.getColor(this, R.color.app_blue);
        int textSec = ContextCompat.getColor(this, R.color.text_secondary);
        int inputBg = ContextCompat.getColor(this, R.color.input_bg);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(999f);
        if (isReimbursable) {
            bg.setColor(ColorUtils.setAlphaComponent(accent, 42));
            chipReimburse.setText("可报销");
            chipReimburse.setTextColor(accent);
        } else {
            bg.setColor(inputBg);
            chipReimburse.setText("非报销");
            chipReimburse.setTextColor(textSec);
        }
        chipReimburse.setBackground(bg);
    }

    private void saveDraftToState() {
        AutoTrackConfirmState state = AutoTrackConfirmState.getInstance();
        if (etAmount != null) state.amountText = etAmount.getText().toString();
        if (etNote != null) state.note = etNote.getText().toString();
        if (etRemark != null) state.remark = etRemark.getText().toString();
        if (etCategory != null) state.customCategory = etCategory.getText().toString();
        if (etTarget != null) state.targetObject = etTarget.getText().toString();
        if (btnCurrency != null && isCurrencyEnabled) {
            state.currencySymbol = btnCurrency.getText().toString();
        }
        state.type = currentType;
        if (config != null && config.isAssetsEnabled()) {
            state.selectedAssetId = selectedAssetId;
        }
        state.category = selectedCategory;
        state.subCategory = selectedSubCategory;
        state.transactionTime = currentTransactionTime;
        state.excludeFromBudget = isExcludedFromBudget;
        state.isReimbursable = isReimbursable;
    }

    private void minimizeToBottomHandle() {
        if (isMinimizing || isFinishing() || isDestroyed()) {
            return;
        }
        isMinimizing = true;
        saveDraftToState();
        minimizedBySelf = true;

        if (rootView != null) {
            hideIme(rootView);
        }

        if (cardContent != null) {
            cardContent.animate().cancel();
            if (viewScrim != null) {
                viewScrim.animate().cancel();
            }
            if (viewTopGradient != null) {
                viewTopGradient.animate().cancel();
            }
            int peekPx = MinimizedAutoTrackHandle.getPeekContentHeightPx(this);
            float targetY = Math.max(0f, cardContent.getHeight() - peekPx);
            float curY = Math.max(0f, cardContent.getTranslationY());
            float remainRatio = targetY > 1f ? Math.max(0f, Math.min(1f, (targetY - curY) / targetY)) : 0f;
            long animMs = Math.round(Math.max(100L, remainRatio * ANIM_COLLAPSE_MS));
            cardContent.animate()
                    .translationY(targetY)
                    .setDuration(animMs)
                    .setInterpolator(HYPEROS_CURVE)
                    .withEndAction(() -> {
                        saveDraftToState();
                        SelectToSpeakService.showMinimizedHandle(getApplicationContext());
                        cardContent.postDelayed(() -> {
                            if (!isFinishing()) {
                                finish();
                                overridePendingTransition(0, 0);
                            }
                        }, 40L);
                    })
                    .start();
            if (viewScrim != null) {
                viewScrim.animate()
                        .alpha(0f)
                        .setDuration(animMs)
                        .setInterpolator(HYPEROS_CURVE)
                        .start();
            }
            if (viewTopGradient != null) {
                viewTopGradient.animate()
                        .alpha(TOP_GRADIENT_MAX_ALPHA)
                        .setDuration(animMs)
                        .setInterpolator(HYPEROS_CURVE)
                        .start();
            }
        } else {
            SelectToSpeakService.showMinimizedHandle(getApplicationContext());
            finish();
            overridePendingTransition(0, 0);
        }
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

    private static class PillAdapter extends RecyclerView.Adapter<PillAdapter.VH> {
        private final List<String> items = new ArrayList<>();
        private final boolean isPrimary;
        private boolean isHorizontal;
        private String selected;
        private final java.util.function.Consumer<String> onClick;

        PillAdapter(boolean isPrimary, boolean isHorizontal, java.util.function.Consumer<String> onClick) {
            this.isPrimary = isPrimary;
            this.isHorizontal = isHorizontal;
            this.onClick = onClick;
        }

        void setHorizontal(boolean horizontal) {
            this.isHorizontal = horizontal;
        }

        void setSelected(String selected) {
            this.selected = selected;
            notifyDataSetChanged();
        }

        void update(List<String> data, String selected) {
            items.clear();
            if (data != null) items.addAll(data);
            this.selected = selected;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            TextView tv = new TextView(ctx);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextSize(isPrimary ? 12.5f : 12.5f);
            float density = ctx.getResources().getDisplayMetrics().density;
            int padH = Math.round(12 * density);
            int padV = Math.round(7 * density);
            tv.setPadding(padH, padV, padH, padV);

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    isHorizontal ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            int m = Math.round(3.5f * density);
            if (isHorizontal) {
                lp.setMargins(0, 0, Math.round(6 * density), 0);
            } else {
                lp.setMargins(m, m, m, m);
            }
            tv.setLayoutParams(lp);
            return new VH(tv);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            String item = items.get(position);
            TextView tv = holder.tv;
            Context ctx = tv.getContext();
            boolean isSelected = item.equals(selected);

            int accent = ContextCompat.getColor(ctx, R.color.app_blue);
            int textPrimary = ContextCompat.getColor(ctx, R.color.text_primary);
            int textSec = ContextCompat.getColor(ctx, R.color.text_secondary);
            int inputBg = ContextCompat.getColor(ctx, R.color.input_bg);
            int divider = ContextCompat.getColor(ctx, R.color.divider_color);
            float density = ctx.getResources().getDisplayMetrics().density;

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(999f);
            if (isPrimary) {
                if (isSelected) {
                    bg.setColor(accent);
                    tv.setTextColor(Color.WHITE);
                    tv.setTypeface(null, android.graphics.Typeface.BOLD);
                } else {
                    bg.setColor(isHorizontal ? Color.TRANSPARENT : inputBg);
                    if (isHorizontal) bg.setStroke(Math.round(1 * density), divider);
                    tv.setTextColor(isHorizontal ? textSec : textPrimary);
                    tv.setTypeface(null, android.graphics.Typeface.NORMAL);
                }
            } else {
                if (isSelected) {
                    bg.setColor(ColorUtils.setAlphaComponent(accent, 46));
                    bg.setStroke(Math.round(1 * density), ColorUtils.setAlphaComponent(accent, 140));
                    tv.setTextColor(accent);
                    tv.setTypeface(null, android.graphics.Typeface.BOLD);
                } else {
                    bg.setColor(inputBg);
                    tv.setTextColor(textPrimary);
                    tv.setTypeface(null, android.graphics.Typeface.NORMAL);
                }
            }
            tv.setBackground(bg);
            tv.setText(item);
            tv.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                onClick.accept(item);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final TextView tv;
            VH(@NonNull TextView tv) {
                super(tv);
                this.tv = tv;
            }
        }
    }

    private static class SubPickerItem {
        final String parent;
        final String sub;
        final String displayLabel;
        final boolean isOther;

        SubPickerItem(String parent, String sub, String displayLabel, boolean isOther) {
            this.parent = parent;
            this.sub = sub;
            this.displayLabel = displayLabel;
            this.isOther = isOther;
        }
    }

    private static class PickerParentAdapter extends RecyclerView.Adapter<PickerParentAdapter.VH> {
        private final List<String> items = new ArrayList<>();
        private String focusedParent = "";
        private final java.util.function.Consumer<String> onClick;

        PickerParentAdapter(java.util.function.Consumer<String> onClick) {
            this.onClick = onClick;
        }

        void update(List<String> data, String focusedParent) {
            items.clear();
            if (data != null) items.addAll(data);
            this.focusedParent = focusedParent != null ? focusedParent : "";
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.round(44 * density)));

            View bar = new View(ctx);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    Math.round(3 * density),
                    Math.round(20 * density));
            bar.setLayoutParams(barLp);
            row.addView(bar);

            TextView tv = new TextView(ctx);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextSize(13.5f);
            tv.setPadding(Math.round(6 * density), 0, Math.round(8 * density), 0);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tv.setLayoutParams(tvLp);
            row.addView(tv);

            return new VH(row, bar, tv);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            String item = items.get(position);
            Context ctx = holder.itemView.getContext();
            boolean selected = item.equals(focusedParent);

            int accent = ContextCompat.getColor(ctx, R.color.app_blue);
            int textPrimary = ContextCompat.getColor(ctx, R.color.text_primary);
            float density = ctx.getResources().getDisplayMetrics().density;

            if (selected) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(ColorUtils.setAlphaComponent(accent, 22));
                holder.itemView.setBackground(bg);

                GradientDrawable barBg = new GradientDrawable();
                barBg.setColor(accent);
                barBg.setCornerRadius(2 * density);
                holder.bar.setBackground(barBg);
                holder.bar.setVisibility(View.VISIBLE);

                holder.tv.setTextColor(accent);
                holder.tv.setTypeface(null, Typeface.BOLD);
            } else {
                holder.itemView.setBackgroundColor(Color.TRANSPARENT);
                holder.bar.setVisibility(View.INVISIBLE);
                holder.tv.setTextColor(textPrimary);
                holder.tv.setTypeface(null, Typeface.NORMAL);
            }
            holder.tv.setText(item);
            holder.itemView.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                onClick.accept(item);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final View bar;
            final TextView tv;

            VH(@NonNull View itemView, View bar, TextView tv) {
                super(itemView);
                this.bar = bar;
                this.tv = tv;
            }
        }
    }

    private static class PickerSubAdapter extends RecyclerView.Adapter<PickerSubAdapter.VH> {
        private final List<SubPickerItem> items = new ArrayList<>();
        private String selectedParent = "";
        private String selectedSub = null;
        private final java.util.function.Consumer<SubPickerItem> onClick;

        PickerSubAdapter(java.util.function.Consumer<SubPickerItem> onClick) {
            this.onClick = onClick;
        }

        void update(List<SubPickerItem> data, String selectedParent, String selectedSub) {
            items.clear();
            if (data != null) items.addAll(data);
            this.selectedParent = selectedParent != null ? selectedParent : "";
            this.selectedSub = selectedSub;
            notifyDataSetChanged();
        }

        private boolean isItemSelected(SubPickerItem item) {
            if (!item.parent.equals(selectedParent)) return false;
            if (item.isOther) {
                return "其他".equals(selectedSub) || TextUtils.isEmpty(selectedSub);
            }
            return item.sub.equals(selectedSub);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padH = Math.round(10 * density);
            int padV = Math.round(9 * density);
            row.setPadding(padH, padV, padH, padV);
            RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = Math.round(4 * density);
            row.setLayoutParams(rowLp);

            FrameLayout badge = new FrameLayout(ctx);
            int badgeSize = Math.round(32 * density);
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(badgeSize, badgeSize);
            badge.setLayoutParams(badgeLp);

            ImageView icon = new ImageView(ctx);
            int iconSize = Math.round(16 * density);
            FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER);
            icon.setLayoutParams(iconLp);
            icon.setImageResource(R.drawable.ic_stats_sections);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            badge.addView(icon);
            row.addView(badge);

            TextView tvTitle = new TextView(ctx);
            tvTitle.setSingleLine(true);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);
            tvTitle.setTextSize(14f);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tvLp.setMarginStart(Math.round(10 * density));
            tvTitle.setLayoutParams(tvLp);
            row.addView(tvTitle);

            TextView tvCheck = new TextView(ctx);
            tvCheck.setText("✓");
            tvCheck.setTextSize(14f);
            tvCheck.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            checkLp.setMarginStart(Math.round(8 * density));
            tvCheck.setLayoutParams(checkLp);
            row.addView(tvCheck);

            return new VH(row, badge, icon, tvTitle, tvCheck);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            SubPickerItem item = items.get(position);
            Context ctx = holder.itemView.getContext();
            boolean selected = isItemSelected(item);

            int accent = ContextCompat.getColor(ctx, R.color.app_blue);
            int textPrimary = ContextCompat.getColor(ctx, R.color.text_primary);
            int textSec = ContextCompat.getColor(ctx, R.color.text_secondary);
            float density = ctx.getResources().getDisplayMetrics().density;

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(ColorUtils.setAlphaComponent(accent, selected ? 44 : 26));
            holder.badge.setBackground(badgeBg);
            holder.icon.setColorFilter(accent);
            holder.icon.setAlpha(item.isOther ? 0.65f : 1.0f);

            if (selected) {
                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(12 * density);
                rowBg.setColor(ColorUtils.setAlphaComponent(accent, 22));
                holder.itemView.setBackground(rowBg);
                holder.tvTitle.setTextColor(accent);
                holder.tvTitle.setTypeface(null, Typeface.BOLD);
                holder.tvCheck.setTextColor(accent);
                holder.tvCheck.setVisibility(View.VISIBLE);
            } else {
                holder.itemView.setBackgroundColor(Color.TRANSPARENT);
                holder.tvTitle.setTextColor(item.isOther ? textSec : textPrimary);
                holder.tvTitle.setTypeface(null, Typeface.NORMAL);
                holder.tvCheck.setVisibility(View.GONE);
            }

            holder.tvTitle.setText(item.displayLabel);
            holder.itemView.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                onClick.accept(item);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final FrameLayout badge;
            final ImageView icon;
            final TextView tvTitle;
            final TextView tvCheck;

            VH(@NonNull View itemView, FrameLayout badge, ImageView icon, TextView tvTitle, TextView tvCheck) {
                super(itemView);
                this.badge = badge;
                this.icon = icon;
                this.tvTitle = tvTitle;
                this.tvCheck = tvCheck;
            }
        }
    }

    private static class AssetRowItem {
        final boolean isHeader;
        final String sectionTitle;
        final int sectionCount;
        final boolean expanded;
        final int sectionType;
        final AssetAccount account;

        private AssetRowItem(boolean isHeader, String sectionTitle, int sectionCount,
                             boolean expanded, int sectionType, AssetAccount account) {
            this.isHeader = isHeader;
            this.sectionTitle = sectionTitle;
            this.sectionCount = sectionCount;
            this.expanded = expanded;
            this.sectionType = sectionType;
            this.account = account;
        }

        static AssetRowItem header(String title, int count, boolean expanded, int sectionType) {
            return new AssetRowItem(true, title, count, expanded, sectionType, null);
        }

        static AssetRowItem account(AssetAccount account) {
            return new AssetRowItem(false, null, 0, false, -1, account);
        }
    }

    private static class AssetPickerAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int VIEW_TYPE_HEADER = 0;
        private static final int VIEW_TYPE_ACCOUNT = 1;

        private final List<AssetRowItem> items = new ArrayList<>();
        private int selectedAssetId = 0;
        private final java.util.function.IntConsumer onHeaderToggle;
        private final java.util.function.Consumer<AssetAccount> onAccountClick;

        AssetPickerAdapter(java.util.function.IntConsumer onHeaderToggle,
                           java.util.function.Consumer<AssetAccount> onAccountClick) {
            this.onHeaderToggle = onHeaderToggle;
            this.onAccountClick = onAccountClick;
        }

        void update(List<AssetRowItem> data, int selectedAssetId) {
            items.clear();
            if (data != null) items.addAll(data);
            this.selectedAssetId = selectedAssetId;
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).isHeader ? VIEW_TYPE_HEADER : VIEW_TYPE_ACCOUNT;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            float density = ctx.getResources().getDisplayMetrics().density;

            if (viewType == VIEW_TYPE_HEADER) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int padH = Math.round(8 * density);
                int padV = Math.round(9 * density);
                row.setPadding(padH, padV, padH, Math.round(6 * density));
                RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.topMargin = Math.round(4 * density);
                row.setLayoutParams(rowLp);

                TextView tvTitle = new TextView(ctx);
                tvTitle.setTextSize(12.5f);
                tvTitle.setTypeface(null, Typeface.BOLD);
                LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tvTitle.setLayoutParams(titleLp);
                row.addView(tvTitle);

                TextView tvChevron = new TextView(ctx);
                tvChevron.setTextSize(13f);
                tvChevron.setPadding(Math.round(6 * density), 0, Math.round(2 * density), 0);
                row.addView(tvChevron);

                return new HeaderVH(row, tvTitle, tvChevron);
            }

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padH = Math.round(10 * density);
            int padV = Math.round(10 * density);
            row.setPadding(padH, padV, padH, padV);
            RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = Math.round(4 * density);
            row.setLayoutParams(rowLp);

            FrameLayout iconSlot = new FrameLayout(ctx);
            int slotSize = Math.round(32 * density);
            iconSlot.setLayoutParams(new LinearLayout.LayoutParams(slotSize, slotSize));

            ImageView ivIcon = new ImageView(ctx);
            int iconSize = Math.round(18 * density);
            ivIcon.setLayoutParams(new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER));
            ivIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconSlot.addView(ivIcon);
            row.addView(iconSlot);

            TextView tvName = new TextView(ctx);
            tvName.setSingleLine(true);
            tvName.setEllipsize(TextUtils.TruncateAt.END);
            tvName.setTextSize(14f);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.setMarginStart(Math.round(10 * density));
            tvName.setLayoutParams(nameLp);
            row.addView(tvName);

            TextView tvBalance = new TextView(ctx);
            tvBalance.setSingleLine(true);
            tvBalance.setTextSize(13f);
            LinearLayout.LayoutParams balLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            balLp.setMarginStart(Math.round(8 * density));
            tvBalance.setLayoutParams(balLp);
            row.addView(tvBalance);

            TextView tvCheck = new TextView(ctx);
            tvCheck.setText("✓");
            tvCheck.setTextSize(14f);
            tvCheck.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams checkLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            checkLp.setMarginStart(Math.round(8 * density));
            tvCheck.setLayoutParams(checkLp);
            row.addView(tvCheck);

            return new AccountVH(row, iconSlot, ivIcon, tvName, tvBalance, tvCheck);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            AssetRowItem item = items.get(position);
            Context ctx = holder.itemView.getContext();
            int accent = ContextCompat.getColor(ctx, R.color.app_blue);
            int textPrimary = ContextCompat.getColor(ctx, R.color.text_primary);
            int textSec = ContextCompat.getColor(ctx, R.color.text_secondary);
            float density = ctx.getResources().getDisplayMetrics().density;

            if (holder instanceof HeaderVH) {
                HeaderVH vh = (HeaderVH) holder;
                vh.tvTitle.setTextColor(textSec);
                vh.tvTitle.setText(item.sectionTitle + " (" + item.sectionCount + ")");
                vh.tvChevron.setTextColor(textSec);
                vh.tvChevron.setText(item.expanded ? "▾" : "▸");
                vh.itemView.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    onHeaderToggle.accept(item.sectionType);
                });
                return;
            }

            AccountVH vh = (AccountVH) holder;
            AssetAccount a = item.account;
            boolean selected = (a.id == selectedAssetId);

            GradientDrawable slotBg = new GradientDrawable();
            slotBg.setShape(GradientDrawable.OVAL);
            slotBg.setColor(ColorUtils.setAlphaComponent(accent, selected ? 44 : 24));
            vh.iconSlot.setBackground(slotBg);

            if (a.id > 0 && AssetIconHelper.hasSvgIcon(a.svgIcon)
                    && AssetIconHelper.bindSvgIcon(vh.ivIcon, a.svgIcon)) {
                vh.ivIcon.clearColorFilter();
                vh.ivIcon.setAlpha(1.0f);
            } else {
                vh.ivIcon.setLayerType(View.LAYER_TYPE_NONE, null);
                vh.ivIcon.setImageResource(R.drawable.ic_account_card);
                vh.ivIcon.setColorFilter(accent);
                vh.ivIcon.setAlpha(a.id == 0 ? 0.5f : 1.0f);
                vh.ivIcon.setVisibility(View.VISIBLE);
            }

            if (selected) {
                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(12 * density);
                rowBg.setColor(ColorUtils.setAlphaComponent(accent, 22));
                vh.itemView.setBackground(rowBg);
                vh.tvName.setTextColor(accent);
                vh.tvName.setTypeface(null, Typeface.BOLD);
                vh.tvCheck.setTextColor(accent);
                vh.tvCheck.setVisibility(View.VISIBLE);
            } else {
                vh.itemView.setBackgroundColor(Color.TRANSPARENT);
                vh.tvName.setTextColor(textPrimary);
                vh.tvName.setTypeface(null, Typeface.NORMAL);
                vh.tvCheck.setVisibility(View.GONE);
            }

            vh.tvName.setText(a.name);
            if (a.id == 0) {
                vh.tvBalance.setVisibility(View.GONE);
            } else {
                String symbol = !TextUtils.isEmpty(a.currencySymbol) ? a.currencySymbol : "¥";
                vh.tvBalance.setText(String.format(Locale.getDefault(), "%s%.2f", symbol, a.amount));
                vh.tvBalance.setTextColor(selected ? accent : textSec);
                vh.tvBalance.setVisibility(View.VISIBLE);
            }

            vh.itemView.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                onAccountClick.accept(a);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class HeaderVH extends RecyclerView.ViewHolder {
            final TextView tvTitle;
            final TextView tvChevron;

            HeaderVH(@NonNull View itemView, TextView tvTitle, TextView tvChevron) {
                super(itemView);
                this.tvTitle = tvTitle;
                this.tvChevron = tvChevron;
            }
        }

        static class AccountVH extends RecyclerView.ViewHolder {
            final FrameLayout iconSlot;
            final ImageView ivIcon;
            final TextView tvName;
            final TextView tvBalance;
            final TextView tvCheck;

            AccountVH(@NonNull View itemView, FrameLayout iconSlot, ImageView ivIcon,
                      TextView tvName, TextView tvBalance, TextView tvCheck) {
                super(itemView);
                this.iconSlot = iconSlot;
                this.ivIcon = ivIcon;
                this.tvName = tvName;
                this.tvBalance = tvBalance;
                this.tvCheck = tvCheck;
            }
        }
    }
}
