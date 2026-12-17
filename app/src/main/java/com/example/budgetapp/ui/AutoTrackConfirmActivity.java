package com.example.budgetapp.ui;

import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.budgetapp.miuix.MiuixAutoTrackConfirmEntry;
import com.example.budgetapp.miuix.MiuixAutoTrackController;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

/**
 * 透明弹窗 Activity：承载 MIUIX OS4 风格的底部 BottomSheet 自动记账确认卡片。
 * 使用 Activity 承接系统返回手势，确保输入法弹出时第一次返回先收起输入法，
 * 输入法收起后再次返回才最小化到屏幕边缘小把手。
 */
public class AutoTrackConfirmActivity extends AppCompatActivity {

    public static final String EXTRA_FROM_PEEK = "extra_from_peek";

    private final MiuixAutoTrackController controller = new MiuixAutoTrackController();
    private boolean minimizedBySelf = false;
    private boolean dismissedBySelf = false;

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
        SelectToSpeakService.setConfirmActivityVisible(true);

        MiuixAutoTrackConfirmEntry.attach(
                this,
                fromPeek,
                controller,
                () -> {
                    minimizedBySelf = true;
                    SelectToSpeakService.showMinimizedHandle(this);
                    finish();
                    overridePendingTransition(0, 0);
                },
                () -> {
                    dismissedBySelf = true;
                    finish();
                    overridePendingTransition(0, 0);
                }
        );

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                View decor = getWindow() != null ? getWindow().getDecorView() : null;
                WindowInsetsCompat insets = decor != null ? ViewCompat.getRootWindowInsets(decor) : null;
                if (insets != null && insets.isVisible(WindowInsetsCompat.Type.ime())) {
                    if (decor != null) {
                        androidx.core.view.WindowInsetsControllerCompat ic =
                                androidx.core.view.WindowCompat.getInsetsController(getWindow(), decor);
                        if (ic != null) {
                            ic.hide(WindowInsetsCompat.Type.ime());
                            return;
                        }
                    }
                }
                controller.handleBack();
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        SelectToSpeakService.setConfirmActivityVisible(false);
        if (!minimizedBySelf && !dismissedBySelf && AutoTrackConfirmState.getInstance().active) {
            SelectToSpeakService.showMinimizedHandle(this);
        }
    }
}
