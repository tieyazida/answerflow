package com.harness.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;

public class StatusNotifier {
    public static final String CHANNEL_ID = "harness_status_v2";
    public static final int NOTIFY_ID = 1001;
    private final Context ctx;
    private final NotificationManager nm;

    public StatusNotifier(Context ctx) {
        this.ctx = ctx;
        this.nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    public void init() {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "AnswerFlow 状态", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("状态栏显示答案/题型文字，通知内显示完整答案");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    public boolean areEnabled() {
        try {
            return nm.areNotificationsEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void update(String title, String text, String iconLabel, int iconRes) {
        try {
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openPi = PendingIntent.getActivity(ctx, 1, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

            Intent exit = new Intent(ctx, ActionReceiver.class);
            exit.setAction(ActionReceiver.ACTION_EXIT);
            PendingIntent exitPi = PendingIntent.getBroadcast(ctx, 3, exit,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

            Icon small = (iconLabel != null && !iconLabel.trim().isEmpty())
                    ? makeTextIcon(iconLabel.trim())
                    : Icon.createWithResource(ctx, iconRes);
            Notification.Builder b = new Notification.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(small)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(openPi)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_SERVICE)
                    .setColor(ctx.getColor(R.color.brand))
                    .addAction(new Notification.Action.Builder(
                            Icon.createWithResource(ctx, R.drawable.ic_stat_exit),
                            "退出", exitPi).build());
            nm.notify(NOTIFY_ID, b.build());
        } catch (Throwable ex) {
            Logx.write(ctx, "通知更新失败: " + ex.getMessage());
        }
    }

    private Icon makeTextIcon(String label) {
        int size = 96;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        int len = label.length();
        float textSize;
        if (len <= 1) textSize = 78f;
        else if (len == 2) textSize = 58f;
        else if (len == 3) textSize = 42f;
        else if (len == 4) textSize = 32f;
        else if (len == 5) textSize = 26f;
        else if (len == 6) textSize = 22f;
        else textSize = 19f;
        p.setTextSize(textSize);
        float measured = p.measureText(label);
        float maxWidth = size * 0.92f;
        if (measured > maxWidth) {
            textSize = textSize * maxWidth / measured;
            p.setTextSize(textSize);
        }
        Rect bounds = new Rect();
        p.getTextBounds(label, 0, len, bounds);
        float baseline = size / 2f - bounds.exactCenterY();
        canvas.drawText(label, size / 2f, baseline, p);
        return Icon.createWithBitmap(bmp);
    }

    public void cancel() {
        try {
            nm.cancel(NOTIFY_ID);
        } catch (Throwable ignored) {
        }
    }
}
