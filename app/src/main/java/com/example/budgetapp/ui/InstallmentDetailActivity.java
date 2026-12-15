package com.example.budgetapp.ui;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.budgetapp.miuix.MiuixInstallmentDetailEntry;
import com.example.budgetapp.miuix.MiuixOs4SystemBars;
import com.example.budgetapp.viewmodel.FinanceViewModel;

public class InstallmentDetailActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        MiuixOs4SystemBars.apply(this);

        int accountId = getIntent().getIntExtra("account_id", -1);
        if (accountId == -1) {
            Toast.makeText(this, "无效的分期账户", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        FinanceViewModel viewModel = new ViewModelProvider(this).get(FinanceViewModel.class);
        MiuixInstallmentDetailEntry.attach(this, viewModel, accountId);
    }
}
