package com.cv.media;

import android.app.Activity;
import android.graphics.Color;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;

public final class check extends Activity implements Choreographer.FrameCallback {
    private final sound effects = new sound();
    private GLSurfaceView surface;
    private scene stage;
    private TextView status;
    private long next;
    private int touches;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        FrameLayout root = new FrameLayout(this);
        surface = new GLSurfaceView(this);
        surface.setEGLContextClientVersion(2);
        stage = new scene(this::report);
        surface.setRenderer(stage);
        surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        root.addView(surface);
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        status.setPadding(pad, pad, pad, pad);
        status.setText("touch or drag to test");
        root.addView(status, -2, -2);
        setContentView(root);
        effects.load(new File(getFilesDir(), "test.ogg"));
        pointers input = new pointers((id, action, x, y, time) -> {
            if (action == MotionEvent.ACTION_DOWN) {
                touches++;
                effects.play();
            }
            if (action != MotionEvent.ACTION_MOVE)
                Log.i("cvmedia", "pointer " + id + " action=" + action + " at " + x + " " + y);
            stage.point(id, action, x, y, time);
        });
        surface.setOnTouchListener((view, event) -> input.accept(event, view.getWidth(), view.getHeight()));
    }

    private void report(String result) {
        Log.i("cvmedia", result);
        runOnUiThread(() -> status.setText(result + "\n" + touches + " touches"));
    }

    @Override public void doFrame(long time) {
        if (time + 1000000 >= next) {
            surface.requestRender();
            next = (next == 0 || time - next >= 16666667L ? time : next) + 16666667L;
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onResume() {
        super.onResume();
        next = 0;
        surface.onResume();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onPause() {
        Choreographer.getInstance().removeFrameCallback(this);
        effects.pause();
        surface.onPause();
        stage.reset();
        super.onPause();
    }

    @Override protected void onDestroy() {
        effects.close();
        super.onDestroy();
    }
}
