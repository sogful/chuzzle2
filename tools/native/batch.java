package com.cv.media;

import android.graphics.Bitmap;
import android.opengl.GLUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import static android.opengl.GLES20.*;

final class batch implements AutoCloseable {
    private static final int capacity = 2048;
    private static final int stride = 20;
    private final ByteBuffer vertices = ByteBuffer.allocateDirect(capacity * 4 * stride)
        .order(ByteOrder.nativeOrder());
    private final int[] buffers = new int[2];
    private final int[] name = new int[1];
    private final int program;
    private final int scale;
    private final int image;
    private int count;

    /*//////////////////////////////////////////////////////////////////////*/

    batch() {
        int[] range = new int[2];
        int[] bits = new int[1];
        glGetShaderPrecisionFormat(GL_FRAGMENT_SHADER, GL_HIGH_FLOAT, range, 0, bits, 0);
        String precision = bits[0] > 0 ? "highp" : "mediump";
        String shared = "varying " + precision + " vec2 uv; varying lowp vec4 tint;\n";
        int vertex = shader(GL_VERTEX_SHADER, shared
            + "attribute vec4 point; attribute vec4 color; uniform vec2 scale;\n"
            + "void main() { uv = point.zw; tint = color;\n"
            + "gl_Position = vec4(point.xy * scale + vec2(-1.0, 1.0), 0.0, 1.0); }");
        int fragment = shader(GL_FRAGMENT_SHADER, shared
            + "uniform lowp sampler2D image;\n"
            + "void main() { gl_FragColor = texture2D(image, uv) * tint; }");
        program = glCreateProgram();
        glAttachShader(program, vertex);
        glAttachShader(program, fragment);
        glBindAttribLocation(program, 0, "point");
        glBindAttribLocation(program, 1, "color");
        glLinkProgram(program);
        glDeleteShader(vertex);
        glDeleteShader(fragment);
        glGetProgramiv(program, GL_LINK_STATUS, name, 0);
        if (name[0] == 0) {
            String error = glGetProgramInfoLog(program);
            glDeleteProgram(program);
            throw new IllegalStateException(error);
        }
        scale = glGetUniformLocation(program, "scale");
        image = glGetUniformLocation(program, "image");

        ShortBuffer indices = ByteBuffer.allocateDirect(capacity * 6 * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer();
        for (int i = 0; i < capacity * 4; i += 4) {
            indices.put((short)i).put((short)(i + 1)).put((short)(i + 2));
            indices.put((short)i).put((short)(i + 2)).put((short)(i + 3));
        }
        indices.flip();
        glGenBuffers(2, buffers, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices.remaining() * 2, indices, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    private static int shader(int type, String source) {
        int id = glCreateShader(type);
        glShaderSource(id, source);
        glCompileShader(id);
        int[] status = new int[1];
        glGetShaderiv(id, GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            String error = glGetShaderInfoLog(id);
            glDeleteShader(id);
            throw new IllegalStateException(error);
        }
        return id;
    }

    /*//////////////////////////////////////////////////////////////////////*/

    int upload(Bitmap bitmap) {
        if (bitmap.hasAlpha() && !bitmap.isPremultiplied())
            throw new IllegalArgumentException("Use premultiplied bitmaps");
        glActiveTexture(GL_TEXTURE0);
        glGenTextures(1, name, 0);
        glBindTexture(GL_TEXTURE_2D, name[0]);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        try {
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0);
            int error = glGetError();
            if (error != GL_NO_ERROR) throw new IllegalStateException("Texture upload failed " + error);
            return name[0];
        } catch (RuntimeException error) {
            glDeleteTextures(1, name, 0);
            throw error;
        } finally {
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        }
    }

    void begin(int texture, int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("Invalid canvas size");
        glUseProgram(program);
        glUniform2f(scale, 2f / width, -2f / height);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glUniform1i(image, 0);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glBindBuffer(GL_ARRAY_BUFFER, buffers[0]);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(0, 4, GL_FLOAT, false, stride, 0);
        glVertexAttribPointer(1, 4, GL_UNSIGNED_BYTE, true, stride, 16);
    }

    void draw(float x, float y, float w, float h, float u0, float v0, float u1, float v1, int color) {
        int a = color >>> 24;
        if (a == 0) return;
        if (count == capacity) flush();
        int r = ((color >>> 16 & 255) * a + 127) / 255;
        int g = ((color >>> 8 & 255) * a + 127) / 255;
        int b = ((color & 255) * a + 127) / 255;
        int rgba = r | g << 8 | b << 16 | a << 24;
        if (ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN) rgba = Integer.reverseBytes(rgba);
        point(x, y, u0, v0, rgba);
        point(x + w, y, u1, v0, rgba);
        point(x + w, y + h, u1, v1, rgba);
        point(x, y + h, u0, v1, rgba);
        count++;
    }

    private void point(float x, float y, float u, float v, int rgba) {
        vertices.putFloat(x).putFloat(y).putFloat(u).putFloat(v).putInt(rgba);
    }

    private void flush() {
        if (count == 0) return;
        vertices.flip();
        glBufferData(GL_ARRAY_BUFFER, vertices.remaining(), vertices, GL_STREAM_DRAW);
        glDrawElements(GL_TRIANGLES, count * 6, GL_UNSIGNED_SHORT, 0);
        vertices.clear();
        count = 0;
    }

    void end() {
        flush();
        glDisableVertexAttribArray(0);
        glDisableVertexAttribArray(1);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
    }

    @Override public void close() {
        glDeleteBuffers(2, buffers, 0);
        glDeleteProgram(program);
    }
}
