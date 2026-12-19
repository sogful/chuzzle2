package com.cv.media;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

public final class exercise extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Activity activity = null;
        int code = Activity.RESULT_CANCELED;
        try {
            Intent launch = new Intent(getTargetContext(), check.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity = startActivitySync(launch);
            waitForIdleSync();
            SystemClock.sleep(2500);
            View view = activity.getWindow().getDecorView();
            int w = view.getWidth(), h = view.getHeight();
            if (!activity.hasWindowFocus() || w <= 0 || h <= 0)
                throw new IllegalStateException("Check activity has no focus");
            long start = SystemClock.uptimeMillis();
            for (int i = 0; i <= 20; i++) {
                int action = i == 0 ? MotionEvent.ACTION_DOWN
                    : i == 20 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
                MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                    w * (0.25f + i / 40f), h * 0.5f, 0);
                try {
                    runOnMainSync(() -> {
                        if (!view.dispatchTouchEvent(event)) throw new IllegalStateException("Unhandled input");
                    });
                } finally {
                    event.recycle();
                }
                SystemClock.sleep(20);
            }
            SystemClock.sleep(3600);
            result.putString("arch", System.getProperty("os.arch"));
            code = Activity.RESULT_OK;
        } catch (RuntimeException error) {
            result.putString("error", error.toString());
        } finally {
            if (activity != null) runOnMainSync(activity::finish);
            finish(code, result);
        }
    }
}
