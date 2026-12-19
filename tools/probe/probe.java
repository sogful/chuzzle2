package com.cv.probe;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Process;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class probe {
    private final EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
    private final int[] texture = new int[1];
    private final Map<String, Integer> deferred = new TreeMap<>();
    private final Map<String, Integer> codecs = new TreeMap<>();
    private final ByteBuffer sample = ByteBuffer.allocateDirect(65536);
    private int images, audio, failures, limit, largest;
    private long decoded;
    private String biggest;

    /*//////////////////////////////////////////////////////////////////////*/

    private void graphics() {
        int[] count = new int[1];
        int[] options = {EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE};
        EGLConfig[] config = new EGLConfig[1];
        if (!EGL14.eglInitialize(display, null, 0, null, 0)
                || !EGL14.eglChooseConfig(display, options, 0, config, 0, 1, count, 0)
                || count[0] == 0) throw new IllegalStateException("No offscreen GLES 2 config");
        EGLContext context = EGL14.eglCreateContext(display, config[0], EGL14.EGL_NO_CONTEXT,
            new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        EGLSurface buffer = EGL14.eglCreatePbufferSurface(display, config[0],
            new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(display, buffer, buffer, context))
            throw new IllegalStateException("Could not bind offscreen GLES context");
        EGL14.eglDestroySurface(display, buffer);
        EGL14.eglDestroyContext(display, context);
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, count, 0);
        limit = count[0];
        System.out.println(GLES20.glGetString(GLES20.GL_RENDERER) + " texture limit " + limit);
    }

    private void image(File file) throws IOException {
        Bitmap bitmap = BitmapFactory.decodeFile(file.getPath());
        if (bitmap == null) throw new IOException("Image decode failed");
        try {
            if (Math.max(bitmap.getWidth(), bitmap.getHeight()) > limit)
                throw new IOException("Texture exceeds device limit");
            GLES20.glGenTextures(1, texture, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
            int error = GLES20.glGetError();
            if (error != GLES20.GL_NO_ERROR) throw new IOException("Texture upload failed " + error);
            int bytes = bitmap.getAllocationByteCount();
            decoded += bytes;
            if (bytes > largest) {
                largest = bytes;
                biggest = file.getName() + " " + bitmap.getWidth() + "x" + bitmap.getHeight();
            }
            images++;
        } finally {
            GLES20.glDeleteTextures(1, texture, 0);
            bitmap.recycle();
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private void sound(File file, MediaCodecList decoders) throws IOException {
        MediaExtractor stream = new MediaExtractor();
        try (FileInputStream input = new FileInputStream(file)) {
            stream.setDataSource(input.getFD());
            for (int i = 0; i < stream.getTrackCount(); i++) {
                MediaFormat format = stream.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                String decoder = decoders.findDecoderForFormat(format);
                if (decoder == null) throw new IOException("Missing decoder for " + mime);
                stream.selectTrack(i);
                sample.clear();
                if (stream.readSampleData(sample, 0) <= 0) throw new IOException("Empty audio track");
                codecs.merge(decoder, 1, Integer::sum);
                audio++;
                return;
            }
            throw new IOException("Missing audio track");
        } finally {
            stream.release();
        }
    }

    private void scan(File dir, MediaCodecList decoders) throws IOException {
        File[] entries = dir.listFiles();
        if (entries == null) throw new IOException("Cannot read " + dir);
        for (File file : entries) {
            if (java.nio.file.Files.isSymbolicLink(file.toPath())) continue;
            if (file.isDirectory()) {
                scan(file, decoders);
                continue;
            }
            String name = file.getName().toLowerCase(Locale.ROOT);
            String ext = name.substring(name.lastIndexOf('.') + 1);
            try {
                switch (ext) {
                    case "png": case "jpg": case "jpeg": image(file); break;
                    case "ogg": sound(file, decoders); break;
                    default: deferred.merge(ext, 1, Integer::sum);
                }
            } catch (IOException | RuntimeException error) {
                failures++;
                System.err.println(file + " " + error);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("Supply one asset directory");
        System.out.println(System.getProperty("os.arch") + " bits=" + (Process.is64Bit() ? 64 : 32));
        probe test = new probe();
        try {
            test.graphics();
            test.scan(new File(args[0]), new MediaCodecList(MediaCodecList.REGULAR_CODECS));
            GLES20.glFinish();
            System.out.println("uploaded=" + test.images + " total bytes=" + test.decoded);
            System.out.println("largest=" + test.biggest + " bytes=" + test.largest);
            System.out.println("audio headers and first packets=" + test.audio + " " + test.codecs);
            System.out.println("untested=" + test.deferred);
            if (test.failures != 0 || test.images == 0 || test.audio == 0)
                throw new IOException("Incomplete scan, failures=" + test.failures);
        } finally {
            EGL14.eglMakeCurrent(test.display, EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglTerminate(test.display);
        }
    }
}
