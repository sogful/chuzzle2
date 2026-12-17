package com.cv.Chuzzle2;

import android.app.Activity;
import android.view.KeyEvent;
import android.app.Application;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class touch implements Application.ActivityLifecycleCallbacks {
    private boolean dirty;
    private long requested;

    private void save(Activity activity) {
        if (!dirty || activity.isFinishing()) return;
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12));
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F12));
        requested = android.os.SystemClock.uptimeMillis();
        dirty = false;
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    @Override public void onActivityResumed(Activity activity) {
        if (!activity.getClass().getName().equals("com.winlator.XServerDisplayActivity")) return;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.view.WindowManager.LayoutParams layout = activity.getWindow().getAttributes();
            layout.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30
                ? android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            activity.getWindow().setAttributes(layout);
        }
        try {
            View pad = (View)field(activity, "touchpadView");
            Object server = field(activity, "xServer");
            float[] transform = (float[])field(pad, "xform");
            Class<?> button = Class.forName("com.winlator.xserver.Pointer$Button");
            Object left = button.getField("BUTTON_LEFT").get(null);
            Method move = server.getClass().getMethod("injectPointerMove", int.class, int.class);
            Method down = server.getClass().getMethod("injectPointerButtonPress", button);
            Method up = server.getClass().getMethod("injectPointerButtonRelease", button);
            pad.setFocusableInTouchMode(true);
            pad.requestFocus();
            pad.setOnKeyListener((view, code, event) -> {
                if (code != KeyEvent.KEYCODE_BACK) return false;
                if (event.getRepeatCount() == 0) {
                    activity.dispatchKeyEvent(new KeyEvent(event.getAction(), KeyEvent.KEYCODE_ESCAPE));
                }
                return true;
            });
            pad.setOnTouchListener(new View.OnTouchListener() {
                int active = -1;

                @Override public boolean onTouch(View view, MotionEvent event) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) active = event.getPointerId(0);
                    int index = event.findPointerIndex(active);
                    try {
                        if (index >= 0 && action != MotionEvent.ACTION_CANCEL) {
                            float x = event.getX(index);
                            float y = event.getY(index);
                            move.invoke(server, (int)(transform[0] * x + transform[2] * y + transform[4]),
                                (int)(transform[1] * x + transform[3] * y + transform[5]));
                            if (action == MotionEvent.ACTION_DOWN) down.invoke(server, left);
                        }
                        if (active >= 0 && (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP ||
                                (action == MotionEvent.ACTION_POINTER_UP && index == event.getActionIndex()))) {
                            active = -1;
                            up.invoke(server, left);
                            dirty = true;
                        }
                    } catch (Exception error) {
                        android.util.Log.e("Chuzzle", "touch failed", error);
                    }
                    return true;
                }
            });
        } catch (Exception error) {
            android.util.Log.e("Chuzzle", "touch setup failed", error);
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        if (!activity.getClass().getName().equals("com.winlator.XServerDisplayActivity")) return;
        // if (activity.getIntent().getBooleanExtra("portrait", false)) {
            // activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        // }
        activity.getWindow().getDecorView().getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (!focused) save(activity);
        });
    }
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {
        if (!activity.getClass().getName().equals("com.winlator.XServerDisplayActivity")) return;
        save(activity);
        // the guest is suspended as soon as this callback returns
        long remaining = requested + 160 - android.os.SystemClock.uptimeMillis();
        if (remaining > 0) android.os.SystemClock.sleep(remaining);
    }
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
