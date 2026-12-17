package com.example.budgetapp.ui;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.budgetapp.miuix.MiuixImageViewerEntry;

/**
 * 全屏查看图片的 Activity。
 * 支持静态 Bitmap 引用（AI 聊天）以及 image_uri Extra（明细/记账照片）。
 */
public class ImageViewerActivity extends AppCompatActivity {

    private static Bitmap pendingBitmap;

    public static void setPendingBitmap(Bitmap bitmap) {
        pendingBitmap = bitmap;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(false);
            controller.setAppearanceLightNavigationBars(false);
        }

        String imageUri = getIntent().getStringExtra("image_uri");
        MiuixImageViewerEntry.attach(this, pendingBitmap, imageUri, this::finish);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 不要在这里回收 bitmap，因为聊天列表可能还在引用它
        pendingBitmap = null;
    }
}
