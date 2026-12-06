package com.simple.gallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.appcompat.widget.AppCompatImageView;

public class ZoomImageView extends AppCompatImageView {

    private final Matrix matrix = new Matrix();
    private final float[] matrixValues = new float[9];

    private float minScale = 1f;
    private float currentScale = 1f;
    private static final float MAX_SCALE = 8f;

    private final PointF lastTouch = new PointF();
    private boolean isDragging = false;

    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;
    private Runnable onSingleTapListener;

    public ZoomImageView(Context context) {
        super(context);
        init(context);
    }

    public ZoomImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ZoomImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setScaleType(ScaleType.MATRIX);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float factor = detector.getScaleFactor();
                float targetScale = currentScale * factor;
                if (targetScale < minScale) {
                    factor = minScale / currentScale;
                } else if (targetScale > MAX_SCALE * minScale) {
                    factor = (MAX_SCALE * minScale) / currentScale;
                }
                currentScale *= factor;
                matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                fixTranslation();
                setImageMatrix(matrix);
                return true;
            }
        });

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (onSingleTapListener != null) {
                    onSingleTapListener.run();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (currentScale > minScale * 1.1f) {
                    resetZoom();
                } else {
                    float factor = 2.5f;
                    currentScale *= factor;
                    matrix.postScale(factor, factor, e.getX(), e.getY());
                    fixTranslation();
                    setImageMatrix(matrix);
                }
                return true;
            }
        });
    }

    public void setOnSingleTapListener(Runnable listener) {
        this.onSingleTapListener = listener;
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        post(this::fitImageToView);
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        post(this::fitImageToView);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fitImageToView();
    }

    public void resetZoom() {
        fitImageToView();
    }

    private void fitImageToView() {
        Drawable drawable = getDrawable();
        if (drawable == null) return;

        int viewW = getWidth();
        int viewH = getHeight();
        int imgW = drawable.getIntrinsicWidth();
        int imgH = drawable.getIntrinsicHeight();
        if (viewW == 0 || viewH == 0 || imgW <= 0 || imgH <= 0) return;

        float scale = Math.min((float) viewW / imgW, (float) viewH / imgH);
        minScale = scale;
        currentScale = scale;

        float dx = (viewW - imgW * scale) / 2f;
        float dy = (viewH - imgH * scale) / 2f;

        matrix.reset();
        matrix.postScale(scale, scale);
        matrix.postTranslate(dx, dy);
        setImageMatrix(matrix);
    }

    private void fixTranslation() {
        Drawable drawable = getDrawable();
        if (drawable == null) return;

        matrix.getValues(matrixValues);
        float transX = matrixValues[Matrix.MTRANS_X];
        float transY = matrixValues[Matrix.MTRANS_Y];
        float scaleX = matrixValues[Matrix.MSCALE_X];
        float scaleY = matrixValues[Matrix.MSCALE_Y];

        float contentW = drawable.getIntrinsicWidth() * scaleX;
        float contentH = drawable.getIntrinsicHeight() * scaleY;
        int viewW = getWidth();
        int viewH = getHeight();

        float fixX = 0f;
        float fixY = 0f;

        if (contentW <= viewW) {
            fixX = (viewW - contentW) / 2f - transX;
        } else {
            if (transX > 0) fixX = -transX;
            else if (transX + contentW < viewW) fixX = viewW - (transX + contentW);
        }

        if (contentH <= viewH) {
            fixY = (viewH - contentH) / 2f - transY;
        } else {
            if (transY > 0) fixY = -transY;
            else if (transY + contentH < viewH) fixY = viewH - (transY + contentH);
        }

        matrix.postTranslate(fixX, fixY);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);

        boolean zoomed = currentScale > minScale * 1.05f;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(zoomed || event.getPointerCount() > 1);
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouch.set(event.getX(), event.getY());
                isDragging = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (isDragging && !scaleDetector.isInProgress() && zoomed) {
                    float dx = event.getX() - lastTouch.x;
                    float dy = event.getY() - lastTouch.y;
                    matrix.postTranslate(dx, dy);
                    fixTranslation();
                    setImageMatrix(matrix);
                    lastTouch.set(event.getX(), event.getY());
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isDragging = false;
                break;
        }
        return true;
    }
}
