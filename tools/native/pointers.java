package com.cv.media;

import android.view.MotionEvent;

final class pointers {
    interface sink {
        void point(int id, int action, float x, float y, long time);
    }

    private final sink target;

    pointers(sink target) {
        this.target = target;
    }

    boolean accept(MotionEvent event, int width, int height) {
        if (width <= 0 || height <= 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL) {
            for (int i = 0; i < event.getPointerCount(); i++) {
                send(event, i, action, width, height);
            }
        } else if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            send(event, event.getActionIndex(), MotionEvent.ACTION_DOWN, width, height);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            send(event, event.getActionIndex(), MotionEvent.ACTION_UP, width, height);
        } else {
            return false;
        }
        return true;
    }

    private void send(MotionEvent event, int index, int action, int width, int height) {
        target.point(event.getPointerId(index), action, event.getX(index) / width,
            event.getY(index) / height, event.getEventTime());
    }
}
