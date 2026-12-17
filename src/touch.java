package com.cv.Chuzzle2;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.KeyEvent;
import android.app.Application;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class touch implements Application.ActivityLifecycleCallbacks {
    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void exit(Activity activity) {
        int alt = KeyEvent.KEYCODE_ALT_LEFT;
        int close = KeyEvent.KEYCODE_F4;
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, alt));
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, close));
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, close));
        activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, alt));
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
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                    new AlertDialog.Builder(activity).setMessage("exit the game?")
                        .setNeutralButton("resolution", (dialog, which) -> display.choose(activity))
                        .setNegativeButton("resume", null)
                        .setPositiveButton("exit", (dialog, which) -> view.post(() -> exit(activity))).show();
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

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
