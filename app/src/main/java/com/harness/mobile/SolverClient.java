package com.harness.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class SolverClient {
    public interface Callback {
        void done(SolveResult result, String error);
    }

    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final String TEXT_PROMPT =
            "下面是通过 Android 无障碍接口从当前屏幕读取的页面纯文本（不是截图）。页面里可能混有状态栏、侧栏、答题卡、水印、菜单等无关内容，请忽略。" +
            "只根据当前屏幕上正在显示的那道题作答；文本里如果混进旧页面或其他题目，以当前显示/当前题目标记的题为准，不要用“第一道未作答”去猜。" +
            "即使当前题目已经作答（页面出现“已作答”字样或选项带 [已选]），也必须返回该题的真实题型（单选/多选/简答）和正确答案；只有页面上确实没有任何题目时，题型才写“已作答”。" +
            "请逐字核对题干、代码和选项（特别注意括号嵌套）。" +
            "遇到需要计算的题目（递归函数调用次数、程序输出、复杂度、数值/公式计算、排列组合、逻辑计数等），不要心算或靠感觉猜测，请仔细推算并在内部验证。" +
            "Android 端不能执行 Python，所以不要输出“计算代码”字段，直接把算出的最终答案写入“答案”。" +
            "只返回一个 JSON 对象，不要任何解释或代码块标记，格式：{\"题目号数\":21,\"题目类型\":\"单选\",\"答案\":\"B\"}。" +
            "题目类型只能是 单选、多选、简答 三者之一（只有页面上确实没有题目时才允许 已作答）；单选/多选答案只写选项字母（多选按字母升序连写，如 ACD）；简答答案写完整的作答正文。" +
            "\n\n---页面文本---\n";

    private static final String IMAGE_PROMPT =
            "这是 Android 设备当前屏幕截图（第二张是中央区域裁剪图）。请找出当前屏幕上正在显示的那道题，判断题型并给出答案。" +
            "忽略状态栏、侧栏、答题卡、水印、菜单等无关内容；如果屏幕上同时出现多道题，以当前正在作答/最上方正在显示的那道为准。" +
            "即使当前题目已经作答，也必须返回真实题型（单选/多选/简答）和正确答案；只有页面上确实没有任何题目时，题型才写“已作答”。" +
            "请逐字核对题干、代码和选项（特别注意括号嵌套）。" +
            "遇到需要计算的题目，不要心算或猜测，请仔细推算并在内部验证；Android 端不能执行 Python，不要输出“计算代码”字段，直接把最终答案写入“答案”。" +
            "只返回一个 JSON 对象，不要任何解释或代码块标记，格式：{\"题目号数\":21,\"题目类型\":\"单选\",\"答案\":\"B\"}。" +
            "题目类型只能是 单选、多选、简答 三者之一（只有页面上确实没有题目时才允许 已作答）；单选/多选答案只写选项字母（多选按字母升序连写，如 ACD）；简答答案写完整的作答正文。";

    private SolverClient() {}

    public static void solveText(Context ctx, String pageText, Callback cb) {
        String page = pageText == null ? "" : pageText;
        if (page.length() > 16000) page = page.substring(0, 16000);
        final String prompt = TEXT_PROMPT + page;
        new Thread(() -> {
            try {
                JSONObject msg = new JSONObject();
                msg.put("role", "user");
                msg.put("content", prompt);
                JSONArray messages = new JSONArray();
                messages.put(msg);
                JSONObject body = new JSONObject();
                body.put("model", Config.apiModel(ctx));
                body.put("messages", messages);
                body.put("temperature", 0);
                JSONObject resp = post(ctx, body);
                String content = extractContent(resp);
                Logx.write(ctx, "API 返回: " + oneLine(content));
                SolveResult r = parseResult(content);
                if (r == null) deliver(cb, null, "无法解析模型返回");
                else deliver(cb, r, null);
            } catch (Throwable ex) {
                Logx.write(ctx, "文本识别 API 失败: " + ex.getMessage());
                deliver(cb, null, "文本识别 API 失败: " + ex.getMessage());
            }
        }, "harness-text").start();
    }

    public static void solveImage(Context ctx, Bitmap full, Bitmap crop, Callback cb) {
        new Thread(() -> {
            try {
                Bitmap f = scaleToMax(full, 1600);
                Bitmap c = scaleToMax(crop, 1200);
                JSONArray content = new JSONArray();
                JSONObject textPart = new JSONObject();
                textPart.put("type", "text");
                textPart.put("text", IMAGE_PROMPT);
                content.put(textPart);
                content.put(imagePart(f));
                if (c != null) content.put(imagePart(c));
                JSONObject msg = new JSONObject();
                msg.put("role", "user");
                msg.put("content", content);
                JSONArray messages = new JSONArray();
                messages.put(msg);
                JSONObject body = new JSONObject();
                body.put("model", Config.apiModel(ctx));
                body.put("messages", messages);
                body.put("temperature", 0);
                JSONObject resp = post(ctx, body);
                String text = extractContent(resp);
                Logx.write(ctx, "API 返回: " + oneLine(text));
                SolveResult r = parseResult(text);
                if (r == null) deliver(cb, null, "无法解析模型返回");
                else deliver(cb, r, null);
            } catch (Throwable ex) {
                Logx.write(ctx, "截屏识别 API 失败: " + ex.getMessage());
                deliver(cb, null, "截屏识别 API 失败: " + ex.getMessage());
            }
        }, "harness-image").start();
    }

    private static JSONObject post(Context ctx, JSONObject body) throws Exception {
        String token = Config.sessionToken(ctx);
        if (!token.isEmpty()) return postViaServer(ctx, body, token);
        String base = Config.apiBase(ctx);
        String url = base.endsWith("/") ? base.substring(0, base.length() - 1) + "/chat/completions" : base + "/chat/completions";
        RequestBody rb = RequestBody.create(body.toString(), JSON_TYPE);
        Request.Builder builder = new Request.Builder().url(url).post(rb);
        String key = Config.apiKey(ctx);
        if (!key.isEmpty()) builder.header("Authorization", "Bearer " + key);
        try (Response resp = HTTP.newCall(builder.build()).execute()) {
            String s = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                String detail = s;
                try {
                    JSONObject e = new JSONObject(s);
                    JSONObject err = e.optJSONObject("error");
                    if (err != null) detail = err.optString("message", s);
                } catch (Throwable ignored) {}
                throw new RuntimeException("HTTP " + resp.code() + " " + oneLine(detail));
            }
            return new JSONObject(s);
        }
    }


    private static JSONObject postViaServer(Context ctx, JSONObject body, String token) throws Exception {
        String base = Config.serverUrl(ctx);
        String url = base + "/api/solve";
        RequestBody rb = RequestBody.create(body.toString(), JSON_TYPE);
        Request.Builder builder = new Request.Builder().url(url).post(rb)
                .header("Authorization", "Bearer " + token);
        try (Response resp = HTTP.newCall(builder.build()).execute()) {
            String s = resp.body() == null ? "" : resp.body().string();
            JSONObject o = new JSONObject(s);
            if (!o.optBoolean("ok")) {
                String err = o.optString("error", "服务器错误");
                if (resp.code() == 401) Config.clearSession(ctx);
                throw new RuntimeException(err);
            }
            if (o.has("balance")) Config.setBalance(ctx, o.optDouble("balance", Config.balance(ctx)));
            return o.getJSONObject("response");
        }
    }

    private static String extractContent(JSONObject resp) throws Exception {
        JSONArray choices = resp.optJSONArray("choices");
        if (choices == null || choices.length() == 0) throw new RuntimeException("响应中没有 choices");
        JSONObject first = choices.getJSONObject(0);
        JSONObject message = first.optJSONObject("message");
        if (message == null) throw new RuntimeException("响应中没有 message");
        String content = message.optString("content", "");
        if (content == null) content = "";
        return content;
    }

    private static SolveResult parseResult(String text) {
        if (text == null) return null;
        int a = text.indexOf('{');
        int b = text.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        String body = text.substring(a, b + 1);
        try {
            JSONObject d = new JSONObject(body);
            SolveResult r = new SolveResult();
            r.qnum = d.optInt("题目号数", d.optInt("qnum", d.optInt("num", 0)));
            r.qtype = SolveResult.normalizeType(d.optString("题目类型", d.optString("type", "")));
            r.answer = d.optString("答案", d.optString("answer", ""));
            r.calcCode = d.optString("计算代码", d.optString("calc", d.optString("code", "")));
            return r;
        } catch (Throwable ex) {
            return null;
        }
    }

    private static JSONObject imagePart(Bitmap bmp) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out);
        String url = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        JSONObject imageUrl = new JSONObject();
        imageUrl.put("url", url);
        JSONObject part = new JSONObject();
        part.put("type", "image_url");
        part.put("image_url", imageUrl);
        return part;
    }

    private static Bitmap scaleToMax(Bitmap src, int max) {
        if (src == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= max && h <= max) return src;
        float s = Math.min((float) max / w, (float) max / h);
        int nw = Math.max(1, Math.round(w * s));
        int nh = Math.max(1, Math.round(h * s));
        return Bitmap.createScaledBitmap(src, nw, nh, true);
    }

    private static void deliver(Callback cb, SolveResult r, String error) {
        MAIN.post(() -> cb.done(r, error));
    }

    private static String oneLine(String s) {
        if (s == null) return "";
        String v = s.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        return v.length() > 4000 ? v.substring(0, 4000) : v;
    }
}