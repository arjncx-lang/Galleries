package com.simple.gallery;

import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CropActivity extends AppCompatActivity {

    public static final String EXTRA_URI = "extra_uri";
    public static final String EXTRA_NAME = "extra_name";
    private static final int MAX_DECODE_DIM = 3840;

    private CropImageView cropView;
    private TextView btnAspect;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final float[] ratios = {0f, 1f, 4f / 3f, 16f / 9f};
    private final String[] ratioLabels = {"Aspect: Free", "Aspect: 1:1", "Aspect: 4:3", "Aspect: 16:9"};
    private int ratioIdx = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crop);

        cropView = findViewById(R.id.cropView);
        btnAspect = findViewById(R.id.btnAspect);

        Uri uri = getIntent().getParcelableExtra(EXTRA_URI);
        String origName = getIntent().getStringExtra(EXTRA_NAME);
        if (uri == null) {
            finish();
            return;
        }

        findViewById(R.id.btnCancelCrop).setOnClickListener(v -> finish());
        btnAspect.setOnClickListener(v -> {
            ratioIdx = (ratioIdx + 1) % ratios.length;
            btnAspect.setText(ratioLabels[ratioIdx]);
            cropView.setAspectRatio(ratios[ratioIdx]);
        });
        findViewById(R.id.btnSaveCrop).setOnClickListener(v -> saveCroppedCopy(origName));

        executor.execute(() -> {
            Bitmap bmp = decodeBitmap(uri);
            runOnUiThread(() -> {
                if (bmp != null) {
                    cropView.setBitmap(bmp);
                } else {
                    Toast.makeText(this, "Cannot load image", Toast.LENGTH_SHORT).show();
                    finish();
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private Bitmap decodeBitmap(Uri uri) {
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                int w = info.getSize().getWidth();
                int h = info.getSize().getHeight();
                int maxDim = Math.max(w, h);
                if (maxDim > MAX_DECODE_DIM) {
                    float scale = (float) MAX_DECODE_DIM / maxDim;
                    decoder.setTargetSize(
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (Exception e) {
            return null;
        }
    }

    private void saveCroppedCopy(String origName) {
        Bitmap cropped = cropView.getCroppedBitmap();
        if (cropped == null) {
            Toast.makeText(this, "Crop failed", Toast.LENGTH_SHORT).show();
            return;
        }

        String base = "CROP_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        if (origName != null && !origName.isEmpty()) {
            int dot = origName.lastIndexOf('.');
            String clean = dot > 0 ? origName.substring(0, dot) : origName;
            base = clean + "_crop_" + new SimpleDateFormat("HHmmss", Locale.US).format(new Date());
        }

        boolean isPng = origName != null && origName.toLowerCase(Locale.US).endsWith(".png");
        String mime = isPng ? "image/png" : "image/jpeg";
        Bitmap.CompressFormat fmt = isPng ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
        String finalName = base;

        executor.execute(() -> {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, finalName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/SimpleGallery");

            Uri outUri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            boolean ok = false;
            if (outUri != null) {
                try (OutputStream os = getContentResolver().openOutputStream(outUri)) {
                    if (os != null) {
                        ok = cropped.compress(fmt, 98, os);
                    }
                } catch (Exception ignored) {
                }
                if (!ok) {
                    getContentResolver().delete(outUri, null, null);
                }
            }

            boolean saved = ok;
            runOnUiThread(() -> {
                if (saved) {
                    Toast.makeText(this, "Saved new cropped image", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                } else {
                    Toast.makeText(this, "Failed to save cropped image", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }
}
