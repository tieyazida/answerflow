package com.harness.mobile;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class GestureAreaActivity extends Activity {
    private GestureAreaEditorView editor;
    private TextView tvInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        setupSystemBars();
        float[] r = Config.gestureRect(this);
        updateInfo(r[0], r[1], r[2], r[3]);
    }

    @Override
    protected void onResume() {
        super.onResume();
        HarnessAccessibilityService.setGestureEditing(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        HarnessAccessibilityService.setGestureEditing(false);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundBg(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        return g;
    }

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

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));

        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(getColor(R.color.bg));
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(32);
        back.setTextColor(getColor(R.color.ink));
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(56), dp(56));
        blp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("自定义手势区");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(getColor(R.color.ink));
        title.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT);
        tlp.gravity = Gravity.CENTER;
        bar.addView(title, tlp);
        root.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

        TextView desc = new TextView(this);
        desc.setText("拖动绿色区域移动位置，拖动右下角圆点调整大小。\n手势区在屏幕上不可见，只响应双指手势；单指点击和滑动会照常透传到下层页面。");
        desc.setTextSize(13);
        desc.setTextColor(getColor(R.color.muted));
        desc.setLineSpacing(dp(2), 1f);
        desc.setPadding(dp(18), dp(4), dp(18), dp(8));
        root.addView(desc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        editor = new GestureAreaEditorView(this);
        editor.setOnRectChangedListener(this::updateInfo);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        elp.setMargins(dp(12), dp(4), dp(12), dp(4));
        root.addView(editor, elp);

        tvInfo = new TextView(this);
        tvInfo.setTextSize(13);
        tvInfo.setTextColor(getColor(R.color.muted));
        tvInfo.setGravity(Gravity.CENTER);
        tvInfo.setPadding(0, dp(4), 0, dp(8));
        root.addView(tvInfo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(dp(16), 0, dp(16), dp(16));
        Button btnReset = makeButton("恢复默认", false);
        btnReset.setOnClickListener(v -> {
            editor.resetDefault();
            Toast.makeText(this, "已恢复默认，点保存生效", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        rlp.setMargins(0, 0, dp(6), 0);
        buttons.addView(btnReset, rlp);

        Button btnSave = makeButton("保存", true);
        btnSave.setOnClickListener(v -> save());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        slp.setMargins(dp(6), 0, 0, 0);
        buttons.addView(btnSave, slp);
        root.addView(buttons, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private Button makeButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(getColor(primary ? R.color.white : R.color.brand));
        b.setBackground(roundBg(primary ? getColor(R.color.brand) : getColor(R.color.white), 8));
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        return b;
    }

    private void updateInfo(float x, float y, float w, float h) {
        tvInfo.setText("位置 (" + Math.round(x) + ", " + Math.round(y) + ") dp   大小 "
                + Math.round(w) + " × " + Math.round(h) + " dp");
    }

    private void save() {
        float[] r = editor.getRect();
        Config.saveGestureArea(this, r[0], r[1], r[2], r[3]);
        HarnessAccessibilityService svc = HarnessAccessibilityService.getInstance();
        if (svc != null) svc.applyGestureArea();
        Toast.makeText(this, "手势区已保存", Toast.LENGTH_SHORT).show();
        finish();
    }
}
