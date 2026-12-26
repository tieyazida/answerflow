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
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

public class LoginActivity extends Activity {
    private EditText etUser, etPass, etServer;
    private Button btnLogin, btnRegister, btnServer;
    private TextView tvMsg;
    private boolean busy = false;

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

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
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        setupSystemBars();
        syncFromGitHub();
        if (!Config.sessionToken(this).isEmpty()) {
            ApiClient.me(this, (username, token, balance, error) -> {
                if (error == null) {
                    goMain();
                } else if (error.contains("401") || error.contains("未登录")) {
                    Config.clearSession(this);
                }
            });
        }
    }

    private EditText field(LinearLayout parent, String hint, int inputType, boolean password) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setInputType(inputType | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (password) et.setInputType(inputType | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        et.setTextSize(16);
        et.setSingleLine(true);
        et.setPadding(dp(14), 0, dp(14), 0);
        et.setBackground(roundBg(getColor(R.color.bg), 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(6), 0, dp(6));
        parent.addView(et, lp);
        return et;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(getColor(primary ? R.color.white : R.color.ink));
        b.setBackground(roundBg(getColor(primary ? R.color.brand : R.color.white), 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(28), dp(80), dp(28), dp(28));

        TextView title = new TextView(this);
        title.setText("AnswerFlow");
        title.setTextSize(30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(getColor(R.color.ink));
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("个人版 · 使用服务器账号登录");
        sub.setTextSize(13);
        sub.setTextColor(getColor(R.color.muted));
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, dp(24));
        root.addView(sub);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(roundBg(getColor(R.color.white), 12));
        root.addView(card);

        etUser = field(card, "用户名", android.text.InputType.TYPE_CLASS_TEXT, false);
        etPass = field(card, "密码", android.text.InputType.TYPE_CLASS_TEXT, true);

        btnLogin = button("登录", true);
        btnLogin.setOnClickListener(v -> doLogin());
        card.addView(btnLogin);

        btnRegister = button("注册新账号", false);
        btnRegister.setOnClickListener(v -> doRegister());
        card.addView(btnRegister);

        tvMsg = new TextView(this);
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(getColor(R.color.muted));
        tvMsg.setGravity(Gravity.CENTER);
        tvMsg.setPadding(0, dp(12), 0, 0);
        card.addView(tvMsg);

        etServer = field(card, "服务器地址", android.text.InputType.TYPE_TEXT_VARIATION_URI, false);
        etServer.setText(Config.serverUrl(this));

        btnServer = button("保存服务器地址", false);
        btnServer.setOnClickListener(v -> {
            Config.setServerUrl(this, etServer.getText().toString());
            etServer.setText(Config.serverUrl(this));
            toast("已保存");
        });
        card.addView(btnServer);

        scroll.addView(root);
        return scroll;
    }

    private void setBusy(boolean b) {
        busy = b;
        btnLogin.setEnabled(!b);
        btnRegister.setEnabled(!b);
        tvMsg.setText(b ? "请稍候…" : "");
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void doLogin() {
        if (busy) return;
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString();
        if (user.isEmpty() || pass.isEmpty()) { toast("请输入用户名和密码"); return; }
        Config.setServerUrl(this, etServer.getText().toString());
        setBusy(true);
        ApiClient.login(this, user, pass, (username, token, balance, error) -> {
            setBusy(false);
            if (error != null) { tvMsg.setText(error); return; }
            goMain();
        });
    }

    private void doRegister() {
        if (busy) return;
        String user = etUser.getText().toString().trim();
        String pass = etPass.getText().toString();
        if (user.isEmpty() || pass.isEmpty()) { toast("请输入用户名和密码"); return; }
        Config.setServerUrl(this, etServer.getText().toString());
        setBusy(true);
        ApiClient.register(this, user, pass, (username, token, balance, error) -> {
            setBusy(false);
            if (error != null) { tvMsg.setText(error); return; }
            goMain();
        });
    }

    private void syncFromGitHub() {
        UpdateChecker.fetchServerUrl((url, error) -> {
            if (url != null && !url.isEmpty()) {
                Config.setServerUrl(this, url);
                if (etServer != null) etServer.setText(Config.serverUrl(this));
            }
        });
        UpdateChecker.checkLatestRelease((latest, releaseUrl, apkUrl, notes, error) -> {
            if (latest == null || latest.isEmpty()) return;
            String current = UpdateChecker.currentVersion(this);
            if (UpdateChecker.compareVersions(current, latest) <= 0) return;
            String link = apkUrl != null && !apkUrl.isEmpty() ? apkUrl : releaseUrl;
            new android.app.AlertDialog.Builder(this)
                    .setTitle("发现新版本 v" + latest)
                    .setMessage((notes == null ? "" : notes + "\n\n") + "当前版本 v" + current + "，是否前往下载更新？")
                    .setPositiveButton("下载更新", (d, w) -> {
                        try {
                            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(link)));
                        } catch (Throwable ignored) { toast("无法打开链接"); }
                    })
                    .setNegativeButton("稍后", null)
                    .show();
        });
    }

    private void goMain() {
        startActivity(new android.content.Intent(this, MainActivity.class));
        finish();
    }
}