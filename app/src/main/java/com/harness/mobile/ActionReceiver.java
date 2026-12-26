package com.harness.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ActionReceiver extends BroadcastReceiver {
    public static final String ACTION_EXIT = "com.harness.mobile.EXIT";

    @Override
    public void onReceive(Context context, Intent intent) {
        HarnessAccessibilityService svc = HarnessAccessibilityService.getInstance();
        if (svc == null) return;
        String action = intent == null ? null : intent.getAction();
        if (ACTION_EXIT.equals(action)) svc.exitService();
    }
}
