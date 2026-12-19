package com.cv.runtime.check;

import android.app.Activity;
import android.content.Context;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import java.io.File;

public final class screen extends Activity {
    private Object endpoint;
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
            Object display = server.getConstructor(info).newInstance(size);
            view = (GLSurfaceView) type("widget.XServerView").getConstructor(Context.class, server)
                .newInstance(this, display);
            Object gl = view.getClass().getMethod("getRenderer").invoke(view);
            server.getMethod("setRenderer", renderer).invoke(display, gl);
            renderer.getMethod("setCursorVisible", boolean.class).invoke(gl, false);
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

    @Override protected void onPause() {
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
