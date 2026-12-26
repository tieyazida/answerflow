package com.harness.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;

public final class Config {
    private static final String PREFS = "harness";
    public static final String DEFAULT_BASE = "https://api.deepseek.com";
    public static final String DEFAULT_MODEL = "deepseek-chat";
    public static final float MIN_W_DP = 64f;
    public static final float MIN_H_DP = 120f;

    private Config() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String apiBase(Context c) {
        String v = prefs(c).getString("api_base", DEFAULT_BASE);
        if (v == null || v.trim().isEmpty()) v = DEFAULT_BASE;
        return v.trim();
    }

    public static String apiModel(Context c) {
        String v = prefs(c).getString("api_model", DEFAULT_MODEL);
        if (v == null || v.trim().isEmpty()) v = DEFAULT_MODEL;
        return v.trim();
    }

    public static String apiKey(Context c) {
        String v = prefs(c).getString("api_key", "");
        return v == null ? "" : v.trim();
    }

    public static void save(Context c, String base, String model, String key) {
        prefs(c).edit()
                .putString("api_base", base == null ? DEFAULT_BASE : base.trim())
                .putString("api_model", model == null ? DEFAULT_MODEL : model.trim())
                .putString("api_key", key == null ? "" : key.trim())
                .apply();
    }

    public static float[] screenDp(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            Rect b = wm.getCurrentWindowMetrics().getBounds();
            if (b.width() > 0 && b.height() > 0) {
                return new float[]{b.width() / d, b.height() / d};
            }
        } catch (Throwable ignored) {
        }
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        return new float[]{m.widthPixels / d, m.heightPixels / d};
    }

    public static float[] defaultGestureRect(Context c) {
        float[] s = screenDp(c);
        float sw = s[0], sh = s[1];
        float w = Math.min(120f, Math.max(MIN_W_DP, sw - 24f));
        float h = Math.min(280f, Math.max(MIN_H_DP, sh - 24f));
        float x = Math.max(0f, sw - w - 48f);
        float y = Math.max(0f, (sh - h) / 2f);
        return new float[]{x, y, w, h};
    }

    public static float[] gestureRect(Context c) {
        float[] s = screenDp(c);
        float[] d = defaultGestureRect(c);
        SharedPreferences p = prefs(c);
        if (!p.contains("pad_w") || !p.contains("pad_h")) return d;
        float x = p.getFloat("pad_x", d[0]);
        float y = p.getFloat("pad_y", d[1]);
        float w = p.getFloat("pad_w", d[2]);
        float h = p.getFloat("pad_h", d[3]);
        w = clamp(w, MIN_W_DP, Math.max(MIN_W_DP, s[0]));
        h = clamp(h, MIN_H_DP, Math.max(MIN_H_DP, s[1]));
        x = clamp(x, 0f, Math.max(0f, s[0] - w));
        y = clamp(y, 0f, Math.max(0f, s[1] - h));
        return new float[]{x, y, w, h};
    }

    public static void saveGestureArea(Context c, float x, float y, float w, float h) {
        float[] s = screenDp(c);
        w = clamp(w, MIN_W_DP, Math.max(MIN_W_DP, s[0]));
        h = clamp(h, MIN_H_DP, Math.max(MIN_H_DP, s[1]));
        x = clamp(x, 0f, Math.max(0f, s[0] - w));
        y = clamp(y, 0f, Math.max(0f, s[1] - h));
        prefs(c).edit()
                .putFloat("pad_x", x)
                .putFloat("pad_y", y)
                .putFloat("pad_w", w)
                .putFloat("pad_h", h)
                .apply();
    }

    public static void resetGestureArea(Context c) {
        prefs(c).edit()
                .remove("pad_x")
                .remove("pad_y")
                .remove("pad_w")
                .remove("pad_h")
                .apply();
    }

    public static final String DEFAULT_SERVER = "https://tieyazida.top/hp";

    public static String serverUrl(Context c) {
        String v = prefs(c).getString("server_url", DEFAULT_SERVER);
        if (v == null || v.trim().isEmpty()) v = DEFAULT_SERVER;
        v = v.trim();
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v;
    }

    public static void setServerUrl(Context c, String url) {
        String v = url == null ? "" : url.trim();
        if (v.isEmpty()) v = DEFAULT_SERVER;
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        prefs(c).edit().putString("server_url", v).apply();
    }

    public static String sessionToken(Context c) {
        String v = prefs(c).getString("session_token", "");
        return v == null ? "" : v.trim();
    }

    public static String sessionUser(Context c) {
        String v = prefs(c).getString("session_user", "");
        return v == null ? "" : v.trim();
    }

    public static boolean loggedIn(Context c) { return !sessionToken(c).isEmpty(); }

    public static void saveSession(Context c, String user, String token) {
        prefs(c).edit().putString("session_user", user == null ? "" : user)
                .putString("session_token", token == null ? "" : token).apply();
    }

    public static double balance(Context c) { return prefs(c).getFloat("balance", 0f); }
    public static void setBalance(Context c, double v) { prefs(c).edit().putFloat("balance", (float) v).apply(); }

    public static void clearSession(Context c) {
        prefs(c).edit().remove("session_token").remove("session_user").remove("balance").apply();
    }

    private static float clamp(float v, float lo, float hi) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }
}