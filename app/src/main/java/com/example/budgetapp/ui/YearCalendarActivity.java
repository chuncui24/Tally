package com.example.budgetapp.ui;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.example.budgetapp.miuix.MiuixOs4SystemBars;
import com.example.budgetapp.miuix.MiuixYearCalendarEntry;

import java.time.LocalDate;

public class YearCalendarActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        MiuixOs4SystemBars.apply(this);

        int anchorYear = getIntent().getIntExtra("year", LocalDate.now().getYear());
        MiuixYearCalendarEntry.attach(this, anchorYear, (year, month) -> {
            Intent resultIntent = new Intent();
            resultIntent.putExtra("year", year);
            resultIntent.putExtra("month", month);
            setResult(RESULT_OK, resultIntent);
            finish();
        });
    }
}
