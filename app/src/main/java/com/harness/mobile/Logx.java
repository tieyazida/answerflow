package com.harness.mobile;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Logx {
    private static final Object GATE = new Object();
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private Logx() {}

    public static void write(Context c, String msg) {
        android.util.Log.i("HarnessMobile", msg);
        if (c == null) return;
        synchronized (GATE) {
            try {
                File f = new File(c.getFilesDir(), "harness.log");
                if (f.exists() && f.length() > 1024 * 1024) {
                    File old = new File(c.getFilesDir(), "harness.log.1");
                    if (old.exists()) old.delete();
                    f.renameTo(old);
                }
                String line = FMT.format(new Date()) + " " + msg + "\n";
                FileOutputStream out = new FileOutputStream(f, true);
                try {
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                } finally {
                    out.close();
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
