package com.cv.media;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import java.nio.ByteBuffer;

public final class verify {
    private static void pixel(int x, int y, int r, int g, int b) {
        ByteBuffer data = ByteBuffer.allocateDirect(4);
        GLES20.glReadPixels(x, 7 - y, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, data);
        int error = GLES20.glGetError();
        int red = data.get(0) & 255, green = data.get(1) & 255, blue = data.get(2) & 255;
        if (error != 0 || Math.abs(red - r) > 2 || Math.abs(green - g) > 2 || Math.abs(blue - b) > 2)
            throw new AssertionError(x + "," + y + " got " + red + " " + green + " " + blue + " error " + error);
    }

    private static void render() {
        GLES20.glViewport(0, 0, 8, 8);
        GLES20.glClearColor(0, 0, 1, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        try (batch sprites = new batch()) {
            Bitmap atlas = Bitmap.createBitmap(new int[]{0xffff0000, 0xffffffff, 0xff00ff00, 0x80ff0000},
                2, 2, Bitmap.Config.ARGB_8888);
            int texture = sprites.upload(atlas);
            atlas.recycle();
            sprites.begin(texture, 8, 8);
            for (int i = 0; i < 2048; i++)
                sprites.draw(0, 0, 2, 2, .25f, .25f, .25f, .25f, 0xffffffff);
            sprites.draw(0, 4, 2, 2, .25f, .75f, .25f, .75f, 0xffffffff);
            sprites.draw(4, 0, 2, 2, .75f, .25f, .75f, .25f, 0x8000ff00);
            sprites.draw(4, 4, 2, 2, .75f, .75f, .75f, .75f, 0xffffffff);
            sprites.end();
            pixel(0, 0, 255, 0, 0);
            pixel(0, 4, 0, 255, 0);
            pixel(4, 0, 0, 128, 127);
            pixel(4, 4, 128, 0, 127);
            pixel(7, 7, 0, 0, 255);
            GLES20.glDeleteTextures(1, new int[]{texture}, 0);
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    public static void main(String[] args) {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] options = {EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] config = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglInitialize(display, null, 0, null, 0)
                || !EGL14.eglChooseConfig(display, options, 0, config, 0, 1, count, 0)
                || count[0] == 0) throw new IllegalStateException("Missing GLES 2 config");
        EGLContext context = EGL14.eglCreateContext(display, config[0], EGL14.EGL_NO_CONTEXT,
            new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        EGLSurface buffer = EGL14.eglCreatePbufferSurface(display, config[0],
            new int[]{EGL14.EGL_WIDTH, 8, EGL14.EGL_HEIGHT, 8, EGL14.EGL_NONE}, 0);
        try {
            if (!EGL14.eglMakeCurrent(display, buffer, buffer, context))
                throw new IllegalStateException("Could not bind offscreen context");
            render();
            System.out.println(System.getProperty("os.arch") + " passed texture, alpha and batch checks");
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, buffer);
            EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
        }
    }
}
