package com.harness.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public class MainActivity extends Activity {
    private EditText etBase, etModel, etKey;
    private final Map<String, StatusRow> statusRows = new LinkedHashMap<>();
    private static final int REQ_NOTIFY = 1001;
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            statusHandler.postDelayed(this, 1000);
        }
    };

    private static class StatusRow {
        final TextView value;
        final TextView check;

        StatusRow(TextView value, TextView check) {
            this.value = value;
            this.check = check;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyIntentExtras();
        setContentView(buildUi());
        setupSystemBars();
        loadConfig();
        updateStatus();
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

    private void applyIntentExtras() {
        Intent i = getIntent();
        if (i == null) return;
        if (i.hasExtra("api_base") || i.hasExtra("api_model") || i.hasExtra("api_key")) {
            android.content.SharedPreferences.Editor e = Config.prefs(this).edit();
            if (i.hasExtra("api_base")) e.putString("api_base", i.getStringExtra("api_base"));
            if (i.hasExtra("api_model")) e.putString("api_model", i.getStringExtra("api_model"));
            if (i.hasExtra("api_key")) e.putString("api_key", i.getStringExtra("api_key"));
            e.apply();
            Logx.write(this, "intent extras applied");
        }
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, dp(20));

        TextView title = new TextView(this);
        title.setText("AnswerFlow");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(getColor(R.color.ink));
        title.setGravity(Gravity.CENTER);
        title.setBackgroundColor(getColor(R.color.bg));
        root.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));


        addSection(root, "账号");
        LinearLayout acctCard = addCard(root);
        String userName = Config.sessionUser(this);
        addStatusRow(acctCard, "account", "当前账号", userName.isEmpty() ? "未登录" : userName, null);
        addDivider(acctCard);
        addStatusRow(acctCard, "balance", "余额", String.format(java.util.Locale.ROOT, "¥%.2f", Config.balance(this)), null);
        addDivider(acctCard);
        addActionRow(acctCard, "退出登录", null, "›", v -> {
            Config.clearSession(this);
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });

        addSection(root, "服务状态");
        LinearLayout statusCard = addCard(root);
        addStatusRow(statusCard, "accessibility", "无障碍服务", null,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        addDivider(statusCard);
        addStatusRow(statusCard, "notification", "通知权限", null, v -> requestNotify());
        addDivider(statusCard);
        addStatusRow(statusCard, "statusbar", "状态栏答案", null, null);
        addDivider(statusCard);
        addStatusRow(statusCard, "gesture", "隐藏手势区", "不可见，单指可透传", null);

        addSection(root, "手势功能");
        LinearLayout gestureCard = addCard(root);
        addStatusRow(gestureCard, "text", "文本识别", "双指下滑", null);
        addDivider(gestureCard);
        addStatusRow(gestureCard, "shot", "截屏识别", "双指上滑", null);
        addDivider(gestureCard);
        addStatusRow(gestureCard, "essay", "简答填入", "双指左滑", null);
        addDivider(gestureCard);
        addStatusRow(gestureCard, "reset", "复位", "双指右滑", null);
        addDivider(gestureCard);
        addStatusRow(gestureCard, "pass", "单指透传", "点击与滑动照常作用于页面", null);

        addSection(root, "手势区");
        LinearLayout areaCard = addCard(root);
        addActionRow(areaCard, "自定义手势区", "调整位置与大小", "调整 ›",
                v -> startActivity(new Intent(this, GestureAreaActivity.class)));

        addSection(root, "API 设置（可选 · 未登录服务器时生效）");
        LinearLayout apiCard = addCard(root);
        etBase = addField(apiCard, "API 地址", "https://api.deepseek.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false);
        etModel = addField(apiCard, "模型", "deepseek-chat",
                InputType.TYPE_CLASS_TEXT, false);
        etKey = addField(apiCard, "API Key", "sk-...",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true);

        Button btnSave = makeButton("保存");
        btnSave.setOnClickListener(v -> saveConfig());
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        saveLp.setMargins(dp(12), dp(6), dp(12), dp(10));
        root.addView(btnSave, saveLp);

        addSection(root, "其他");
        LinearLayout otherCard = addCard(root);
        addActionRow(otherCard, "打开示例考试", null, "›",
                v -> startActivity(new Intent(this, DemoExamActivity.class)));
        addDivider(otherCard);
        addActionRow(otherCard, "查看运行日志", null, "›", v -> showLog());

        TextView hint = new TextView(this);
        hint.setText("开启无障碍服务后即可使用。双指触发识别，单指直接操作页面。");
        hint.setTextSize(12);
        hint.setTextColor(getColor(R.color.muted));
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(20), dp(14), dp(20), 0);
        root.addView(hint);

        scroll.addView(root);
        return scroll;
    }

    private void addSection(LinearLayout root, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(getColor(R.color.muted));
        tv.setPadding(dp(24), dp(14), 0, dp(6));
        root.addView(tv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout addCard(LinearLayout root) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundBg(getColor(R.color.white), 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), 0, dp(12), dp(2));
        root.addView(card, lp);
        return card;
    }

    private void addDivider(LinearLayout card) {
        View d = new View(this);
        d.setBackgroundColor(getColor(R.color.divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(dp(16), 0, 0, 0);
        card.addView(d, lp);
    }

    private void applyRipple(View row) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        row.setClickable(true);
    }

    private void addStatusRow(LinearLayout card, String key, String title, String subtitle,
                              View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(16), dp(6), dp(16), dp(6));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(16);
        tvTitle.setTextColor(getColor(R.color.ink));
        texts.addView(tvTitle);
        if (subtitle != null) {
            TextView tvSub = new TextView(this);
            tvSub.setText(subtitle);
            tvSub.setTextSize(12);
            tvSub.setTextColor(getColor(R.color.muted));
            tvSub.setPadding(0, dp(2), 0, 0);
            texts.addView(tvSub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(this);
        value.setTextSize(14);
        value.setTextColor(getColor(R.color.muted));
        value.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(value, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView check = new TextView(this);
        check.setTextSize(19);
        check.setTypeface(Typeface.DEFAULT_BOLD);
        check.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(30), dp(30));
        clp.setMargins(dp(2), 0, 0, 0);
        row.addView(check, clp);

        if (click != null) {
            applyRipple(row);
            row.setOnClickListener(click);
        }
        statusRows.put(key, new StatusRow(value, check));
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private void addActionRow(LinearLayout card, String title, String subtitle, String trailing,
                              View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(16), dp(6), dp(16), dp(6));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(16);
        tvTitle.setTextColor(getColor(R.color.ink));
        texts.addView(tvTitle);
        if (subtitle != null) {
            TextView tvSub = new TextView(this);
            tvSub.setText(subtitle);
            tvSub.setTextSize(12);
            tvSub.setTextColor(getColor(R.color.muted));
            tvSub.setPadding(0, dp(2), 0, 0);
            texts.addView(tvSub);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTrail = new TextView(this);
        tvTrail.setText(trailing);
        tvTrail.setTextSize(14);
        tvTrail.setTextColor(getColor(R.color.muted));
        row.addView(tvTrail);

        applyRipple(row);
        row.setOnClickListener(click);
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private EditText addField(LinearLayout card, String label, String hint, int inputType, boolean last) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(8));
        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(12);
        tvLabel.setTextColor(getColor(R.color.muted));
        box.addView(tvLabel);
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0xFFB8B8B8);
        et.setTextColor(getColor(R.color.ink));
        et.setTextSize(16);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setBackground(null);
        et.setPadding(0, dp(4), 0, 0);
        box.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(box);
        if (!last) addDivider(card);
        return et;
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(getColor(R.color.white));
        b.setBackground(roundBg(getColor(R.color.brand), 8));
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        return b;
    }

    private void loadConfig() {
        etBase.setText(Config.apiBase(this));
        etModel.setText(Config.apiModel(this));
        etKey.setText(Config.apiKey(this));
    }

    private void saveConfig() {
        String base = etBase.getText().toString().trim();
        if (base.isEmpty() || (!base.startsWith("http://") && !base.startsWith("https://"))) {
            Toast.makeText(this, "API 地址需以 http:// 或 https:// 开头", Toast.LENGTH_SHORT).show();
            return;
        }
        String key = etKey.getText().toString().trim();
        if (key.isEmpty()) {
            Toast.makeText(this, "API Key 为空，识别会失败", Toast.LENGTH_LONG).show();
        }
        Config.save(this, base, etModel.getText().toString(), key);
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show();
    }

    private void requestNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        } else {
            Toast.makeText(this, "通知权限已授予", Toast.LENGTH_SHORT).show();
        }
    }

    private void showLog() {
        String text = readLog();
        new AlertDialog.Builder(this)
                .setTitle("运行日志（末尾）")
                .setMessage(text.isEmpty() ? "暂无日志" : text)
                .setPositiveButton("关闭", null)
                .show();
    }

    private String readLog() {
        try {
            File f = new File(getFilesDir(), "harness.log");
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] data = new byte[(int) Math.min(f.length(), 6000)];
                int off = 0;
                while (off < data.length) {
                    int n = in.read(data, off, data.length - off);
                    if (n <= 0) break;
                    off += n;
                }
                return new String(data, 0, off, StandardCharsets.UTF_8);
            } finally {
                in.close();
            }
        } catch (Throwable ex) {
            return "读取日志失败: " + ex;
        }
    }

    private void updateStatus() {
        HarnessAccessibilityService svc = HarnessAccessibilityService.getInstance();
        boolean connected = svc != null;
        boolean acc = connected;
        try {
            String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String full = getPackageName() + "/" + HarnessAccessibilityService.class.getName();
            if (enabled != null && enabled.contains(full)) acc = true;
        } catch (Throwable ignored) {
        }
        boolean notif = true;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            notif = nm.areNotificationsEnabled();
        } catch (Throwable ignored) {
        }
        setRow("accessibility", acc, acc ? "已开启" : "未开启");
        setRow("notification", notif, notif ? "已允许" : "未允许");
        setRow("statusbar", notif && connected, (notif && connected) ? "已开启" : "未开启");
        setRow("gesture", connected, connected ? "运行中" : "未运行");
        for (String key : new String[]{"text", "shot", "essay", "reset", "pass"}) {
            setRow(key, connected, connected ? "已开启" : "未开启");
        }
    }

    private void setRow(String key, boolean on, String text) {
        StatusRow row = statusRows.get(key);
        if (row == null) return;
        row.value.setText(text);
        row.value.setTextColor(getColor(R.color.muted));
        row.check.setText(on ? "✓" : "○");
        row.check.setTextColor(getColor(on ? R.color.brand : R.color.off));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadConfig();
        updateStatus();
        if (Config.loggedIn(this)) {
            ApiClient.me(this, (username, token, balance, error) -> {
                if (error != null) return;
                StatusRow row = statusRows.get("balance");
                if (row != null) row.value.setText(String.format(java.util.Locale.ROOT, "¥%.2f", balance));
            });
        }
        statusHandler.removeCallbacks(statusTick);
        statusHandler.postDelayed(statusTick, 500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        statusHandler.removeCallbacks(statusTick);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateStatus();
    }
}