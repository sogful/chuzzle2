package com.cv.media;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.SoundPool;
import android.util.Log;
import java.io.File;

final class sound implements AutoCloseable {
    private final AudioAttributes attributes = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build();
    private SoundPool pool;
    private AudioTrack tone;
    private int sample;
    private boolean ready, closed;

    synchronized void load(File file) {
        if (closed) return;
        release();
        if (file != null && file.isFile()) {
            try {
                pool = new SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attributes).build();
                pool.setOnLoadCompleteListener(this::loaded);
                sample = pool.load(file.getPath(), 1);
                if (sample != 0) return;
                Log.w("cvmedia", "Could not queue sound");
            } catch (RuntimeException error) {
                Log.w("cvmedia", "Could not load sound", error);
            }
        }
        fallback();
    }

    private synchronized void loaded(SoundPool source, int id, int status) {
        if (source != pool || id != sample || closed) return;
        if (status != 0) {
            Log.w("cvmedia", "Sound decode failed " + status);
            fallback();
            return;
        }
        ready = true;
        Log.i("cvmedia", "Sound loaded " + id);
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private void fallback() {
        release();
        try {
            int rate = 24000;
            short[] pcm = new short[rate / 12];
            for (int i = 0; i < pcm.length; i++) {
                double envelope = Math.sin(Math.PI * i / pcm.length);
                pcm[i] = (short)(12000 * envelope * Math.sin(2 * Math.PI * 660 * i / rate));
            }
            AudioFormat format = new AudioFormat.Builder().setSampleRate(rate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
            tone = new AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
            if (tone.write(pcm, 0, pcm.length) != pcm.length || tone.setVolume(0.08f) != AudioTrack.SUCCESS) {
                throw new IllegalStateException("Could not prepare tone");
            }
            ready = true;
            Log.i("cvmedia", "Tone loaded");
        } catch (RuntimeException error) {
            release();
            Log.w("cvmedia", "Audio unavailable", error);
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    synchronized void play() {
        if (!ready) return;
        try {
            if (pool != null) {
                int stream = pool.play(sample, 0.08f, 0.08f, 1, 0, 1f);
                if (stream == 0) Log.w("cvmedia", "Sound playback failed");
                else Log.i("cvmedia", "Sound playing " + stream);
            } else {
                tone.stop();
                if (tone.setPlaybackHeadPosition(0) != AudioTrack.SUCCESS) {
                    throw new IllegalStateException("Could not rewind tone");
                }
                tone.play();
                Log.i("cvmedia", "Tone playing");
            }
        } catch (RuntimeException error) {
            Log.w("cvmedia", "Playback unavailable", error);
        }
    }

    synchronized void pause() {
        if (pool != null) pool.autoPause();
        if (tone != null && tone.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) tone.stop();
    }

    private void release() {
        ready = false;
        if (pool != null) {
            pool.setOnLoadCompleteListener(null);
            pool.release();
            pool = null;
        }
        if (tone != null) {
            tone.release();
            tone = null;
        }
    }

    @Override public synchronized void close() {
        closed = true;
        release();
    }
}
