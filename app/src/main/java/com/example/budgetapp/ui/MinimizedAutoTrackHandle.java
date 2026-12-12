package com.example.budgetapp.ui;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.budgetapp.R;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 自动记账最小化后的底部全宽 Peek 悬浮条：
 * - 与 AutoTrackConfirmActivity 的 BottomSheet 保持一致的圆角卡片外观与导航栏 Inset 适配；
 * - 支持轻触或上滑手势无缝展开确认弹窗；
 * - 内置“×”关闭按钮，一键关闭并清理当前记账草稿。
 */
public final class MinimizedAutoTrackHandle {

    private static final String TAG = "MinimizedAutoTrack";
    private static final int PEEK_CONTENT_HEIGHT_DP = 56;

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final AtomicInteger showGeneration = new AtomicInteger(0);
    private static WindowManager activeWm;
    private static View activeView;
    private static boolean expanding = false;

    private MinimizedAutoTrackHandle() {
    }

    public static boolean isShowing() {
        return activeView != null;
    }

    public static int getPeekContentHeightPx(Context context) {
        if (context == null) return 0;
        return dp(context, PEEK_CONTENT_HEIGHT_DP);
    }

    public static void show(Context context, String amountDisplay, Runnable onExpand, Runnable onClose) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();
        final int token = showGeneration.incrementAndGet();
        mainHandler.post(() -> {
            try {
                if (token != showGeneration.get()) return;
                dismissImmediate();
                if (!Settings.canDrawOverlays(appContext)) return;

                WindowManager wm = (WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) return;

                ContextThemeWrapper themeContext = new ContextThemeWrapper(appContext, R.style.Theme_BudgetApp);
                int bottomInset = readBottomInset(wm);

                LinearLayout root = new LinearLayout(themeContext);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setBackgroundResource(R.drawable.bg_bottom_sheet_confirm);
                root.setClickable(true);
                root.setFocusable(false);

                final int padH = dp(themeContext, 18);
                final int padTop = dp(themeContext, 8);
                final int padBottomBase = dp(themeContext, 10);
                root.setPadding(padH, padTop, padH, bottomInset + padBottomBase);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    root.setOnApplyWindowInsetsListener((v, insets) -> {
                        int navBottom = insets.getInsets(
                                WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout()).bottom;
                        v.setPadding(padH, padTop, padH, navBottom + padBottomBase);
                        return insets;
                    });
                }

                View dragPill = new View(themeContext);
                dragPill.setBackgroundResource(R.drawable.bg_drag_pill_white);
                LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                        dp(themeContext, 40), dp(themeContext, 4));
                pillLp.gravity = Gravity.CENTER_HORIZONTAL;
                pillLp.bottomMargin = dp(themeContext, 8);
                root.addView(dragPill, pillLp);

                LinearLayout row = new LinearLayout(themeContext);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(themeContext, 28));

                TextView tvAmount = new TextView(themeContext);
                tvAmount.setText(!TextUtils.isEmpty(amountDisplay) ? amountDisplay : "记一笔");
                tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                tvAmount.setTypeface(null, Typeface.BOLD);
                tvAmount.setTextColor(ContextCompat.getColor(themeContext, R.color.text_primary));
                tvAmount.setSingleLine(true);
                tvAmount.setEllipsize(TextUtils.TruncateAt.END);
                tvAmount.setPaddingRelative(0, 0, dp(themeContext, 8), 0);
                row.addView(tvAmount, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvHint = new TextView(themeContext);
                tvHint.setText("上滑或轻触展开");
                tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tvHint.setTextColor(ContextCompat.getColor(themeContext, R.color.text_secondary));
                tvHint.setSingleLine(true);
                tvHint.setPaddingRelative(0, 0, dp(themeContext, 10), 0);
                row.addView(tvHint, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView btnClose = new TextView(themeContext);
                btnClose.setText("×");
                btnClose.setGravity(Gravity.CENTER);
                btnClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                btnClose.setTextColor(ContextCompat.getColor(themeContext, R.color.text_secondary));
                btnClose.setIncludeFontPadding(false);
                btnClose.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    dismissImmediate();
                    if (onClose != null) {
                        onClose.run();
                    }
                });
                row.addView(btnClose, new LinearLayout.LayoutParams(
                        dp(themeContext, 28), dp(themeContext, 28)));

                root.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                final int touchSlop = ViewConfiguration.get(themeContext).getScaledTouchSlop();
                final int maxDragUpPx = dp(themeContext, 48);
                final int expandThresholdPx = dp(themeContext, 18);
                root.setOnTouchListener(new View.OnTouchListener() {
                    private float downRawX;
                    private float downRawY;
                    private float maxMoveDist;

                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                if (expanding) return true;
                                v.animate().cancel();
                                downRawX = event.getRawX();
                                downRawY = event.getRawY();
                                maxMoveDist = 0f;
                                return true;

                            case MotionEvent.ACTION_MOVE:
                                if (expanding) return true;
                                float dx = event.getRawX() - downRawX;
                                float dy = event.getRawY() - downRawY;
                                float dist = (float) Math.hypot(dx, dy);
                                if (dist > maxMoveDist) {
                                    maxMoveDist = dist;
                                }
                                if (dy < 0f) {
                                    v.setPivotY(v.getHeight());
                                    float ratio = Math.min(-dy, maxDragUpPx) / (float) Math.max(1, expandThresholdPx);
                                    v.setScaleY(1f + ratio * 0.16f);
                                    if (dy < -expandThresholdPx && onExpand != null) {
                                        expanding = true;
                                        v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                                        onExpand.run();
                                    }
                                } else {
                                    v.setPivotY(v.getHeight());
                                    v.setScaleY(1f);
                                }
                                return true;

                            case MotionEvent.ACTION_UP:
                                if (expanding) return true;
                                if (maxMoveDist < touchSlop && onExpand != null) {
                                    expanding = true;
                                    v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                                    onExpand.run();
                                } else {
                                    resetStretch(v);
                                }
                                return true;

                            case MotionEvent.ACTION_CANCEL:
                                if (!expanding) {
                                    resetStretch(v);
                                }
                                return true;

                            default:
                                return false;
                        }
                    }
                });

                WindowManager.LayoutParams params = new WindowManager.LayoutParams();
                params.type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;
                params.format = PixelFormat.TRANSLUCENT;
                params.width = WindowManager.LayoutParams.MATCH_PARENT;
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                params.gravity = Gravity.BOTTOM | Gravity.START;
                params.x = 0;
                params.y = 0;
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    params.setFitInsetsTypes(0);
                }

                wm.addView(root, params);
                activeWm = wm;
                activeView = root;
            } catch (Exception e) {
                Log.e(TAG, "Show minimized handle failed", e);
            }
        });
    }

    public static void dismiss() {
        showGeneration.incrementAndGet();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissImmediate();
        } else {
            mainHandler.post(MinimizedAutoTrackHandle::dismissImmediate);
        }
    }

    private static void dismissImmediate() {
        expanding = false;
        if (activeWm != null && activeView != null) {
            activeView.animate().cancel();
            activeView.setScaleY(1f);
            try {
                activeWm.removeView(activeView);
            } catch (Exception ignored) {
            }
        }
        activeWm = null;
        activeView = null;
    }

    private static void resetStretch(View view) {
        view.setPivotY(view.getHeight());
        view.animate()
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f))
                .start();
    }

    private static int readBottomInset(WindowManager wm) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = wm.getCurrentWindowMetrics();
            android.graphics.Insets insets = metrics.getWindowInsets().getInsets(
                    WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
            return insets.bottom;
        }
        return 0;
    }

    private static int dp(Context context, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }
}
