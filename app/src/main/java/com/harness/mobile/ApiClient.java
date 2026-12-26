package com.harness.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class ApiClient {
    public interface AuthCallback {
        void done(String username, String token, double balance, String error);
    }

    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ApiClient() {}

    private static String url(Context ctx, String path) {
        String base = Config.serverUrl(ctx);
        return base.endsWith("/") ? base.substring(0, base.length() - 1) + path : base + path;
    }

    private static void deliver(AuthCallback cb, String user, String token, double balance, String error) {
        MAIN.post(() -> cb.done(user, token, balance, error));
    }

    public static void login(Context ctx, String username, String password, AuthCallback cb) {
        send(ctx, "/api/login", username, password, cb, "登录失败");
    }

    public static void register(Context ctx, String username, String password, AuthCallback cb) {
        send(ctx, "/api/register", username, password, cb, "注册失败");
    }

    private static void send(Context ctx, String path, String username, String password, AuthCallback cb, String fallback) {
        try {
            JSONObject body = new JSONObject();
            body.put("username", username);
            body.put("password", password);
            new Thread(() -> {
                try {
                    Request req = new Request.Builder().url(url(ctx, path))
                            .post(RequestBody.create(body.toString(), JSON_TYPE)).build();
                    try (Response resp = HTTP.newCall(req).execute()) {
                        String s = resp.body() == null ? "" : resp.body().string();
                        JSONObject o = new JSONObject(s);
                        if (!o.optBoolean("ok")) { deliver(cb, null, null, 0, o.optString("error", fallback)); return; }
                        String token = o.optString("token", "");
                        Config.saveSession(ctx, o.optString("username", username), token);
                        deliver(cb, o.optString("username", username), token, o.optDouble("balance", 0), null);
                    }
                } catch (Throwable ex) {
                    deliver(cb, null, null, 0, "无法连接服务器: " + ex.getMessage());
                }
            }, "harness-auth").start();
        } catch (Throwable ex) {
            deliver(cb, null, null, 0, ex.getMessage());
        }
    }

    public static void me(Context ctx, AuthCallback cb) {
        new Thread(() -> {
            try {
                Request req = new Request.Builder().url(url(ctx, "/api/me"))
                        .header("Authorization", "Bearer " + Config.sessionToken(ctx)).get().build();
                try (Response resp = HTTP.newCall(req).execute()) {
                    String s = resp.body() == null ? "" : resp.body().string();
                    JSONObject o = new JSONObject(s);
                    if (!o.optBoolean("ok")) { deliver(cb, null, null, 0, o.optString("error", "未登录")); return; }
                    double bal = o.optDouble("balance", 0);
                    Config.setBalance(ctx, bal);
                    deliver(cb, o.optString("username", ""), Config.sessionToken(ctx), bal, null);
                }
            } catch (Throwable ex) {
                deliver(cb, null, null, 0, "无法连接服务器");
            }
        }, "harness-me").start();
    }
}
