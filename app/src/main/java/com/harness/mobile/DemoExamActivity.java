package com.harness.mobile;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

public class DemoExamActivity extends Activity {
    private static class Q {
        int num;
        String type;
        String stem;
        String[] options;
        Q(int num, String type, String stem, String[] options) {
            this.num = num;
            this.type = type;
            this.stem = stem;
            this.options = options;
        }
    }

    private final Q[] questions = new Q[]{
            new Q(1, "单选题", "1. (单选题, 5.0 分) 1 + 1 = ？", new String[]{"A. 4", "B. 2", "C. 1", "D. 3"}),
            new Q(2, "多选题", "2. (多选题, 5.0 分) 以下哪些是质数？", new String[]{"A. 2", "B. 3", "C. 4", "D. 5"}),
            new Q(3, "简答题", "3. (简答题, 5.0 分) 简述 TCP 三次握手的过程。", null),
            new Q(4, "单选题", "4. (单选题, 5.0 分) 下列哪个是 HTTP 的默认端口？", new String[]{"A. 21", "B. 22", "C. 80", "D. 443"}),
            new Q(5, "简答题", "5. (简答题, 5.0 分) 简述 P、NP、NP 完全（NPC）和 NP 难（NP-hard）之间的区别与联系。", null)
    };

    private void setupSystemBars() {
        try {
            Window w = getWindow();
            w.setStatusBarColor(getColor(R.color.bg));
            w.setNavigationBarColor(getColor(R.color.bg));
            View decor = w.getDecorView();
            decor.setBackgroundColor(getColor(R.color.bg));
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            WindowInsetsController wic = w.getInsetsController();
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (wic != null) wic.setSystemBarsAppearance(mask, mask);
            View content = findViewById(android.R.id.content);
            if (content != null) {
                content.setOnApplyWindowInsetsListener((v, insets) -> {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                    v.setPadding(0, bars.top, 0, bars.bottom);
                    return insets;
                });
                content.requestApplyInsets();
            }
        } catch (Throwable ignored) {
        }
    }

    private int index = 0;
    private TextView tvHeader, tvStem, tvAnswered;
    private LinearLayout optionsBox;
    private EditText essay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(62), dp(24));

        TextView title = new TextView(this);
        title.setText("示例考试 · AnswerFlow");
        title.setTextSize(20);
        title.setTextColor(getColor(R.color.brand));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        tvHeader = new TextView(this);
        tvHeader.setTextSize(13);
        tvHeader.setTextColor(getColor(R.color.muted));
        tvHeader.setPadding(0, dp(4), 0, dp(10));
        root.addView(tvHeader);

        tvStem = new TextView(this);
        tvStem.setTextSize(17);
        tvStem.setTextColor(getColor(R.color.ink));
        tvStem.setPadding(dp(10), dp(10), dp(10), dp(10));
        tvStem.setBackgroundColor(0xFFFFFFFF);
        root.addView(tvStem);

        tvAnswered = new TextView(this);
        tvAnswered.setTextSize(13);
        tvAnswered.setTextColor(getColor(R.color.muted));
        tvAnswered.setPadding(0, dp(6), 0, dp(6));
        root.addView(tvAnswered);

        optionsBox = new LinearLayout(this);
        optionsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(optionsBox);

        essay = new EditText(this);
        essay.setHint("在此输入简答答案");
        essay.setMinLines(5);
        essay.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        essay.setTextSize(15);
        root.addView(essay, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button prev = new Button(this);
        prev.setText("上一题");
        prev.setAllCaps(false);
        prev.setOnClickListener(v -> { if (index > 0) { index--; render(); } });
        row.addView(prev, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button next = new Button(this);
        next.setText("下一题");
        next.setAllCaps(false);
        next.setOnClickListener(v -> { if (index < questions.length - 1) { index++; render(); } });
        row.addView(next, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(row);

        scroll.addView(root);
        setContentView(scroll);
        setupSystemBars();
        render();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void render() {
        Q q = questions[index];
        tvHeader.setText("第 " + (index + 1) + " / " + questions.length + " 题 · " + q.type);
        tvStem.setText(q.stem);
        optionsBox.removeAllViews();
        essay.setVisibility(q.options == null ? android.view.View.VISIBLE : android.view.View.GONE);
        essay.setText("");
        if (q.options == null) {
            tvAnswered.setText("未作答");
            essay.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    tvAnswered.setText(s.toString().trim().isEmpty() ? "未作答" : "已作答");
                }
            });
            return;
        }
        if ("多选题".equals(q.type)) {
            final CheckBox[] boxes = new CheckBox[q.options.length];
            for (int i = 0; i < q.options.length; i++) {
                CheckBox cb = new CheckBox(this);
                cb.setText(q.options[i]);
                cb.setTextSize(16);
                cb.setPadding(dp(8), dp(8), dp(8), dp(8));
                boxes[i] = cb;
                optionsBox.addView(cb);
            }
            tvAnswered.setText("未作答");
            for (CheckBox cb : boxes) {
                cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    boolean any = false;
                    for (CheckBox b : boxes) if (b.isChecked()) any = true;
                    tvAnswered.setText(any ? "已作答" : "未作答");
                });
            }
        } else {
            RadioGroup group = new RadioGroup(this);
            for (String opt : q.options) {
                RadioButton rb = new RadioButton(this);
                rb.setText(opt);
                rb.setTextSize(16);
                rb.setPadding(dp(8), dp(8), dp(8), dp(8));
                group.addView(rb);
            }
            tvAnswered.setText("未作答");
            group.setOnCheckedChangeListener((g, checkedId) -> tvAnswered.setText("已作答"));
            optionsBox.addView(group);
        }
    }
}
