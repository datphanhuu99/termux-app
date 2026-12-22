package com.termux.app.files;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/** Image that fits the view and supports pinch zoom, drag and double-tap to toggle zoom. */
final class ZoomImageView extends ImageView {
    private static final float MAX_ZOOM = 8f, DOUBLE_TAP_ZOOM = 2.5f;

    private final Matrix base = new Matrix(), user = new Matrix(), shown = new Matrix();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private float zoom = 1f;

    ZoomImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoomBy(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                user.postTranslate(-dx, -dy);
                apply();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.01f) { user.reset(); zoom = 1f; apply(); }
                else zoomBy(DOUBLE_TAP_ZOOM, e.getX(), e.getY());
                return true;
            }
        });
    }

    private void zoomBy(float factor, float x, float y) {
        float next = Math.max(1f, Math.min(MAX_ZOOM, zoom * factor));
        user.postScale(next / zoom, next / zoom, x, y);
        zoom = next;
        apply();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit();
    }

    @Override public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        fit();
    }

    private void fit() {
        Drawable d = getDrawable();
        if (d == null || getWidth() == 0 || d.getIntrinsicWidth() <= 0) return;
        base.setRectToRect(new RectF(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight()),
            new RectF(0, 0, getWidth(), getHeight()), Matrix.ScaleToFit.CENTER);
        user.reset();
        zoom = 1f;
        apply();
    }

    /** Keep the image on screen: centred when smaller than the view, edges clamped otherwise. */
    private void apply() {
        Drawable d = getDrawable();
        if (d == null) return;
        shown.set(base);
        shown.postConcat(user);
        RectF r = new RectF(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
        shown.mapRect(r);
        float dx = r.width() <= getWidth() ? (getWidth() - r.width()) / 2 - r.left
            : Math.min(0, -r.left) + Math.max(0, getWidth() - r.right);
        float dy = r.height() <= getHeight() ? (getHeight() - r.height()) / 2 - r.top
            : Math.min(0, -r.top) + Math.max(0, getHeight() - r.bottom);
        user.postTranslate(dx, dy);
        shown.postTranslate(dx, dy);
        setImageMatrix(shown);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;
    }
}
