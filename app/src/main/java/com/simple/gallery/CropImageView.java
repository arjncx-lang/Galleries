package com.simple.gallery;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

public class CropImageView extends View {

    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_TL = 2;
    private static final int MODE_TR = 3;
    private static final int MODE_BL = 4;
    private static final int MODE_BR = 5;

    private Bitmap bitmap;
    private final RectF imageRect = new RectF();
    private final RectF cropRect = new RectF();

    private final Paint dimPaint = new Paint();
    private final Paint borderPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint handlePaint = new Paint();

    private float aspectRatio = 0f;
    private float minBoxSize = 80f;
    private float touchRadius = 60f;
    private int dragMode = MODE_NONE;
    private float lastX;
    private float lastY;

    public CropImageView(Context context) {
        super(context);
        init();
    }

    public CropImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CropImageView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;
        minBoxSize = 48f * density;
        touchRadius = 32f * density;

        dimPaint.setColor(0x99000000);

        borderPaint.setColor(Color.WHITE);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f * density);

        gridPaint.setColor(0x55FFFFFF);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(1f * density);

        handlePaint.setColor(Color.WHITE);
        handlePaint.setStyle(Paint.Style.STROKE);
        handlePaint.setStrokeWidth(4f * density);
        handlePaint.setStrokeCap(Paint.Cap.SQUARE);
    }

    public void setBitmap(Bitmap bmp) {
        this.bitmap = bmp;
        computeImageRect();
        invalidate();
    }

    public void setAspectRatio(float ratio) {
        this.aspectRatio = ratio;
        if (ratio > 0f && !imageRect.isEmpty()) {
            float cx = cropRect.centerX();
            float cy = cropRect.centerY();
            float w = cropRect.width();
            float h = w / ratio;
            if (h > imageRect.height()) {
                h = imageRect.height() * 0.85f;
                w = h * ratio;
            }
            if (w > imageRect.width()) {
                w = imageRect.width() * 0.85f;
                h = w / ratio;
            }
            cropRect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            clampCropRect();
        }
        invalidate();
    }

    public Bitmap getCroppedBitmap() {
        if (bitmap == null || imageRect.isEmpty()) return null;
        float scaleX = bitmap.getWidth() / imageRect.width();
        float scaleY = bitmap.getHeight() / imageRect.height();

        int x = Math.max(0, Math.round((cropRect.left - imageRect.left) * scaleX));
        int y = Math.max(0, Math.round((cropRect.top - imageRect.top) * scaleY));
        int w = Math.min(bitmap.getWidth() - x, Math.round(cropRect.width() * scaleX));
        int h = Math.min(bitmap.getHeight() - y, Math.round(cropRect.height() * scaleY));
        if (w <= 0 || h <= 0) return null;

        return Bitmap.createBitmap(bitmap, x, y, w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeImageRect();
    }

    private void computeImageRect() {
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) return;
        float pad = 16f * getResources().getDisplayMetrics().density;
        float availW = getWidth() - 2 * pad;
        float availH = getHeight() - 2 * pad;
        float scale = Math.min(availW / bitmap.getWidth(), availH / bitmap.getHeight());
        float drawW = bitmap.getWidth() * scale;
        float drawH = bitmap.getHeight() * scale;
        float left = (getWidth() - drawW) / 2f;
        float top = (getHeight() - drawH) / 2f;
        imageRect.set(left, top, left + drawW, top + drawH);

        float marginX = drawW * 0.08f;
        float marginY = drawH * 0.08f;
        cropRect.set(imageRect.left + marginX, imageRect.top + marginY,
                imageRect.right - marginX, imageRect.bottom - marginY);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null || imageRect.isEmpty()) return;

        canvas.drawBitmap(bitmap, null, imageRect, null);

        // Dim outside cropRect
        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, cropRect.top, dimPaint);
        canvas.drawRect(imageRect.left, cropRect.bottom, imageRect.right, imageRect.bottom, dimPaint);
        canvas.drawRect(imageRect.left, cropRect.top, cropRect.left, cropRect.bottom, dimPaint);
        canvas.drawRect(cropRect.right, cropRect.top, imageRect.right, cropRect.bottom, dimPaint);

        // Rule of thirds
        float thirdW = cropRect.width() / 3f;
        float thirdH = cropRect.height() / 3f;
        canvas.drawLine(cropRect.left + thirdW, cropRect.top, cropRect.left + thirdW, cropRect.bottom, gridPaint);
        canvas.drawLine(cropRect.left + 2 * thirdW, cropRect.top, cropRect.left + 2 * thirdW, cropRect.bottom, gridPaint);
        canvas.drawLine(cropRect.left, cropRect.top + thirdH, cropRect.right, cropRect.top + thirdH, gridPaint);
        canvas.drawLine(cropRect.left, cropRect.top + 2 * thirdH, cropRect.right, cropRect.top + 2 * thirdH, gridPaint);

        canvas.drawRect(cropRect, borderPaint);

        float len = 20f * getResources().getDisplayMetrics().density;
        // TL
        canvas.drawLine(cropRect.left, cropRect.top, cropRect.left + len, cropRect.top, handlePaint);
        canvas.drawLine(cropRect.left, cropRect.top, cropRect.left, cropRect.top + len, handlePaint);
        // TR
        canvas.drawLine(cropRect.right, cropRect.top, cropRect.right - len, cropRect.top, handlePaint);
        canvas.drawLine(cropRect.right, cropRect.top, cropRect.right, cropRect.top + len, handlePaint);
        // BL
        canvas.drawLine(cropRect.left, cropRect.bottom, cropRect.left + len, cropRect.bottom, handlePaint);
        canvas.drawLine(cropRect.left, cropRect.bottom, cropRect.left, cropRect.bottom - len, handlePaint);
        // BR
        canvas.drawLine(cropRect.right, cropRect.bottom, cropRect.right - len, cropRect.bottom, handlePaint);
        canvas.drawLine(cropRect.right, cropRect.bottom, cropRect.right, cropRect.bottom - len, handlePaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (imageRect.isEmpty()) return false;
        float x = event.getX();
        float y = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragMode = hitTest(x, y);
                lastX = x;
                lastY = y;
                return dragMode != MODE_NONE;

            case MotionEvent.ACTION_MOVE:
                float dx = x - lastX;
                float dy = y - lastY;
                lastX = x;
                lastY = y;
                applyDrag(dx, dy);
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragMode = MODE_NONE;
                return true;
        }
        return super.onTouchEvent(event);
    }

    private int hitTest(float x, float y) {
        if (dist(x, y, cropRect.left, cropRect.top) <= touchRadius) return MODE_TL;
        if (dist(x, y, cropRect.right, cropRect.top) <= touchRadius) return MODE_TR;
        if (dist(x, y, cropRect.left, cropRect.bottom) <= touchRadius) return MODE_BL;
        if (dist(x, y, cropRect.right, cropRect.bottom) <= touchRadius) return MODE_BR;
        if (cropRect.contains(x, y)) return MODE_MOVE;
        return MODE_NONE;
    }

    private float dist(float x1, float y1, float x2, float y2) {
        return (float) Math.hypot(x1 - x2, y1 - y2);
    }

    private void applyDrag(float dx, float dy) {
        if (dragMode == MODE_MOVE) {
            cropRect.offset(dx, dy);
            clampCropRect();
            return;
        }

        switch (dragMode) {
            case MODE_TL:
                cropRect.left = Math.min(Math.max(imageRect.left, cropRect.left + dx), cropRect.right - minBoxSize);
                if (aspectRatio > 0f) {
                    float newTop = cropRect.bottom - cropRect.width() / aspectRatio;
                    if (newTop >= imageRect.top && cropRect.bottom - newTop >= minBoxSize) {
                        cropRect.top = newTop;
                    } else {
                        cropRect.left = cropRect.right - cropRect.height() * aspectRatio;
                    }
                } else {
                    cropRect.top = Math.min(Math.max(imageRect.top, cropRect.top + dy), cropRect.bottom - minBoxSize);
                }
                break;

            case MODE_TR:
                cropRect.right = Math.max(Math.min(imageRect.right, cropRect.right + dx), cropRect.left + minBoxSize);
                if (aspectRatio > 0f) {
                    float newTop = cropRect.bottom - cropRect.width() / aspectRatio;
                    if (newTop >= imageRect.top && cropRect.bottom - newTop >= minBoxSize) {
                        cropRect.top = newTop;
                    } else {
                        cropRect.right = cropRect.left + cropRect.height() * aspectRatio;
                    }
                } else {
                    cropRect.top = Math.min(Math.max(imageRect.top, cropRect.top + dy), cropRect.bottom - minBoxSize);
                }
                break;

            case MODE_BL:
                cropRect.left = Math.min(Math.max(imageRect.left, cropRect.left + dx), cropRect.right - minBoxSize);
                if (aspectRatio > 0f) {
                    float newBottom = cropRect.top + cropRect.width() / aspectRatio;
                    if (newBottom <= imageRect.bottom && newBottom - cropRect.top >= minBoxSize) {
                        cropRect.bottom = newBottom;
                    } else {
                        cropRect.left = cropRect.right - cropRect.height() * aspectRatio;
                    }
                } else {
                    cropRect.bottom = Math.max(Math.min(imageRect.bottom, cropRect.bottom + dy), cropRect.top + minBoxSize);
                }
                break;

            case MODE_BR:
                cropRect.right = Math.max(Math.min(imageRect.right, cropRect.right + dx), cropRect.left + minBoxSize);
                if (aspectRatio > 0f) {
                    float newBottom = cropRect.top + cropRect.width() / aspectRatio;
                    if (newBottom <= imageRect.bottom && newBottom - cropRect.top >= minBoxSize) {
                        cropRect.bottom = newBottom;
                    } else {
                        cropRect.right = cropRect.left + cropRect.height() * aspectRatio;
                    }
                } else {
                    cropRect.bottom = Math.max(Math.min(imageRect.bottom, cropRect.bottom + dy), cropRect.top + minBoxSize);
                }
                break;
        }
    }

    private void clampCropRect() {
        float dx = 0f;
        float dy = 0f;
        if (cropRect.left < imageRect.left) dx = imageRect.left - cropRect.left;
        if (cropRect.right > imageRect.right) dx = imageRect.right - cropRect.right;
        if (cropRect.top < imageRect.top) dy = imageRect.top - cropRect.top;
        if (cropRect.bottom > imageRect.bottom) dy = imageRect.bottom - cropRect.bottom;
        cropRect.offset(dx, dy);
    }
}
