package com.simple.gallery;

import android.app.PendingIntent;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ViewerActivity extends AppCompatActivity {

    public static final String EXTRA_POSITION = "extra_position";
    private static final int MAX_DECODE_DIM = 3840;
    private final SimpleDateFormat metaDateFormat =
            new SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US);

    private ViewPager2 viewPager;
    private LinearLayout infoBar;
    private LinearLayout actionBar;
    private TextView titleText;
    private TextView metaText;

    private List<PhotoItem> items = new ArrayList<>();
    private ViewerAdapter adapter;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Map<Long, ZoomImageView> activeViews = new HashMap<>();
    private boolean chromeVisible = true;
    private boolean isExternalMode = false;

    private PhotoItem pendingWriteItem;
    private Bitmap pendingWriteBitmap;

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    onCurrentItemDeleted();
                }
            });

    private final ActivityResultLauncher<IntentSenderRequest> writeLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && pendingWriteItem != null) {
                    PhotoItem item = pendingWriteItem;
                    Bitmap bmp = pendingWriteBitmap;
                    pendingWriteItem = null;
                    pendingWriteBitmap = null;
                    executor.execute(() -> persistRotation(item, bmp, false));
                } else {
                    pendingWriteItem = null;
                    pendingWriteBitmap = null;
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_viewer);

        viewPager = findViewById(R.id.viewPager);
        infoBar = findViewById(R.id.infoBar);
        actionBar = findViewById(R.id.actionBar);
        titleText = findViewById(R.id.titleText);
        metaText = findViewById(R.id.metaText);

        findViewById(R.id.btnShare).setOnClickListener(v -> shareCurrent());
        findViewById(R.id.btnRotate).setOnClickListener(v -> rotateCurrent());
        findViewById(R.id.btnCrop).setOnClickListener(v -> cropCurrent());
        findViewById(R.id.btnInfo).setOnClickListener(v -> showExifInfo());
        findViewById(R.id.btnDelete).setOnClickListener(v -> deleteCurrent());

        loadFromIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        loadFromIntent(intent);
    }

    private void loadFromIntent(Intent intent) {
        Uri externalUri = intent != null ? intent.getData() : null;
        int startPos = 0;

        if (externalUri != null) {
            isExternalMode = true;
            items = new ArrayList<>(Collections.singletonList(
                    buildItemFromUri(externalUri, intent.getType())));
        } else {
            isExternalMode = false;
            items = new ArrayList<>(PhotoStore.getItems());
            if (items.isEmpty()) {
                finish();
                return;
            }
            startPos = intent != null ? intent.getIntExtra(EXTRA_POSITION, 0) : 0;
            if (startPos < 0 || startPos >= items.size()) {
                startPos = 0;
            }
        }

        adapter = new ViewerAdapter();
        viewPager.setAdapter(adapter);
        viewPager.setCurrentItem(startPos, false);
        updateInfoBar(startPos);

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateInfoBar(position);
            }
        });
    }

    private PhotoItem currentItem() {
        int pos = viewPager.getCurrentItem();
        if (pos < 0 || pos >= items.size()) return null;
        return items.get(pos);
    }

    private void shareCurrent() {
        PhotoItem item = currentItem();
        if (item == null) return;
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(item.mimeType.isEmpty() ? "image/*" : item.mimeType);
        intent.putExtra(Intent.EXTRA_STREAM, item.uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share"));
    }

    private void rotateCurrent() {
        PhotoItem item = currentItem();
        if (item == null) return;
        ZoomImageView iv = activeViews.get(item.id);
        if (iv == null || !(iv.getDrawable() instanceof BitmapDrawable)) return;

        Bitmap currentBmp = ((BitmapDrawable) iv.getDrawable()).getBitmap();
        if (currentBmp == null) return;

        Matrix m = new Matrix();
        m.postRotate(90f);
        Bitmap rotated = Bitmap.createBitmap(
                currentBmp, 0, 0, currentBmp.getWidth(), currentBmp.getHeight(), m, true);
        iv.setImageBitmap(rotated);

        executor.execute(() -> persistRotation(item, rotated, true));
    }

    private void persistRotation(PhotoItem item, Bitmap rotatedBmp, boolean allowPermissionPrompt) {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(item.uri, "rw")) {
            if (pfd == null) {
                runOnUiThread(() -> Toast.makeText(this, "Cannot write file", Toast.LENGTH_SHORT).show());
                return;
            }
            boolean saved = false;
            try {
                ExifInterface exif = new ExifInterface(pfd.getFileDescriptor());
                int cur = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                int next = nextOrientation90CW(cur);
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(next));
                exif.saveAttributes();
                saved = true;
            } catch (Exception ignored) {
            }

            if (!saved && !item.isRaw() && rotatedBmp != null) {
                try (OutputStream os = getContentResolver().openOutputStream(item.uri, "w")) {
                    if (os != null) {
                        String lower = item.displayName.toLowerCase(Locale.US);
                        Bitmap.CompressFormat fmt = lower.endsWith(".png")
                                ? Bitmap.CompressFormat.PNG
                                : Bitmap.CompressFormat.JPEG;
                        saved = rotatedBmp.compress(fmt, 98, os);
                    }
                }
            }

            boolean finalSaved = saved;
            runOnUiThread(() -> Toast.makeText(this,
                    finalSaved ? "Rotated & saved" : "Rotate save unsupported for this file",
                    Toast.LENGTH_SHORT).show());

        } catch (SecurityException se) {
            if (allowPermissionPrompt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pendingWriteItem = item;
                pendingWriteBitmap = rotatedBmp;
                PendingIntent pi = MediaStore.createWriteRequest(
                        getContentResolver(), Collections.singletonList(item.uri));
                writeLauncher.launch(new IntentSenderRequest.Builder(pi.getIntentSender()).build());
            } else {
                runOnUiThread(() -> Toast.makeText(this,
                        "Write permission denied", Toast.LENGTH_SHORT).show());
            }
        } catch (Exception e) {
            runOnUiThread(() -> Toast.makeText(this,
                    "Save failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
        }
    }

    private int nextOrientation90CW(int current) {
        switch (current) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                return ExifInterface.ORIENTATION_ROTATE_180;
            case ExifInterface.ORIENTATION_ROTATE_180:
                return ExifInterface.ORIENTATION_ROTATE_270;
            case ExifInterface.ORIENTATION_ROTATE_270:
                return ExifInterface.ORIENTATION_NORMAL;
            default:
                return ExifInterface.ORIENTATION_ROTATE_90;
        }
    }

    private void cropCurrent() {
        PhotoItem item = currentItem();
        if (item == null) return;
        Intent intent = new Intent(this, CropActivity.class);
        intent.putExtra(CropActivity.EXTRA_URI, item.uri);
        intent.putExtra(CropActivity.EXTRA_NAME, item.displayName);
        startActivity(intent);
    }

    private void openInExternalApp() {
        PhotoItem item = currentItem();
        if (item == null) return;
        Intent intent = new Intent(Intent.ACTION_EDIT);
        intent.setDataAndType(item.uri, item.mimeType.isEmpty() ? "image/*" : item.mimeType);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Open in"));
    }

    private void showExifInfo() {
        PhotoItem item = currentItem();
        if (item == null) return;

        StringBuilder sb = new StringBuilder();
        sb.append("File: ").append(item.displayName).append("\n");
        sb.append("Format: ").append(item.getFormatLabel()).append("\n");
        if (item.width > 0 && item.height > 0) {
            sb.append("Resolution: ").append(item.width).append(" × ").append(item.height).append("\n");
        }
        if (item.sizeBytes > 0) {
            sb.append("Size: ").append(formatSize(item.sizeBytes)).append("\n");
        }
        if (item.timestampMs > 0) {
            sb.append("Date: ").append(metaDateFormat.format(new Date(item.timestampMs))).append("\n");
        }
        if (!item.relativePath.isEmpty()) {
            sb.append("Folder: ").append(item.relativePath).append("\n");
        }

        try (InputStream is = getContentResolver().openInputStream(item.uri)) {
            if (is != null) {
                ExifInterface exif = new ExifInterface(is);
                String model = exif.getAttribute(ExifInterface.TAG_MODEL);
                String iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS);
                String exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME);
                String fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER);
                String focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH);

                if (model != null) sb.append("\nCamera: ").append(model);
                if (fNum != null) sb.append("\nAperture: f/").append(fNum);
                if (exp != null) sb.append("\nShutter: ").append(formatExposure(exp));
                if (iso != null) sb.append("\nISO: ").append(iso);
                if (focal != null) sb.append("\nFocal: ").append(focal).append(" mm");
            }
        } catch (Exception ignored) {
        }

        new AlertDialog.Builder(this)
                .setTitle("Image Details")
                .setMessage(sb.toString().trim())
                .setNeutralButton("Open in...", (d, w) -> openInExternalApp())
                .setPositiveButton("OK", null)
                .show();
    }

    private String formatExposure(String rawExp) {
        try {
            double val = Double.parseDouble(rawExp);
            if (val > 0 && val < 1.0) {
                return "1/" + Math.round(1.0 / val) + " s";
            }
            return rawExp + " s";
        } catch (Exception e) {
            return rawExp;
        }
    }

    private void deleteCurrent() {
        PhotoItem item = currentItem();
        if (item == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            PendingIntent pi = MediaStore.createDeleteRequest(
                    getContentResolver(), Collections.singletonList(item.uri));
            deleteLauncher.launch(new IntentSenderRequest.Builder(pi.getIntentSender()).build());
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Delete this photo?")
                    .setPositiveButton("Delete", (d, w) -> {
                        try {
                            getContentResolver().delete(item.uri, null, null);
                            onCurrentItemDeleted();
                        } catch (Exception e) {
                            Toast.makeText(this, "Cannot delete: " + e.getMessage(),
                                    Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void onCurrentItemDeleted() {
        if (isExternalMode) {
            finish();
            return;
        }
        int pos = viewPager.getCurrentItem();
        if (pos >= 0 && pos < items.size()) {
            items.remove(pos);
            PhotoStore.setItems(items);
            if (items.isEmpty()) {
                finish();
                return;
            }
            adapter.notifyDataSetChanged();
            int nextPos = Math.min(pos, items.size() - 1);
            viewPager.setCurrentItem(nextPos, false);
            updateInfoBar(nextPos);
        }
    }

    private PhotoItem buildItemFromUri(Uri uri, String intentMime) {
        String name = uri.getLastPathSegment();
        long size = 0;
        String mime = getContentResolver().getType(uri);
        if (mime == null) mime = intentMime != null ? intentMime : "";

        try (Cursor cursor = getContentResolver().query(
                uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIdx >= 0 && cursor.getString(nameIdx) != null) {
                    name = cursor.getString(nameIdx);
                }
                if (sizeIdx >= 0) {
                    size = cursor.getLong(sizeIdx);
                }
            }
        } catch (Exception ignored) {
        }

        return new PhotoItem(uri.hashCode(), uri, name, mime, size, 0, 0, 0, "", "");
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void updateInfoBar(int position) {
        if (position < 0 || position >= items.size()) return;
        PhotoItem item = items.get(position);
        titleText.setText(item.displayName);
        String dims = (item.width > 0 && item.height > 0)
                ? (item.width + " × " + item.height + " • ")
                : "";
        String sizeStr = item.sizeBytes > 0 ? formatSize(item.sizeBytes) : "";
        String dateStr = item.timestampMs > 0
                ? (" • " + metaDateFormat.format(new Date(item.timestampMs)))
                : "";
        String sep = (!dims.isEmpty() || !sizeStr.isEmpty()) ? " • " : "";
        metaText.setText(item.getFormatLabel() + sep + dims + sizeStr + dateStr);
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private void toggleChrome() {
        chromeVisible = !chromeVisible;
        int vis = chromeVisible ? View.VISIBLE : View.GONE;
        infoBar.setVisibility(vis);
        actionBar.setVisibility(vis);
    }

    private class ViewerAdapter extends RecyclerView.Adapter<ViewerAdapter.PageHolder> {

        @NonNull
        @Override
        public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_viewer_page, parent, false);
            return new PageHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull PageHolder holder, int position) {
            PhotoItem item = items.get(position);
            holder.boundId = item.id;
            activeViews.put(item.id, holder.fullImage);
            holder.fullImage.setImageBitmap(null);
            holder.loadingSpinner.setVisibility(View.VISIBLE);
            holder.fullImage.setOnSingleTapListener(ViewerActivity.this::toggleChrome);

            executor.execute(() -> {
                final int[] decodedDims = new int[2];
                Drawable drawable = decodeFullQualityDrawable(item, decodedDims);
                runOnUiThread(() -> {
                    if (holder.boundId == item.id) {
                        holder.loadingSpinner.setVisibility(View.GONE);
                        if (drawable != null) {
                            holder.fullImage.setImageDrawable(drawable);
                            if (drawable instanceof AnimatedImageDrawable) {
                                ((AnimatedImageDrawable) drawable).start();
                            }
                            if (viewPager.getCurrentItem() == position && decodedDims[0] > 0) {
                                String dims = decodedDims[0] + " × " + decodedDims[1];
                                String sizeStr = item.sizeBytes > 0
                                        ? (" • " + formatSize(item.sizeBytes))
                                        : "";
                                String dateStr = item.timestampMs > 0
                                        ? (" • " + metaDateFormat.format(new Date(item.timestampMs)))
                                        : "";
                                metaText.setText(item.getFormatLabel() + " • " + dims + sizeStr + dateStr);
                            }
                        }
                    }
                });
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class PageHolder extends RecyclerView.ViewHolder {
            final ZoomImageView fullImage;
            final ProgressBar loadingSpinner;
            long boundId = -1;

            PageHolder(@NonNull View itemView) {
                super(itemView);
                fullImage = itemView.findViewById(R.id.fullImage);
                loadingSpinner = itemView.findViewById(R.id.loadingSpinner);
            }
        }
    }

    private Drawable decodeFullQualityDrawable(PhotoItem item, int[] outOriginalDims) {
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(), item.uri);
            String fmt = item.getFormatLabel();
            boolean maybeAnimated = "GIF".equals(fmt) || "WEBP".equals(fmt);
            if (maybeAnimated) {
                Drawable d = ImageDecoder.decodeDrawable(source, (decoder, info, src) -> {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    outOriginalDims[0] = w;
                    outOriginalDims[1] = h;
                    int maxDim = Math.max(w, h);
                    if (maxDim > MAX_DECODE_DIM) {
                        float scale = (float) MAX_DECODE_DIM / maxDim;
                        decoder.setTargetSize(
                                Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                    }
                });
                if (d != null) return d;
            }
            Bitmap bmp = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                int w = info.getSize().getWidth();
                int h = info.getSize().getHeight();
                outOriginalDims[0] = w;
                outOriginalDims[1] = h;

                int maxDim = Math.max(w, h);
                if (maxDim > MAX_DECODE_DIM) {
                    float scale = (float) MAX_DECODE_DIM / maxDim;
                    decoder.setTargetSize(
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            return new BitmapDrawable(getResources(), bmp);
        } catch (Exception e) {
            return null;
        }
    }
}
