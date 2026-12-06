package com.simple.gallery;

import java.util.Collections;
import java.util.List;

public final class PhotoStore {
    private static List<PhotoItem> items = Collections.emptyList();

    private PhotoStore() {}

    public static void setItems(List<PhotoItem> list) {
        items = list != null ? list : Collections.emptyList();
    }

    public static List<PhotoItem> getItems() {
        return items;
    }
}
