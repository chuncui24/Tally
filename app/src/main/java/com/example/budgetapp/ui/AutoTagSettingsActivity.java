package com.example.budgetapp.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.budgetapp.R;
import com.example.budgetapp.util.autotrack.AutoTagStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 自动记账分类规则（AutoTag）管理页。
 *
 * <p>规则模型依据：附件4 base4_report.md B4-0f，{@code AutoTag} 的
 * {@code remarkKey}（关键词）+ {@code minNum}/{@code maxNum}（金额区间）→ 分类。</p>
 *
 * <p>报告未给出内置默认规则，因此本页只负责让用户自行增删改，不预置任何规则。</p>
 */
public class AutoTagSettingsActivity extends AppCompatActivity {

    private final List<AutoTagStore.Rule> rules = new ArrayList<>();
    private RuleAdapter adapter;
    private TextView emptyView;
    private boolean attachedMiuixMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this)) {
            attachedMiuixMode = true;
            com.example.budgetapp.miuix.MiuixAutoTagSettingsEntry.attach(this);
            return;
        }
        attachedMiuixMode = false;

        setContentView(R.layout.activity_auto_tag_settings);

        View rootView = findViewById(R.id.auto_tag_root);
        final int pl = rootView.getPaddingLeft();
        final int pt = rootView.getPaddingTop();
        final int pr = rootView.getPaddingRight();
        final int pb = rootView.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(pl + bars.left, pt + bars.top, pr + bars.right, pb + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        emptyView = findViewById(R.id.tv_auto_tag_empty);
        RecyclerView recycler = findViewById(R.id.recycler_auto_tag);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new RuleAdapter();
        recycler.setAdapter(adapter);

        findViewById(R.id.btn_auto_tag_add).setOnClickListener(v -> showEditDialog(null));
        findViewById(R.id.btn_auto_tag_back).setOnClickListener(v -> finish());

        loadRules();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (com.example.budgetapp.util.ThemeConfig.isMiuixMode(this) != attachedMiuixMode) {
            recreate();
            return;
        }
        if (attachedMiuixMode) return;
        loadRules();
    }

    private void loadRules() {
        rules.clear();
        rules.addAll(AutoTagStore.getRules(this));
        adapter.notifyDataSetChanged();
        emptyView.setVisibility(rules.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /**
     * 新增/编辑规则对话框。
     *
     * @param old 为 null 表示新增
     */
    private void showEditDialog(AutoTagStore.Rule old) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_auto_tag, null);
        EditText etKeyword = view.findViewById(R.id.et_tag_keyword);
        EditText etMin = view.findViewById(R.id.et_tag_min);
        EditText etMax = view.findViewById(R.id.et_tag_max);
        EditText etCategory = view.findViewById(R.id.et_tag_category);

        if (old != null) {
            etKeyword.setText(old.remarkKey);
            etMin.setText(String.format(Locale.CHINA, "%.2f", old.minNum));
            if (old.maxNum < Double.MAX_VALUE / 2) {
                etMax.setText(String.format(Locale.CHINA, "%.2f", old.maxNum));
            }
            etCategory.setText(old.category);
        }

        new AlertDialog.Builder(this)
                .setTitle(old == null ? "新增分类规则" : "编辑分类规则")
                .setView(view)
                .setPositiveButton("保存", (d, w) -> {
                    String keyword = etKeyword.getText().toString().trim();
                    String category = etCategory.getText().toString().trim();
                    if (keyword.isEmpty()) {
                        Toast.makeText(this, "关键词不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (category.isEmpty()) {
                        Toast.makeText(this, "分类不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AutoTagStore.Rule rule = new AutoTagStore.Rule();
                    rule.remarkKey = keyword;
                    rule.category = category;
                    rule.minNum = parseDouble(etMin.getText().toString(), 0d);
                    rule.maxNum = parseDouble(etMax.getText().toString(), Double.MAX_VALUE);

                    List<AutoTagStore.Rule> current = AutoTagStore.getRules(this);
                    if (old != null) {
                        for (int i = 0; i < current.size(); i++) {
                            AutoTagStore.Rule r = current.get(i);
                            if (r.remarkKey.equals(old.remarkKey)
                                    && r.category.equals(old.category)
                                    && Math.abs(r.minNum - old.minNum) < 1e-6) {
                                current.set(i, rule);
                                break;
                            }
                        }
                    } else {
                        current.add(rule);
                    }
                    AutoTagStore.saveRules(this, current);
                    loadRules();
                    Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private double parseDouble(String s, double def) {
        if (s == null || s.trim().isEmpty()) return def;
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** 规则列表适配器。 */
    private final class RuleAdapter extends RecyclerView.Adapter<RuleAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_auto_tag_rule, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            AutoTagStore.Rule r = rules.get(position);
            holder.tvKeyword.setText(r.remarkKey);
            String range;
            if (r.maxNum >= Double.MAX_VALUE / 2) {
                range = String.format(Locale.CHINA, "≥ %.2f 元", r.minNum);
            } else {
                range = String.format(Locale.CHINA, "%.2f ~ %.2f 元", r.minNum, r.maxNum);
            }
            holder.tvRange.setText(range);
            holder.tvCategory.setText("→ " + r.category);
            holder.itemView.setOnClickListener(v -> showEditDialog(r));
            holder.btnDelete.setOnClickListener(v -> {
                List<AutoTagStore.Rule> current = AutoTagStore.getRules(
                        AutoTagSettingsActivity.this);
                for (int i = 0; i < current.size(); i++) {
                    AutoTagStore.Rule c = current.get(i);
                    if (c.remarkKey.equals(r.remarkKey)
                            && c.category.equals(r.category)
                            && Math.abs(c.minNum - r.minNum) < 1e-6) {
                        current.remove(i);
                        break;
                    }
                }
                AutoTagStore.saveRules(AutoTagSettingsActivity.this, current);
                loadRules();
                Toast.makeText(AutoTagSettingsActivity.this, "已删除", Toast.LENGTH_SHORT).show();
            });
        }

        @Override
        public int getItemCount() {
            return rules.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final TextView tvKeyword;
            final TextView tvRange;
            final TextView tvCategory;
            final View btnDelete;

            VH(@NonNull View itemView) {
                super(itemView);
                tvKeyword = itemView.findViewById(R.id.tv_tag_item_keyword);
                tvRange = itemView.findViewById(R.id.tv_tag_item_range);
                tvCategory = itemView.findViewById(R.id.tv_tag_item_category);
                btnDelete = itemView.findViewById(R.id.btn_tag_item_delete);
            }
        }
    }
}
