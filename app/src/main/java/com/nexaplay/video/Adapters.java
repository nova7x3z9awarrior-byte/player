package com.nexaplay.video;

import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.ThumbnailUtils;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.VH> {
    interface OnFolderClick { void onClick(FolderItem f); void onMore(FolderItem f); }
    private final ArrayList<FolderItem> items;
    private final PrefsManager prefs;
    private final OnFolderClick listener;

    FolderAdapter(ArrayList<FolderItem> items, PrefsManager prefs, OnFolderClick l) {
        this.items = items;
        this.prefs = prefs;
        this.listener = l;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
        return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_folder, p, false));
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        FolderItem f = items.get(pos);
        h.tvName.setText(f.name);
        h.tvCount.setText(f.videos.size() + (f.videos.size() == 1 ? " video" : " videos"));
        boolean hasNew = false;
        for (VideoItem v : f.videos) {
            if (v.isNew() && !prefs.isWatched(v.path)) { hasNew = true; break; }
        }
        h.tvName.setTextColor(hasNew ? 0xFF3B82F6 : 0xFFE5E7EB);
        h.itemView.setOnClickListener(v -> listener.onClick(f));
        h.btnMore.setOnClickListener(v -> listener.onMore(f));
        h.itemView.setOnLongClickListener(v -> { listener.onMore(f); return true; });
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvName, tvCount;
        ImageView btnMore;
        VH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvFolderName);
            tvCount = v.findViewById(R.id.tvVideoCount);
            btnMore = v.findViewById(R.id.btnMoreFolder);
        }
    }
}

class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.VH> {
    interface OnVideoAction { void onPlay(int pos); void onMore(VideoItem item); void onToggleSelect(VideoItem item); }
    private final ArrayList<VideoItem> items;
    private final HashSet<String> selectedPaths;
    private final PrefsManager prefs;
    private final boolean pickerMode;
    private final OnVideoAction listener;
    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap v) { return v.getByteCount(); }
    };

    VideoAdapter(ArrayList<VideoItem> items, HashSet<String> selected, PrefsManager prefs, boolean pickerMode, OnVideoAction l) {
        this.items = items;
        this.selectedPaths = selected;
        this.prefs = prefs;
        this.pickerMode = pickerMode;
        this.listener = l;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
        return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_video, p, false));
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        VideoItem item = items.get(pos);
        String name = item.title != null ? item.title : "Video";
        if (!prefs.isShowExt() && name.contains(".")) name = name.substring(0, name.lastIndexOf('.'));
        h.tvTitle.setText(name);
        h.tvBadgeNew.setVisibility(item.isNew() && !item.isVaultItem && !prefs.isWatched(item.path) ? View.VISIBLE : View.GONE);
        h.tvBadgeSrt.setVisibility(item.hasSrt ? View.VISIBLE : View.GONE);
        h.tvBadge4k.setVisibility(item.is4K() ? View.VISIBLE : View.GONE);
        long saved = !item.isVaultItem && item.path != null ? prefs.getPosition(item.path) : 0;
        if (saved > 1000 && item.duration > 0) {
            h.tvMeta.setText(fmt(saved) + "/" + fmt(item.duration));
            h.thumbProgressTrack.setVisibility(View.VISIBLE);
            int tw = (int) (110 * h.itemView.getResources().getDisplayMetrics().density);
            ViewGroup.LayoutParams lp = h.thumbProgressFill.getLayoutParams();
            lp.width = Math.max(4, (int) (tw * Math.min(1f, saved / (float) item.duration)));
            h.thumbProgressFill.setLayoutParams(lp);
        } else {
            h.tvMeta.setText(item.isVaultItem ? "Encrypted • " + fmt(item.duration) : fmt(item.duration));
            h.thumbProgressTrack.setVisibility(View.GONE);
        }
        h.root.setBackgroundColor(selectedPaths.contains(item.path) ? 0xFF1C2B45 : 0x00000000);
        h.btnMore.setVisibility(pickerMode ? View.GONE : View.VISIBLE);
        h.ivThumb.setImageBitmap(null);
        h.ivThumb.setTag(item.path);
        Context appCtx = h.itemView.getContext().getApplicationContext();
        if (!item.isVaultItem && !item.isNetworkItem && item.path != null) {
            Bitmap cached = cache.get(item.path);
            if (cached != null) h.ivThumb.setImageBitmap(cached);
            else EXEC.execute(() -> {
                Bitmap b = null;
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.id != null) {
                        b = appCtx.getContentResolver().loadThumbnail(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(item.id)), new Size(320, 180), null);
                    }
                } catch (Exception ignored) {}
                if (b == null) try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b = ThumbnailUtils.createVideoThumbnail(new File(item.path), new Size(320, 180), null);
                    else b = ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Images.Thumbnails.MINI_KIND);
                } catch (Exception ignored) {}
                if (b != null) {
                    cache.put(item.path, b);
                    Bitmap fb = b;
                    main.post(() -> { if (item.path.equals(h.ivThumb.getTag())) h.ivThumb.setImageBitmap(fb); });
                }
            });
        }
        h.itemView.setOnClickListener(v -> {
            if (pickerMode || !selectedPaths.isEmpty()) listener.onToggleSelect(item);
            else {
                int p = h.getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION) listener.onPlay(p);
            }
        });
        h.itemView.setOnLongClickListener(v -> { listener.onToggleSelect(item); return true; });
        h.btnMore.setOnClickListener(v -> listener.onMore(item));
    }

    @Override public int getItemCount() { return items.size(); }

    private String fmt(long ms) {
        if (ms <= 0) return "00:00";
        long s = ms / 1000, hr = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return hr > 0 ? String.format(Locale.US, "%d:%02d:%02d", hr, m, sc) : String.format(Locale.US, "%02d:%02d", m, sc);
    }

    static class VH extends RecyclerView.ViewHolder {
        View root, thumbProgressTrack, thumbProgressFill;
        ImageView ivThumb, btnMore;
        TextView tvTitle, tvBadgeNew, tvBadgeSrt, tvBadge4k, tvMeta;
        VH(View v) {
            super(v);
            root = v.findViewById(R.id.videoRowRoot);
            ivThumb = v.findViewById(R.id.ivThumb);
            btnMore = v.findViewById(R.id.btnMoreVideo);
            tvTitle = v.findViewById(R.id.tvVideoTitle);
            tvBadgeNew = v.findViewById(R.id.tvBadgeNew);
            tvBadgeSrt = v.findViewById(R.id.tvBadgeSrt);
            tvBadge4k = v.findViewById(R.id.tvBadge4k);
            tvMeta = v.findViewById(R.id.tvVideoMeta);
            thumbProgressTrack = v.findViewById(R.id.thumbProgressTrack);
            thumbProgressFill = v.findViewById(R.id.thumbProgressFill);
        }
    }
}
