package com.nexaplay.video;

import java.util.ArrayList;

class VideoItem {
    public String id, title, path, folderName, vaultFileName;
    public long duration, size, dateAdded;
    public int width, height;
    public boolean hasSrt, isVaultItem, isNetworkItem;

    public boolean is4K() {
        return width >= 3800 || height >= 2100;
    }

    public boolean isNew() {
        return dateAdded >= (System.currentTimeMillis() / 1000L) - 604800L;
    }
}

class FolderItem {
    public String name;
    public ArrayList<VideoItem> videos = new ArrayList<>();

    public FolderItem(String name) {
        this.name = name;
    }
}

class PlaylistHolder {
    public static ArrayList<VideoItem> currentList = new ArrayList<>();
    public static int currentIndex = 0;
    public static boolean startInBg = false;
}
