package com.harness.mobile;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Fetches server address and checks the latest GitHub release for updates. */
public final class UpdateChecker {
    public static final String REPO = "tieyazida/answerflow";
    public static final String SERVER_URL_RAW = "https://raw.githubusercontent.com/" + REPO + "/main/server-url.txt";
    public static final String RELEASE_API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases/latest";

    public interface ServerCallback {
        void done(String url, String error);
    }

    public interface VersionCallback {
        void done(String latestVersion, String releaseUrl, String apkUrl, String notes, String error);
    }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateChecker() {}

    public static void fetchServerUrl(ServerCallback cb) {
        new Thread(() -> {
            String url = null, err = null;
            try {
                Request req = new Request.Builder().url(SERVER_URL_RAW).get().build();
                try (Response resp = HTTP.newCall(req).execute()) {
                    String s = resp.body() == null ? "" : resp.body().string().trim();
                    if (resp.isSuccessful() && (s.startsWith("http://") || s.startsWith("https://"))) {
                        url = s;
                    } else {
                        err = "server-url 无效";
                    }
                }
            } catch (Throwable ex) {
                err = ex.getMessage();
            }
            final String u = url, e = err;
            MAIN.post(() -> cb.done(u, e));
        }, "af-server-url").start();
    }

    public static void checkLatestRelease(VersionCallback cb) {
        new Thread(() -> {
            String ver = null, html = RELEASES_PAGE, apk = null, notes = null, err = null;
            try {
                Request req = new Request.Builder().url(RELEASE_API)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "AnswerFlow").get().build();
                try (Response resp = HTTP.newCall(req).execute()) {
                    String s = resp.body() == null ? "" : resp.body().string();
                    if (!resp.isSuccessful()) {
                        err = "GitHub " + resp.code();
                    } else {
                        JSONObject o = new JSONObject(s);
                        ver = o.optString("tag_name", "");
                        if (ver.startsWith("v") || ver.startsWith("V")) ver = ver.substring(1);
                        String h = o.optString("html_url", "");
                        if (!h.isEmpty()) html = h;
                        notes = o.optString("body", "");
                        JSONArray assets = o.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.optJSONObject(i);
                                if (a == null) continue;
                                String n = a.optString("name", "");
                                if (n.toLowerCase().endsWith(".apk")) {
                                    apk = a.optString("browser_download_url", null);
                                    break;
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ex) {
                err = ex.getMessage();
            }
            final String v = ver, h = html, a = apk, n = notes, e = err;
            MAIN.post(() -> cb.done(v, h, a, n, e));
        }, "af-update").start();
    }

    public static String currentVersion(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "1.0";
        }
    }

    /** Returns non-zero if latest > current (simple numeric dot compare). */
    public static int compareVersions(String current, String latest) {
        if (latest == null) return 0;
        String[] a = current.replaceAll("[^0-9.]", "").split("\\.");
        String[] b = latest.replaceAll("[^0-9.]", "").split("\\.");
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length && !a[i].isEmpty() ? parseIntSafe(a[i]) : 0;
            int y = i < b.length && !b[i].isEmpty() ? parseIntSafe(b[i]) : 0;
            if (y != x) return y > x ? 1 : -1;
        }
        return 0;
    }

    private static int parseIntSafe(String s) {
        try { return Integer.parseInt(s); } catch (Throwable t) { return 0; }
    }
}
