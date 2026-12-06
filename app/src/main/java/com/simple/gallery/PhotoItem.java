package com.simple.gallery;

import android.net.Uri;
import java.util.Locale;

public class PhotoItem {
    public final long id;
    public final Uri uri;
    public final String displayName;
    public final String mimeType;
    public final long sizeBytes;
    public final int width;
    public final int height;
    public final long timestampMs;
    public final String bucketName;
    public final String relativePath;

    public PhotoItem(long id, Uri uri, String displayName, String mimeType,
                     long sizeBytes, int width, int height, long timestampMs,
                     String bucketName, String relativePath) {
        this.id = id;
        this.uri = uri;
        this.displayName = displayName != null ? displayName : "";
        this.mimeType = mimeType != null ? mimeType : "";
        this.sizeBytes = sizeBytes;
        this.width = width;
        this.height = height;
        this.timestampMs = timestampMs;
        this.bucketName = bucketName != null && !bucketName.isEmpty() ? bucketName : "Other";
        this.relativePath = relativePath != null ? relativePath : "";
    }

    public boolean isRaw() {
        String lowerName = displayName.toLowerCase(Locale.US);
        String lowerMime = mimeType.toLowerCase(Locale.US);
        return lowerName.endsWith(".dng") || lowerMime.contains("dng") || lowerMime.contains("raw");
    }

    public String getFormatLabel() {
        String lowerName = displayName.toLowerCase(Locale.US);
        String lowerMime = mimeType.toLowerCase(Locale.US);
        if (isRaw()) return "DNG";
        if (lowerName.endsWith(".png") || lowerMime.contains("png")) return "PNG";
        if (lowerName.endsWith(".webp") || lowerMime.contains("webp")) return "WEBP";
        if (lowerName.endsWith(".heic") || lowerName.endsWith(".heif") || lowerMime.contains("heic") || lowerMime.contains("heif")) return "HEIC";
        if (lowerName.endsWith(".gif") || lowerMime.contains("gif")) return "GIF";
        if (lowerName.endsWith(".bmp") || lowerMime.contains("bmp")) return "BMP";
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerMime.contains("jpeg")) return "JPG";
        int dot = lowerName.lastIndexOf('.');
        if (dot >= 0 && dot < lowerName.length() - 1) {
            return lowerName.substring(dot + 1).toUpperCase(Locale.US);
        }
        return "IMG";
    }
}
