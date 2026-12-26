package com.harness.mobile;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.TouchInteractionController;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Region;
import android.hardware.HardwareBuffer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.HashSet;
import java.util.Set;

public class HarnessAccessibilityService extends AccessibilityService {
    private static volatile HarnessAccessibilityService instance;
    private static volatile boolean gestureEditing = false;

    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private StatusNotifier notifier;
    private static final int DIR_UP = 0;
    private static final int DIR_DOWN = 1;
    private static final int DIR_LEFT = 2;
    private static final int DIR_RIGHT = 3;
    private TouchInteractionController tic;
    private boolean ticMulti = false;
    private boolean ticDelegating = false;
    private boolean ticResolved = false;
    private float ticAvgStartX = 0f;
    private float ticAvgStartY = 0f;
    private float ticDownX = 0f;
    private float ticDownY = 0f;
    private boolean ticInZone = false;
    private boolean ticTapReplaying = false;
    private long ticTapReplayAt = 0L;
    private static final long SINGLE_DELEGATE_DELAY_MS = 180L;
    private final Runnable ticDelegateRunnable = new Runnable() {
        @Override public void run() {
            if (!ticDelegating && !ticResolved && !ticMulti) {
                Logx.write(HarnessAccessibilityService.this, "tic single delegate timeout");
                requestTicDelegate();
            }
        }
    };

    private boolean busy = false;
    private SolveResult current;
    private String status = "待机";
    private int curColor = Color.GRAY;
    private int curDots = 0;
    private int curQnum = 0;
    private String curType = "";
    private String curAnswer = "";

    public static HarnessAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        notifier = new StatusNotifier(this);
        notifier.init();
        setupTouchExploration();
        Logx.write(this, "service connected editing=" + gestureEditing);
        setStatus("待机");
    }

    private final TouchInteractionController.Callback ticCallback = new TouchInteractionController.Callback() {
        @Override public void onMotionEvent(MotionEvent e) {
            handleTicEvent(e);
        }
        @Override public void onStateChanged(int state) {
            Logx.write(HarnessAccessibilityService.this, "tic state=" + TouchInteractionController.stateToString(state));
            if (state == TouchInteractionController.STATE_DELEGATING) {
                ticDelegating = true;
                main.removeCallbacks(ticDelegateRunnable);
            } else if (state == TouchInteractionController.STATE_CLEAR) {
                main.removeCallbacks(ticDelegateRunnable);
                ticMulti = false;
                ticResolved = false;
                ticDelegating = false;
                ticInZone = false;
            }
        }
    };

    private void setupTouchExploration() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            Logx.write(this, "tic setup sdk=" + android.os.Build.VERSION.SDK_INT
                    + " flags=" + (info == null ? -1 : info.flags));
            tic = getTouchInteractionController(Display.DEFAULT_DISPLAY);
            if (tic == null) {
                Logx.write(this, "tic controller null");
            } else {
                tic.registerCallback(null, ticCallback);
                applyPassthroughRegion();
                Logx.write(this, "tic ready state=" + TouchInteractionController.stateToString(tic.getState()));
            }
        } catch (Throwable t) {
            Logx.write(this, "tic setup failed: " + t);
        }
    }

    private void applyPassthroughRegion() {
        if (wm == null) return;
        try {
            Rect full = wm.getCurrentWindowMetrics().getBounds();
            Region passthrough = new Region(full);
            float[] rect = Config.gestureRect(this);
            if (!gestureEditing) {
                float d = getResources().getDisplayMetrics().density;
                Rect zone = new Rect();
                zone.left = Math.round(rect[0] * d);
                zone.top = Math.round(rect[1] * d);
                zone.right = Math.round((rect[0] + rect[2]) * d);
                zone.bottom = Math.round((rect[1] + rect[3]) * d);
                passthrough.op(zone, Region.Op.DIFFERENCE);
            }
            if (tic != null) {
                setTouchExplorationPassthroughRegion(Display.DEFAULT_DISPLAY, passthrough);
            }
            Logx.write(this, "filter set editing=" + gestureEditing
                    + " full=" + full.toShortString()
                    + " zoneDp=" + Math.round(rect[0]) + "," + Math.round(rect[1]) + "," + Math.round(rect[2]) + "," + Math.round(rect[3]));
        } catch (Throwable t) {
            Logx.write(this, "filter set failed: " + t);
        }
    }

    private boolean insideZone(float x, float y) {
        float d = getResources().getDisplayMetrics().density;
        float[] r = Config.gestureRect(this);
        return x >= r[0] * d && x <= (r[0] + r[2]) * d
                && y >= r[1] * d && y <= (r[1] + r[3]) * d;
    }

    private void requestTicDelegate() {
        if (tic == null || ticDelegating) return;
        try {
            int st = tic.getState();
            if (st == TouchInteractionController.STATE_DELEGATING
                    || st == TouchInteractionController.STATE_TOUCH_EXPLORING) {
                ticDelegating = true;
                return;
            }
            tic.requestDelegating();
            ticDelegating = true;
            Logx.write(this, "tic request delegating state=" + TouchInteractionController.stateToString(st));
        } catch (Throwable t) {
            Logx.write(this, "tic delegate failed: " + t);
        }
    }

    private void handleTicEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int count = e.getPointerCount();
        if (action == MotionEvent.ACTION_DOWN) {
            if (ticTapReplaying && SystemClock.uptimeMillis() - ticTapReplayAt < 1500L) {
                Logx.write(this, "tic replay pass-through");
                requestTicDelegate();
                return;
            }
            ticTapReplaying = false;
            main.removeCallbacks(ticDelegateRunnable);
            ticMulti = false;
            ticResolved = false;
            ticDelegating = false;
            ticDownX = e.getX(0);
            ticDownY = e.getY(0);
            ticAvgStartX = ticDownX;
            ticAvgStartY = ticDownY;
            ticInZone = !gestureEditing && insideZone(ticDownX, ticDownY);
            Logx.write(this, "tic down x=" + Math.round(ticDownX) + " y=" + Math.round(ticDownY)
                    + " inZone=" + ticInZone + " editing=" + gestureEditing);
            if (!ticInZone) {
                requestTicDelegate();
                return;
            }
            main.postDelayed(ticDelegateRunnable, SINGLE_DELEGATE_DELAY_MS);
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            main.removeCallbacks(ticDelegateRunnable);
            if (count >= 2 && !ticMulti) {
                ticMulti = true;
                ticResolved = false;
                ticAvgStartX = (e.getX(0) + e.getX(1)) / 2f;
                ticAvgStartY = (e.getY(0) + e.getY(1)) / 2f;
                Logx.write(this, "tic two-finger start count=" + count
                        + " x=" + Math.round(ticAvgStartX) + " y=" + Math.round(ticAvgStartY));
            }
            return;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (ticMulti) {
                maybeTicSwipe(e);
            } else if (!ticDelegating && !ticResolved && count >= 1) {
                float dx = e.getX(0) - ticDownX;
                float dy = e.getY(0) - ticDownY;
                float slop = 12f * getResources().getDisplayMetrics().density;
                if (Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                    Logx.write(this, "tic single move delegate dx=" + Math.round(dx) + " dy=" + Math.round(dy));
                    main.removeCallbacks(ticDelegateRunnable);
                    requestTicDelegate();
                }
            }
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            if (ticMulti) maybeTicSwipe(e);
            if (ticMulti && !ticResolved) Logx.write(this, "tic pointer up multi not resolved count=" + count);
            return;
        }
        if (action == MotionEvent.ACTION_UP) {
            main.removeCallbacks(ticDelegateRunnable);
            if (ticMulti) {
                if (!ticResolved) {
                    ticResolved = true;
                    Logx.write(this, "tic multi tap consumed");
                }
            } else if (!ticDelegating && !ticResolved) {
                Logx.write(this, "tic single tap replay x=" + Math.round(ticDownX) + " y=" + Math.round(ticDownY));
                replayTicTap(ticDownX, ticDownY);
            }
            return;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            main.removeCallbacks(ticDelegateRunnable);
            Logx.write(this, "tic cancel");
        }
    }

    private void replayTicTap(float x, float y) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo target = findInteractiveAt(root, x, y, 0);
        if (target != null) {
            boolean focus = false;
            if (target.isEditable()) {
                focus = target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            }
            boolean ok = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            Logx.write(this, "tic tap node " + target.getClassName() + " ok=" + ok
                    + " focus=" + focus + " x=" + Math.round(x) + " y=" + Math.round(y));
            if (ok || focus) return;
        }
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription gd = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        ticTapReplaying = true;
        ticTapReplayAt = SystemClock.uptimeMillis();
        boolean ok = dispatchGesture(gd, new AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gestureDescription) {
                ticTapReplaying = false;
            }
            @Override public void onCancelled(GestureDescription gestureDescription) {
                ticTapReplaying = false;
            }
        }, null);
        if (!ok) ticTapReplaying = false;
        Logx.write(this, "tic tap inject ok=" + ok + " x=" + Math.round(x) + " y=" + Math.round(y));
    }

    private void maybeTicSwipe(MotionEvent e) {
        if (!ticMulti || ticResolved || e.getPointerCount() < 2) return;
        float ax = (e.getX(0) + e.getX(1)) / 2f;
        float ay = (e.getY(0) + e.getY(1)) / 2f;
        float dx = ax - ticAvgStartX;
        float dy = ay - ticAvgStartY;
        float slop = 14f * getResources().getDisplayMetrics().density;
        if (Math.max(Math.abs(dx), Math.abs(dy)) < slop) return;
        int dir = Math.abs(dx) > Math.abs(dy)
                ? (dx > 0 ? DIR_RIGHT : DIR_LEFT)
                : (dy > 0 ? DIR_DOWN : DIR_UP);
        ticResolved = true;
        main.removeCallbacks(ticDelegateRunnable);
        Logx.write(this, "tic swipe dir=" + dir + " dx=" + Math.round(dx) + " dy=" + Math.round(dy)
                + " dur=" + (SystemClock.uptimeMillis() - e.getDownTime()));
        handleSwipe(dir);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        Logx.write(this, "service unbind");
        teardown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        Logx.write(this, "service destroy");
        teardown();
        instance = null;
        super.onDestroy();
    }

    private void teardown() {
        main.removeCallbacks(ticDelegateRunnable);
        if (tic != null) {
            try {
                tic.unregisterAllCallbacks();
            } catch (Throwable ignored) {
            }
            tic = null;
        }
        if (notifier != null) notifier.cancel();
    }

    public void exitService() {
        Logx.write(this, "exit service");
        stopSelf();
    }

    private AccessibilityNodeInfo findInteractiveAt(AccessibilityNodeInfo node, float x, float y, int depth) {
        if (node == null || depth > 60) return null;
        Rect b = new Rect();
        node.getBoundsInScreen(b);
        if (!b.contains((int) x, (int) y)) return null;
        AccessibilityNodeInfo best = null;
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo c = node.getChild(i);
            AccessibilityNodeInfo found = findInteractiveAt(c, x, y, depth + 1);
            if (found != null && (best == null || area(found) < area(best))) best = found;
        }
        boolean interactive = node.isClickable() || node.isEditable() || node.isCheckable();
        if (interactive && node.isVisibleToUser()
                && (best == null || area(node) < area(best))) {
            best = node;
        }
        return best;
    }

    private long area(AccessibilityNodeInfo n) {
        Rect b = new Rect();
        n.getBoundsInScreen(b);
        return (long) b.width() * (long) b.height();
    }

    private void handleSwipe(int dir) {
        switch (dir) {
            case DIR_UP:
                handleScreenshot();
                break;
            case DIR_DOWN:
                handleText();
                break;
            case DIR_LEFT:
                handleAction();
                break;
            case DIR_RIGHT:
                handleReset();
                break;
        }
    }

    private void handleText() {
        if (busy) return;
        busy = true;
        status = "读取文字...";
        refreshUi();
        String text = readScreenText();
        Logx.write(this, "文本识别 长度=" + (text == null ? 0 : text.length()) + " " + oneLine(text, 400));
        saveLastText(text);
        if (text == null || text.length() < 30) {
            busy = false;
            Logx.write(this, "文本太少，改用截屏");
            status = "文本太少，改用截屏";
            refreshUi();
            handleScreenshot();
            return;
        }
        SolverClient.solveText(this, text, (r, err) -> onSolveDone(r, err, "文本"));
    }

    private void handleScreenshot() {
        if (busy) return;
        busy = true;
        status = "截屏识别中...";
        refreshUi();
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    Bitmap full = null;
                    HardwareBuffer buffer = null;
                    try {
                        buffer = result.getHardwareBuffer();
                        Bitmap hw = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                        if (hw != null) full = hw.copy(Bitmap.Config.ARGB_8888, false);
                    } catch (Throwable ex) {
                        Logx.write(HarnessAccessibilityService.this, "截屏转位图失败: " + ex);
                    } finally {
                        try { if (buffer != null) buffer.close(); } catch (Throwable ignored) {}
                    }
                    if (full == null) {
                        onSolveDone(null, "截屏为空", "截屏");
                        return;
                    }
                    int w = full.getWidth();
                    int h = full.getHeight();
                    int cw = Math.max(1, Math.round(w * 0.72f));
                    int ch = Math.max(1, Math.round(h * 0.72f));
                    Bitmap crop = Bitmap.createBitmap(full, (w - cw) / 2, (h - ch) / 2, cw, ch);
                    Logx.write(HarnessAccessibilityService.this, "截屏成功 " + w + "x" + h);
                    SolverClient.solveImage(HarnessAccessibilityService.this, full, crop, (r, err) -> onSolveDone(r, err, "截屏"));
                }

                @Override
                public void onFailure(int errorCode) {
                    onSolveDone(null, "截屏失败 code=" + errorCode, "截屏");
                }
            });
        } catch (Throwable ex) {
            onSolveDone(null, "截屏异常: " + ex.getMessage(), "截屏");
        }
    }

    private void onSolveDone(SolveResult r, String err, String source) {
        busy = false;
        if (err != null || r == null) {
            status = "识别失败";
            curColor = getColor(R.color.idle);
            curDots = 0;
            curQnum = 0;
            curType = "";
            curAnswer = "";
            Logx.write(this, source + " 识别失败: " + err);
            refreshUi();
            return;
        }
        Logx.write(this, source + " 结果 题目=" + r.qnum + " 类型=" + r.qtype + " 答案=" + oneLine(r.answer, 200));
        acceptResult(r);
    }

    private void acceptResult(SolveResult r) {
        current = r;
        if (r.qnum <= 0 && !"已作答".equals(r.qtype)) {
            current = null;
            resetVisual("未识别");
            refreshUi();
            return;
        }
        if ("已作答".equals(r.qtype)) {
            String letters = r.answer == null ? "" : r.answer.toUpperCase().replaceAll("[^A-G]", "");
            if (r.qnum > 0 && letters.length() > 0 && letters.length() <= 7) {
                curType = letters.length() > 1 ? "多选" : "单选";
                curColor = getColor(letters.length() > 1 ? R.color.multi : R.color.single);
                curDots = letters.length() > 1 ? letters.length() : dotsFor(letters);
                curQnum = r.qnum;
                curAnswer = r.answer;
                status = "已作答";
                refreshUi();
                return;
            }
            current = null;
            resetVisual("没有剩余题目");
            refreshUi();
            return;
        }
        curType = r.qtype;
        curQnum = r.qnum;
        curAnswer = r.answer == null ? "" : r.answer;
        if ("简答".equals(r.qtype)) {
            curColor = getColor(R.color.essay);
            curDots = 0;
        } else if ("多选".equals(r.qtype)) {
            curColor = getColor(R.color.multi);
            curDots = r.answer == null ? 0 : Math.max(1, Math.min(7, r.answer.length()));
        } else {
            curColor = getColor(R.color.single);
            curDots = dotsFor(r.answer);
        }
        status = statusOf(r);
        refreshUi();
    }

    private String statusOf(SolveResult r) {
        if (r == null) return "待机";
        if ("简答".equals(r.qtype)) return "简答 第" + r.qnum + "题";
        if ("多选".equals(r.qtype)) return "多选 第" + r.qnum + "题";
        return "单选 第" + r.qnum + "题";
    }

    private void resetVisual(String newStatus) {
        curType = "";
        curColor = getColor(R.color.idle);
        curDots = 0;
        curQnum = 0;
        curAnswer = "";
        status = newStatus;
    }

    private void handleReset() {
        current = null;
        resetVisual("待机");
        Logx.write(this, "reset");
        refreshUi();
    }

    private int dotsFor(String answer) {
        if (answer == null || answer.isEmpty()) return 0;
        char c = Character.toUpperCase(answer.charAt(0));
        if (c < 'A' || c > 'G') return 0;
        return c - 'A' + 1;
    }

    private void handleAction() {
        if (current == null) {
            setStatus("当前没有题目");
            Logx.write(this, "action: no current question");
            return;
        }
        if ("简答".equals(current.qtype)) {
            fillEssay();
        } else if ("多选".equals(current.qtype)) {
            setStatus("多选答案已直接显示");
            Logx.write(this, "action: multi answer already shown");
        } else {
            setStatus("当前题型无需动作");
            Logx.write(this, "action: type=" + current.qtype);
        }
    }

    private void fillEssay() {
        String ans = current.answer == null ? "" : current.answer;
        if (ans.isEmpty()) {
            setStatus("简答答案为空");
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo focus = root == null ? null : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus == null) focus = findEditable(root, 0);
        if (focus == null) {
            copyToClipboard(ans);
            setStatus("未找到输入框，答案已复制");
            Logx.write(this, "essay: no editable node");
            return;
        }
        try {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, ans);
            focus.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            boolean ok = focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (!ok) {
                copyToClipboard(ans);
                ok = focus.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            }
            if (ok) {
                setStatus("已填入简答");
                Logx.write(this, "essay filled len=" + ans.length());
            } else {
                copyToClipboard(ans);
                setStatus("请手动粘贴，答案已复制");
                Logx.write(this, "essay fill failed, copied");
            }
        } catch (Throwable ex) {
            copyToClipboard(ans);
            setStatus("填入失败，答案已复制");
            Logx.write(this, "essay error: " + ex);
        }
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 80) return null;
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo c = node.getChild(i);
            AccessibilityNodeInfo found = findEditable(c, depth + 1);
            if (found != null) return found;
        }
        return null;
    }

    private String textOf(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence t = node.getText();
        if (t == null || t.length() == 0) t = node.getContentDescription();
        if (t == null) return null;
        return t.toString().trim();
    }

    private String readScreenText() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "";
        StringBuilder sb = new StringBuilder();
        Set<String> seen = new HashSet<>();
        traverse(root, sb, seen, 0, true);
        if (sb.length() < 30) {
            sb.setLength(0);
            seen.clear();
            traverse(root, sb, seen, 0, false);
        }
        return sb.toString().trim();
    }

    private void traverse(AccessibilityNodeInfo node, StringBuilder sb, Set<String> seen,
                          int depth, boolean visibleOnly) {
        if (node == null || depth > 80 || sb.length() > 24000) return;
        if (!visibleOnly || node.isVisibleToUser()) {
            String s = textOf(node);
            if (s != null && !s.isEmpty()) {
                String add = s;
                if (node.isCheckable() || node.isChecked() || node.isSelected()) {
                    add = s + ((node.isChecked() || node.isSelected()) ? " [已选]" : " [未选]");
                }
                if (seen.add(add)) sb.append(add).append('\n');
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            traverse(node.getChild(i), sb, seen, depth + 1, visibleOnly);
        }
    }

    private void saveLastText(String text) {
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "last_text.txt"), false);
            try {
                out.write((text == null ? "" : text).getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("harness answer", text));
        } catch (Throwable ignored) {
        }
    }

    private void setStatus(String s) {
        status = s == null ? "" : s;
        refreshUi();
    }

    private void refreshUi() {
        main.post(() -> {
            try {
                updateNotification();
            } catch (Throwable ex) {
                Logx.write(this, "ui refresh error: " + ex);
            }
        });
    }

    private void updateNotification() {
        if (notifier == null) return;
        boolean searching = busy
                || (status != null && (status.startsWith("读取") || status.startsWith("截屏识别") || status.startsWith("正在搜索")));
        if (searching) {
            notifier.update("AnswerFlow · 正在搜索", status == null || status.isEmpty() ? "正在搜索..." : status,
                    "…", R.drawable.ic_stat_idle);
            return;
        }
        int icon = R.drawable.ic_stat_idle;
        if ("简答".equals(curType)) icon = R.drawable.ic_stat_essay;
        else if ("多选".equals(curType)) icon = R.drawable.ic_stat_multi;
        else if ("单选".equals(curType)) icon = R.drawable.ic_stat_single;
        else if ("已作答".equals(status)) icon = R.drawable.ic_stat_done;
        String title;
        if (curQnum > 0 && curType != null && !curType.isEmpty()) title = "AnswerFlow · " + curType + " 第" + curQnum + "题";
        else title = "AnswerFlow · " + (status == null || status.isEmpty() ? "待机" : status);
        String text;
        if (curQnum > 0) text = (curAnswer == null || curAnswer.isEmpty()) ? "已识别" : curAnswer;
        else text = status == null ? "待机" : status;
        if (text.length() > 80) text = text.substring(0, 80) + "…";
        String iconLabel;
        String ans = curAnswer == null ? "" : curAnswer.trim().toUpperCase().replaceAll("\\s+", "");
        if (curQnum > 0 && "简答".equals(curType)) iconLabel = "简";
        else if (curQnum > 0 && "多选".equals(curType)) iconLabel = ans.isEmpty() ? "多" : ans;
        else if (curQnum > 0 && "单选".equals(curType)) iconLabel = ans.isEmpty() ? "单" : ans.substring(0, 1);
        else if (curQnum > 0 && curType != null && !curType.isEmpty()) iconLabel = curType.substring(0, 1);
        else if (status != null && (status.contains("读取") || status.contains("截屏") || status.contains("识别"))) iconLabel = "…";
        else if (status != null && (status.contains("已作答") || status.contains("没有剩余"))) iconLabel = "✓";
        else iconLabel = "待";
        notifier.update(title, text, iconLabel, icon);
    }

    public static void setGestureEditing(boolean editing) {
        gestureEditing = editing;
        HarnessAccessibilityService s = instance;
        if (s != null) s.applyGestureEditing(editing);
    }

    private void applyGestureEditing(boolean editing) {
        Logx.write(this, "gesture editing=" + editing);
        applyPassthroughRegion();
    }

    public void applyGestureArea() {
        float[] rect = Config.gestureRect(this);
        Logx.write(this, "gesture area x=" + Math.round(rect[0]) + " y=" + Math.round(rect[1])
                + " w=" + Math.round(rect[2]) + " h=" + Math.round(rect[3]));
        applyPassthroughRegion();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyGestureArea();
    }

    private String oneLine(String s, int max) {
        if (s == null) return "";
        String v = s.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        return v.length() > max ? v.substring(0, max) : v;
    }
}
