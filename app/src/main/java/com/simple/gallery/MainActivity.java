package com.simple.gallery;

import android.Manifest;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String FILTER_ALL = "__ALL__";
    private static final String FILTER_RAW = "__RAW__";

    private RecyclerView recyclerView;
    private TextView headerTitle;
    private TextView countText;
    private TextView emptyText;
    private ImageButton closeSelectBtn;
    private ImageButton multiShareBtn;
    private ImageButton multiDeleteBtn;
    private LinearLayout filterContainer;

    private GalleryAdapter adapter;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private LruCache<Long, Bitmap> thumbCache;

    private List<PhotoItem> allPhotos = new ArrayList<>();
    private String activeFilter = FILTER_ALL;
    private final Set<Long> selectedIds = new HashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable reloadRunnable = this::loadPhotos;
    private ContentObserver mediaObserver;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    loadPhotos();
                } else {
                    Toast.makeText(this, "Storage permission is required to view photos",
                            Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    clearSelection();
                    loadPhotos();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        thumbCache = new LruCache<Long, Bitmap>(Math.max(maxKb / 8, 4096)) {
            @Override
            protected int sizeOf(@NonNull Long key, @NonNull Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };

        recyclerView = findViewById(R.id.recyclerView);
        headerTitle = findViewById(R.id.headerTitle);
        countText = findViewById(R.id.countText);
        emptyText = findViewById(R.id.emptyText);
        closeSelectBtn = findViewById(R.id.closeSelectBtn);
        multiShareBtn = findViewById(R.id.multiShareBtn);
        multiDeleteBtn = findViewById(R.id.multiDeleteBtn);
        filterContainer = findViewById(R.id.filterContainer);

        closeSelectBtn.setOnClickListener(v -> clearSelection());
        multiShareBtn.setOnClickListener(v -> shareSelected());
        multiDeleteBtn.setOnClickListener(v -> deleteSelected());

        adapter = new GalleryAdapter();
        GridLayoutManager layoutManager = new GridLayoutManager(this, 3);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return adapter.isHeader(position) ? 3 : 1;
            }
        });
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setAdapter(adapter);

        mediaObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange) {
                mainHandler.removeCallbacks(reloadRunnable);
                mainHandler.postDelayed(reloadRunnable, 350);
            }
        };
        getContentResolver().registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, mediaObserver);

        checkPermissionAndLoad();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasImagePermission()) {
            loadPhotos();
        }
    }

    @Override
    public void onBackPressed() {
        if (!selectedIds.isEmpty()) {
            clearSelection();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(reloadRunnable);
        if (mediaObserver != null) {
            getContentResolver().unregisterContentObserver(mediaObserver);
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    private String requiredPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasImagePermission() {
        return ContextCompat.checkSelfPermission(this, requiredPermission())
                == PackageManager.PERMISSION_GRANTED;
    }

    private void checkPermissionAndLoad() {
        if (hasImagePermission()) {
            loadPhotos();
        } else {
            permissionLauncher.launch(requiredPermission());
        }
    }

    private void loadPhotos() {
        executor.execute(() -> {
            List<PhotoItem> photos = new ArrayList<>();
            String[] projection = {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT,
                    MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Images.Media.RELATIVE_PATH
            };

            try (Cursor cursor = getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    MediaStore.Images.Media.DATE_MODIFIED + " DESC")) {
                if (cursor != null) {
                    int idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
                    int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
                    int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE);
                    int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
                    int widthCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH);
                    int heightCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT);
                    int takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN);
                    int modCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED);
                    int bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
                    int pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH);

                    while (cursor.moveToNext()) {
                        long id = cursor.getLong(idCol);
                        Uri uri = ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                        String name = cursor.getString(nameCol);
                        String mime = cursor.getString(mimeCol);
                        long size = cursor.getLong(sizeCol);
                        int w = cursor.getInt(widthCol);
                        int h = cursor.getInt(heightCol);
                        long taken = cursor.getLong(takenCol);
                        long modifiedSec = cursor.getLong(modCol);
                        long ts = taken > 0 ? taken : modifiedSec * 1000L;
                        String bucket = cursor.getString(bucketCol);
                        String relPath = cursor.getString(pathCol);
                        photos.add(new PhotoItem(id, uri, name, mime, size, w, h, ts, bucket, relPath));
                    }
                }
            } catch (Exception ignored) {
            }

            photos.sort((a, b) -> Long.compare(b.timestampMs, a.timestampMs));

            runOnUiThread(() -> {
                if (isSamePhotoList(allPhotos, photos)) {
                    return;
                }
                allPhotos = photos;
                buildFilterChips();
                applyFilter();
            });
        });
    }

    private boolean isSamePhotoList(List<PhotoItem> a, List<PhotoItem> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            PhotoItem x = a.get(i);
            PhotoItem y = b.get(i);
            if (x.id != y.id || x.timestampMs != y.timestampMs || x.sizeBytes != y.sizeBytes) {
                return false;
            }
        }
        return true;
    }

    private void buildFilterChips() {
        filterContainer.removeAllViews();
        Set<String> buckets = new LinkedHashSet<>();
        boolean hasRaw = false;
        for (PhotoItem p : allPhotos) {
            if (p.isRaw()) hasRaw = true;
            buckets.add(p.bucketName);
        }

        addFilterChip("All", FILTER_ALL);
        if (hasRaw) {
            addFilterChip("RAW (DNG)", FILTER_RAW);
        }
        for (String bucket : buckets) {
            addFilterChip(bucket, bucket);
        }
    }

    private void addFilterChip(String label, String filterKey) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(12f);
        chip.setPadding(28, 12, 28, 12);

        boolean selected = filterKey.equals(activeFilter);
        chip.setTextColor(selected ? Color.BLACK : Color.WHITE);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(40f);
        bg.setColor(selected ? Color.WHITE : Color.parseColor("#222222"));
        chip.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(16);
        chip.setLayoutParams(lp);

        chip.setOnClickListener(v -> {
            activeFilter = filterKey;
            buildFilterChips();
            applyFilter();
        });
        filterContainer.addView(chip);
    }

    private void applyFilter() {
        List<PhotoItem> filtered = new ArrayList<>();
        for (PhotoItem p : allPhotos) {
            if (FILTER_ALL.equals(activeFilter)) {
                filtered.add(p);
            } else if (FILTER_RAW.equals(activeFilter)) {
                if (p.isRaw()) filtered.add(p);
            } else if (activeFilter.equals(p.bucketName)) {
                filtered.add(p);
            }
        }

        List<GalleryRow> rows = buildDateGroupedRows(filtered);
        PhotoStore.setItems(filtered);
        adapter.setRows(rows);
        countText.setText(filtered.size() + (filtered.size() == 1 ? " photo" : " photos"));
        emptyText.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void updateSelectionUi() {
        boolean selecting = !selectedIds.isEmpty();
        closeSelectBtn.setVisibility(selecting ? View.VISIBLE : View.GONE);
        multiShareBtn.setVisibility(selecting ? View.VISIBLE : View.GONE);
        multiDeleteBtn.setVisibility(selecting ? View.VISIBLE : View.GONE);
        countText.setVisibility(selecting ? View.GONE : View.VISIBLE);
        headerTitle.setText(selecting ? (selectedIds.size() + " selected") : "Galleries");
    }

    private void clearSelection() {
        selectedIds.clear();
        updateSelectionUi();
        adapter.notifyDataSetChanged();
    }

    private void shareSelected() {
        ArrayList<Uri> uris = new ArrayList<>();
        for (PhotoItem p : PhotoStore.getItems()) {
            if (selectedIds.contains(p.id)) {
                uris.add(p.uri);
            }
        }
        if (uris.isEmpty()) return;

        Intent shareIntent;
        if (uris.size() == 1) {
            shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("image/*");
            shareIntent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            shareIntent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            shareIntent.setType("image/*");
            shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        }
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(shareIntent, "Share"));
    }

    private void deleteSelected() {
        List<Uri> uris = new ArrayList<>();
        for (PhotoItem p : PhotoStore.getItems()) {
            if (selectedIds.contains(p.id)) {
                uris.add(p.uri);
            }
        }
        if (uris.isEmpty()) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
            deleteLauncher.launch(new IntentSenderRequest.Builder(pi.getIntentSender()).build());
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Delete " + uris.size() + " photo(s)?")
                    .setPositiveButton("Delete", (d, w) -> {
                        for (Uri uri : uris) {
                            try {
                                getContentResolver().delete(uri, null, null);
                            } catch (Exception ignored) {
                            }
                        }
                        clearSelection();
                        loadPhotos();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private List<GalleryRow> buildDateGroupedRows(List<PhotoItem> photos) {
        List<GalleryRow> rows = new ArrayList<>();
        if (photos.isEmpty()) return rows;

        Calendar todayCal = Calendar.getInstance();
        clearTime(todayCal);
        long todayStart = todayCal.getTimeInMillis();
        long yesterdayStart = todayStart - 24L * 60 * 60 * 1000L;

        SimpleDateFormat dayKeyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat displayFmt = new SimpleDateFormat("EEE, MMM d, yyyy", Locale.US);

        String lastDayKey = null;
        for (int i = 0; i < photos.size(); i++) {
            PhotoItem item = photos.get(i);
            Date date = new Date(item.timestampMs);
            String dayKey = dayKeyFmt.format(date);

            if (!dayKey.equals(lastDayKey)) {
                lastDayKey = dayKey;
                String label;
                if (item.timestampMs >= todayStart) {
                    label = "Today";
                } else if (item.timestampMs >= yesterdayStart) {
                    label = "Yesterday";
                } else {
                    label = displayFmt.format(date);
                }
                rows.add(GalleryRow.header(label));
            }
            rows.add(GalleryRow.photo(item, i));
        }
        return rows;
    }

    private void clearTime(Calendar cal) {
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
    }

    private static class GalleryRow {
        static final int TYPE_HEADER = 0;
        static final int TYPE_PHOTO = 1;

        final int type;
        final String headerTitle;
        final PhotoItem photo;
        final int photoIndex;

        private GalleryRow(int type, String headerTitle, PhotoItem photo, int photoIndex) {
            this.type = type;
            this.headerTitle = headerTitle;
            this.photo = photo;
            this.photoIndex = photoIndex;
        }

        static GalleryRow header(String title) {
            return new GalleryRow(TYPE_HEADER, title, null, -1);
        }

        static GalleryRow photo(PhotoItem photo, int index) {
            return new GalleryRow(TYPE_PHOTO, null, photo, index);
        }
    }

    private class GalleryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private List<GalleryRow> rows = new ArrayList<>();

        void setRows(List<GalleryRow> newRows) {
            this.rows = newRows;
            notifyDataSetChanged();
        }

        boolean isHeader(int position) {
            return position >= 0 && position < rows.size()
                    && rows.get(position).type == GalleryRow.TYPE_HEADER;
        }

        @Override
        public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            if (viewType == GalleryRow.TYPE_HEADER) {
                View v = inflater.inflate(R.layout.item_date_header, parent, false);
                return new HeaderHolder(v);
            }
            View v = inflater.inflate(R.layout.item_photo, parent, false);
            return new PhotoHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            GalleryRow row = rows.get(position);
            if (holder instanceof HeaderHolder) {
                ((HeaderHolder) holder).headerText.setText(row.headerTitle);
                return;
            }

            PhotoHolder photoHolder = (PhotoHolder) holder;
            PhotoItem item = row.photo;
            photoHolder.boundId = item.id;
            photoHolder.formatBadge.setText(item.getFormatLabel());
            photoHolder.selectOverlay.setVisibility(
                    selectedIds.contains(item.id) ? View.VISIBLE : View.GONE);

            Bitmap cached = thumbCache.get(item.id);
            if (cached != null && !cached.isRecycled()) {
                photoHolder.thumbImage.setImageBitmap(cached);
            } else {
                photoHolder.thumbImage.setImageBitmap(null);
                executor.execute(() -> {
                    Bitmap bmp = loadThumbnailBitmap(item);
                    if (bmp != null) {
                        thumbCache.put(item.id, bmp);
                        runOnUiThread(() -> {
                            if (photoHolder.boundId == item.id) {
                                photoHolder.thumbImage.setImageBitmap(bmp);
                            }
                        });
                    }
                });
            }

            photoHolder.itemView.setOnClickListener(v -> {
                if (!selectedIds.isEmpty()) {
                    toggleSelection(item.id, photoHolder);
                } else {
                    Intent intent = new Intent(MainActivity.this, ViewerActivity.class);
                    intent.putExtra(ViewerActivity.EXTRA_POSITION, row.photoIndex);
                    startActivity(intent);
                }
            });

            photoHolder.itemView.setOnLongClickListener(v -> {
                toggleSelection(item.id, photoHolder);
                return true;
            });
        }

        private void toggleSelection(long id, PhotoHolder holder) {
            if (selectedIds.contains(id)) {
                selectedIds.remove(id);
                holder.selectOverlay.setVisibility(View.GONE);
            } else {
                selectedIds.add(id);
                holder.selectOverlay.setVisibility(View.VISIBLE);
            }
            updateSelectionUi();
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        class HeaderHolder extends RecyclerView.ViewHolder {
            final TextView headerText;

            HeaderHolder(@NonNull View itemView) {
                super(itemView);
                headerText = itemView.findViewById(R.id.headerText);
            }
        }

        class PhotoHolder extends RecyclerView.ViewHolder {
            final ImageView thumbImage;
            final TextView formatBadge;
            final View selectOverlay;
            long boundId = -1;

            PhotoHolder(@NonNull View itemView) {
                super(itemView);
                thumbImage = itemView.findViewById(R.id.thumbImage);
                formatBadge = itemView.findViewById(R.id.formatBadge);
                selectOverlay = itemView.findViewById(R.id.selectOverlay);
            }
        }
    }

    private Bitmap loadThumbnailBitmap(PhotoItem item) {
        try {
            return getContentResolver().loadThumbnail(item.uri, new Size(360, 360), null);
        } catch (Exception e) {
            try {
                ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(), item.uri);
                return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                    int w = info.getSize().getWidth();
                    int h = info.getSize().getHeight();
                    int maxDim = Math.max(w, h);
                    if (maxDim > 360) {
                        float scale = 360f / maxDim;
                        decoder.setTargetSize(
                                Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                    }
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
            } catch (Exception ignored) {
                return null;
            }
        }
    }
}
