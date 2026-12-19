package com.cv.runtime.check;

import android.app.Activity;
import android.content.Context;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.WindowManager;
import java.lang.reflect.Method;
import java.io.File;

public final class screen extends Activity {
    private Object endpoint, display, left, escape;
    private Method move, press, release, keydown, keyup;
    private int pointer = -1;
    private GLSurfaceView view;

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("com.winlator." + name);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            Class<?> info = type("xserver.ScreenInfo");
            Class<?> server = type("xserver.XServer");
            Class<?> socket = type("xconnector.UnixSocketConfig");
            Class<?> renderer = type("renderer.GLRenderer");
            Class<?> component = type("xenvironment.components.XServerComponent");
            Object size = info.getConstructor(String.class).newInstance("1280x720");
            display = server.getConstructor(info).newInstance(size);
            view = (GLSurfaceView) type("widget.XServerView").getConstructor(Context.class, server)
                .newInstance(this, display);
            Object gl = view.getClass().getMethod("getRenderer").invoke(view);
            server.getMethod("setRenderer", renderer).invoke(display, gl);
            renderer.getMethod("setCursorVisible", boolean.class).invoke(gl, false);
            Class<?> button = type("xserver.Pointer$Button");
            Class<?> key = type("xserver.XKeycode");
            left = button.getField("BUTTON_LEFT").get(null);
            escape = key.getField("KEY_ESC").get(null);
            move = server.getMethod("injectPointerMove", int.class, int.class);
            press = server.getMethod("injectPointerButtonPress", button);
            release = server.getMethod("injectPointerButtonRelease", button);
            keydown = server.getMethod("injectKeyPress", key);
            keyup = server.getMethod("injectKeyRelease", key);
            view.setOnTouchListener((target, event) -> touch(event));
            setContentView(view);
            String root = new File(getApplicationInfo().dataDir, "assets").getPath();
            Object path = socket.getMethod("createSocket", String.class, String.class)
                .invoke(null, root, "/tmp/.X11-unix/X0");
            endpoint = component.getConstructor(server, socket).newInstance(display, path);
            component.getMethod("start").invoke(endpoint);
            Log.i("cvdisplay", "Display started");
        } catch (Exception | LinkageError error) {
            Log.e("cvdisplay", "Display failed", error);
            finish();
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private void lift() {
        if (pointer < 0) return;
        pointer = -1;
        try {
            release.invoke(display, left);
        } catch (ReflectiveOperationException error) {
            Log.e("cvdisplay", "Pointer release failed", error);
        }
    }

    private boolean touch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL) {
            lift();
            return true;
        }
        int index = action == MotionEvent.ACTION_DOWN ? 0 : event.findPointerIndex(pointer);
        if (index < 0) return true;
        if (action == MotionEvent.ACTION_POINTER_DOWN) return true;
        if (action == MotionEvent.ACTION_POINTER_UP && event.getActionIndex() != index) return true;
        float scale = Math.min(view.getWidth() / 1280f, view.getHeight() / 720f);
        if (scale <= 0) return false;
        float x = (event.getX(index) - view.getWidth() / 2f) / scale + 640;
        float y = (event.getY(index) - view.getHeight() / 2f) / scale + 360;
        if (action == MotionEvent.ACTION_DOWN && (x < 0 || y < 0 || x >= 1280 || y >= 720)) return false;
        try {
            move.invoke(display, Math.min(1279, Math.max(0, (int)x)), Math.min(719, Math.max(0, (int)y)));
            if (action == MotionEvent.ACTION_DOWN) {
                pointer = event.getPointerId(index);
                press.invoke(display, left);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                lift();
            }
        } catch (ReflectiveOperationException error) {
            lift();
            Log.e("cvdisplay", "Pointer input failed", error);
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (keydown == null || keyup == null) {
            super.onBackPressed();
            return;
        }
        try {
            keydown.invoke(display, escape);
            keyup.invoke(display, escape);
        } catch (ReflectiveOperationException error) {
            Log.e("cvdisplay", "Escape input failed", error);
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    @Override protected void onPause() {
        lift();
        if (view != null) view.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (view != null) view.onResume();
    }

    @Override protected void onDestroy() {
        if (endpoint != null) {
            try {
                endpoint.getClass().getMethod("stop").invoke(endpoint);
            } catch (Exception error) {
                Log.w("cvdisplay", "Display cleanup failed", error);
            }
        }
        super.onDestroy();
    }
}
