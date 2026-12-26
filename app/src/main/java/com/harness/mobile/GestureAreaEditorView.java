package com.harness.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

public class GestureAreaEditorView extends View {
    public interface OnRectChangedListener {
        void onRectChanged(float x, float y, float w, float h);
    }

    private final float density;
    private final float[] screen;
    private float[] rect;
    private float scale = 0f;
    private float contentLeft = 0f;
    private float contentTop = 0f;
    private int mode = 0; // 0 none, 1 move, 2 resize
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY;
    private float[] startRect;
    private OnRectChangedListener listener;

    private final Paint phoneFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint phoneStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rectFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rectStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF phoneRect = new RectF();
    private final RectF zoneRect = new RectF();
    private final RectF blockRect = new RectF();

    public GestureAreaEditorView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        screen = Config.screenDp(context);
        rect = Config.gestureRect(context);

        phoneFill.setColor(0xFFFFFFFF);
        phoneStroke.setStyle(Paint.Style.STROKE);
        phoneStroke.setStrokeWidth(dp(1));
        phoneStroke.setColor(0xFFD8D8D8);
        rectFill.setColor(0x3307C160);
        rectStroke.setStyle(Paint.Style.STROKE);
        rectStroke.setStrokeWidth(dp(2));
        rectStroke.setColor(0xFF07C160);
        handleFill.setColor(0xFF07C160);
        handleStroke.setStyle(Paint.Style.STROKE);
        handleStroke.setStrokeWidth(dp(2));
        handleStroke.setColor(0xFFFFFFFF);
        labelPaint.setColor(0xFF07A152);
        labelPaint.setTextSize(12f * density);
        labelPaint.setFakeBoldText(true);
        hintPaint.setColor(0xFF8C8C8C);
        hintPaint.setTextSize(12f * density);
        blockPaint.setColor(0xFFF2F2F2);
    }

    public void setOnRectChangedListener(OnRectChangedListener l) { listener = l; }

    public float[] getRect() { return rect.clone(); }

    public void resetDefault() {
        rect = Config.defaultGestureRect(getContext());
        invalidate();
        notifyChanged();
    }

    private float dp(float v) { return v * density; }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float pad = dp(8);
        scale = Math.min((w - 2 * pad) / screen[0], (h - 2 * pad) / screen[1]);
        if (scale <= 0) return;
        float contentW = screen[0] * scale;
        float contentH = screen[1] * scale;
        contentLeft = (w - contentW) / 2f;
        contentTop = (h - contentH) / 2f;

        phoneRect.set(contentLeft, contentTop, contentLeft + contentW, contentTop + contentH);
        float phoneRadius = 20f * scale;
        canvas.drawRoundRect(phoneRect, phoneRadius, phoneRadius, phoneFill);
        canvas.drawRoundRect(phoneRect, phoneRadius, phoneRadius, phoneStroke);

        // A few subtle mock page blocks so the hidden zone is easy to place.
        float inset = 14f * scale;
        float left = contentLeft + inset;
        float right = contentLeft + contentW - inset;
        float radius = 8f * scale;
        blockRect.set(left, contentTop + 42f * scale, right, contentTop + 94f * scale);
        canvas.drawRoundRect(blockRect, radius, radius, blockPaint);
        blockRect.set(left, contentTop + 110f * scale, right, contentTop + 166f * scale);
        canvas.drawRoundRect(blockRect, radius, radius, blockPaint);
        blockRect.set(left, contentTop + 182f * scale, right, contentTop + 238f * scale);
        canvas.drawRoundRect(blockRect, radius, radius, blockPaint);

        rectFill.setColor(mode == 0 ? 0x3307C160 : 0x5507C160);
        float rx = contentLeft + rect[0] * scale;
        float ry = contentTop + rect[1] * scale;
        float rw = rect[2] * scale;
        float rh = rect[3] * scale;
        zoneRect.set(rx, ry, rx + rw, ry + rh);
        float zoneRadius = Math.max(dp(4), 12f * scale);
        canvas.drawRoundRect(zoneRect, zoneRadius, zoneRadius, rectFill);
        canvas.drawRoundRect(zoneRect, zoneRadius, zoneRadius, rectStroke);

        String dims = Math.round(rect[2]) + " × " + Math.round(rect[3]);
        canvas.drawText(dims, rx + dp(8), ry + dp(20), labelPaint);

        float hx = rx + rw, hy = ry + rh;
        canvas.drawCircle(hx, hy, dp(12), handleFill);
        canvas.drawCircle(hx, hy, dp(12), handleStroke);
        canvas.drawCircle(hx, hy, dp(4), handleStroke);

        canvas.drawText("白色框为屏幕预览，绿色区域为隐藏手势区", contentLeft,
                Math.min(h - dp(4), contentTop + contentH + dp(18)), hintPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (scale <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                activePointerId = e.getPointerId(0);
                float sx = (e.getX() - contentLeft) / scale;
                float sy = (e.getY() - contentTop) / scale;
                downX = sx;
                downY = sy;
                startRect = rect.clone();
                float hx = rect[0] + rect[2];
                float hy = rect[1] + rect[3];
                float handleTol = dp(34) / scale;
                float edgeTol = dp(14) / scale;
                if (Math.hypot(sx - hx, sy - hy) <= handleTol) {
                    mode = 2;
                } else if (sx >= rect[0] - edgeTol && sx <= hx + edgeTol
                        && sy >= rect[1] - edgeTol && sy <= hy + edgeTol) {
                    mode = 1;
                } else {
                    mode = 0;
                    activePointerId = MotionEvent.INVALID_POINTER_ID;
                    return false;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                return mode != 0;
            case MotionEvent.ACTION_MOVE: {
                if (mode == 0) return false;
                int idx = e.findPointerIndex(activePointerId);
                if (idx < 0) return false;
                float sx = (e.getX(idx) - contentLeft) / scale;
                float sy = (e.getY(idx) - contentTop) / scale;
                float dx = sx - downX;
                float dy = sy - downY;
                float x = startRect[0], y = startRect[1], w = startRect[2], h = startRect[3];
                if (mode == 1) {
                    x = clamp(x + dx, 0f, Math.max(0f, screen[0] - w));
                    y = clamp(y + dy, 0f, Math.max(0f, screen[1] - h));
                } else {
                    w = clamp(w + dx, Config.MIN_W_DP, Math.max(Config.MIN_W_DP, screen[0] - x));
                    h = clamp(h + dy, Config.MIN_H_DP, Math.max(Config.MIN_H_DP, screen[1] - y));
                }
                rect = new float[]{x, y, w, h};
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (mode == 0) return false;
                int upIdx = e.getActionIndex();
                if (e.getPointerId(upIdx) == activePointerId) finishDrag();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mode == 0) return false;
                finishDrag();
                return true;
            }
            default:
                return super.onTouchEvent(e);
        }
    }

    private void finishDrag() {
        mode = 0;
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        invalidate();
        notifyChanged();
    }

    private void notifyChanged() {
        if (listener != null) listener.onRectChanged(rect[0], rect[1], rect[2], rect[3]);
    }
}
