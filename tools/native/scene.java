package com.cv.media;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class scene implements GLSurfaceView.Renderer {
    private final Consumer<String> report;
    private final float[] px = new float[32], py = new float[32];
    private final long[] release = new long[32];
    private final int[] palette = {0xff68ead9, 0xffa198ff, 0xffff9079, 0xffffd375};
    private final long[] intervals = new long[256];
    private batch sprites;
    private int texture, width, height, frames;
    private long start, last;

    scene(Consumer<String> report) {
        this.report = report;
    }

    synchronized void point(int id, int action, float x, float y, long time) {
        if (id < 0 || id >= px.length) return;
        px[id] = x;
        py[id] = y;
        release[id] = action == MotionEvent.ACTION_CANCEL ? 0
            : action == MotionEvent.ACTION_UP ? time : Long.MAX_VALUE;
    }

    synchronized void reset() {
        Arrays.fill(release, 0);
        start = last = frames = 0;
    }

    /*//////////////////////////////////////////////////////////////////////*/

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        sprites = new batch();
        Bitmap atlas = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(atlas);
        Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
        brush.setColor(0xffffffff);
        canvas.drawCircle(32, 32, 30, brush);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(3);
        canvas.drawCircle(96, 32, 29, brush);
        texture = sprites.upload(atlas);
        atlas.recycle();
        Log.i("cvmedia", GLES20.glGetString(GLES20.GL_RENDERER) + " " + System.getProperty("os.arch"));
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        width = w;
        height = h;
        GLES20.glViewport(0, 0, w, h);
        reset();
    }

    private synchronized void contacts(long now) {
        for (int i = 0; i < release.length; i++) {
            if (release[i] == 0) continue;
            long age = Math.max(0, now - release[i]);
            if (age >= 600) continue;
            float size = height * (0.15f + age * 0.0004f);
            int color = (255 - (int)(age * 255 / 600)) << 24 | 0xffffff;
            sprites.draw(px[i] * width - size / 2, py[i] * height - size / 2,
                size, size, 0.5f, 0, 1, 1, color);
        }
    }

    @Override public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        if (start == 0) start = last = now;
        else intervals[frames++] = now - last;
        last = now;
        GLES20.glClearColor(0.035f, 0.055f, 0.13f, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        sprites.begin(texture, width, height);
        double phase = SystemClock.uptimeMillis() * 0.00035;
        for (int i = 0; i < 512; i++) {
            double angle = i * 2.399963 + phase * (1 + i % 3 * 0.16);
            float radius = (float)Math.sqrt((i + 1) / 512f);
            float size = height * (0.009f + (i % 9) * 0.002f);
            float x = width * (0.5f + 0.46f * radius * (float)Math.cos(angle));
            float y = height * (0.5f + 0.46f * radius * (float)Math.sin(angle));
            float u = i % 5 == 0 ? 0.5f : 0;
            sprites.draw(x - size / 2, y - size / 2, size, size, u, 0, u + 0.5f, 1, palette[i % 4]);
        }
        contacts(SystemClock.uptimeMillis());
        sprites.end();
        if (now - start >= 2000000000L || frames == intervals.length) {
            Arrays.sort(intervals, 0, frames);
            report.accept(String.format(Locale.ROOT, "512 sprites    %.1f fps    p95 %.1f ms",
                frames * 1e9 / (now - start), intervals[(frames * 95 - 1) / 100] / 1e6));
            start = now;
            frames = 0;
        }
    }
}
