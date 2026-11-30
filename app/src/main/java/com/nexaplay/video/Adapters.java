package com.nexaplay.video;

import android.content.ContentUris;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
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
import android.view.ViewOutlineProvider;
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
    interface OnFolderClick { void onClick(FolderItem f); void onMore(FolderItem f, View anchor); }
    private final ArrayList<FolderItem> items;
    private final PrefsManager prefs;
    private final boolean isGrid;
    private final OnFolderClick listener;

    FolderAdapter(ArrayList<FolderItem> items, PrefsManager prefs, boolean isGrid, OnFolderClick l) {
        this.items = items;
        this.prefs = prefs;
        this.isGrid = isGrid;
        this.listener = l;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
        int layout = isGrid ? R.layout.item_folder_grid : R.layout.item_folder;
        return new VH(LayoutInflater.from(p.getContext()).inflate(layout, p, false));
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        FolderItem f = items.get(pos);
        h.tvName.setText(f.name);
        int newCount = 0;
        for (VideoItem v : f.videos) {
            if (v.isNew() && !prefs.isWatched(v.path)) newCount++;
        }
        String countStr = f.videos.size() + (f.videos.size() == 1 ? " video" : " videos");
        h.tvCount.setText(countStr);
        if (newCount > 0) {
            h.tvNewCount.setText(newCount > 99 ? "99+" : String.valueOf(newCount));
            h.tvNewCount.setVisibility(View.VISIBLE);
            h.tvName.setTextColor(prefs.getAccentColor());
        } else {
            h.tvNewCount.setVisibility(View.GONE);
            h.tvName.setTextColor(0xFFF3F4F6);
        }
        h.itemView.setOnClickListener(v -> listener.onClick(f));
        h.btnMore.setOnClickListener(v -> listener.onMore(f, v));
        h.itemView.setOnLongClickListener(v -> { listener.onMore(f, h.btnMore); return true; });
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvName, tvCount, tvNewCount;
        ImageView btnMore, ivFolderIcon;
        VH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvFolderName);
            tvCount = v.findViewById(R.id.tvVideoCount);
            btnMore = v.findViewById(R.id.btnMoreFolder);
            ivFolderIcon = v.findViewById(R.id.ivFolderIcon);
            tvNewCount = v.findViewById(R.id.tvFolderNewCount);
        }
    }
}

class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.VH> {
    interface OnVideoAction { void onPlay(int pos); void onMore(VideoItem item, View anchor); void onToggleSelect(VideoItem item); }
    private final ArrayList<VideoItem> items;
    private final HashSet<String> selectedPaths;
    private final PrefsManager prefs;
    private final boolean pickerMode;
    private final boolean isGrid;
    private final OnVideoAction listener;
    private int selectableBgResId = 0;
    private static final ExecutorService EXEC = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap v) { return v.getByteCount(); }
    };

    VideoAdapter(ArrayList<VideoItem> items, HashSet<String> selected, PrefsManager prefs, boolean pickerMode, boolean isGrid, OnVideoAction l) {
        this.items = items;
        this.selectedPaths = selected;
        this.prefs = prefs;
        this.pickerMode = pickerMode;
        this.isGrid = isGrid;
        this.listener = l;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup p, int vt) {
        if (selectableBgResId == 0) {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (p.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                selectableBgResId = tv.resourceId;
            }
        }
        int layout = isGrid ? R.layout.item_video_grid : R.layout.item_video;
        return new VH(LayoutInflater.from(p.getContext()).inflate(layout, p, false));
    }

    @Override public void onBindViewHolder(@NonNull VH h, int pos) {
        VideoItem item = items.get(pos);
        int accent = prefs.getAccentColor();
        boolean showBadges = prefs.isShowVideoBadges();

        String name = item.title != null ? item.title : "Video";
        if (!prefs.isShowExt() && name.contains(".")) name = name.substring(0, name.lastIndexOf('.'));
        h.tvTitle.setText(name);

        long saved = !item.isVaultItem && item.path != null ? prefs.getPosition(item.path) : 0;
        boolean hasProgress = saved > 1000 && item.duration > 0;
        h.tvTitle.setTextColor(hasProgress ? accent : 0xFFE5E7EB);

        h.tvBadgeNew.setVisibility(showBadges && item.isNew() && !item.isVaultItem && !prefs.isWatched(item.path) ? View.VISIBLE : View.GONE);
        h.tvBadgeSrt.setVisibility(showBadges && item.hasSrt ? View.VISIBLE : View.GONE);
        h.tvBadge4k.setVisibility(showBadges && item.is4K() ? View.VISIBLE : View.GONE);
        if (h.ivFavStar != null) {
            h.ivFavStar.setVisibility(!item.isVaultItem && item.path != null && prefs.isFavorite(item.path) ? View.VISIBLE : View.GONE);
        }

        if (h.tvThumbDuration != null) {
            h.tvThumbDuration.setText(fmt(item.duration));
            h.tvThumbDuration.setVisibility(showBadges && item.duration > 0 ? View.VISIBLE : View.GONE);
        }

        String resTag = qualityTag(item.width, item.height);
        String sizeTag = formatSize(item.size);
        if (hasProgress) {
            String progressText = fmt(saved) + "/" + fmt(item.duration);
            if (showBadges && !sizeTag.isEmpty()) progressText += " • " + sizeTag;
            h.tvMeta.setText(progressText);
            h.tvMeta.setTextColor(accent);
            if (showBadges) {
                h.thumbProgressTrack.setVisibility(View.VISIBLE);
                h.thumbProgressFill.setBackgroundColor(accent);
                final float ratio = Math.min(1f, saved / (float) item.duration);
                h.thumbProgressTrack.post(() -> {
                    int tw = h.thumbProgressTrack.getWidth();
                    if (tw <= 0) tw = (int) (134 * h.itemView.getResources().getDisplayMetrics().density);
                    ViewGroup.LayoutParams lp = h.thumbProgressFill.getLayoutParams();
                    lp.width = Math.max(6, (int) (tw * ratio));
                    h.thumbProgressFill.setLayoutParams(lp);
                });
            } else {
                h.thumbProgressTrack.setVisibility(View.GONE);
            }
        } else {
            h.tvMeta.setTextColor(0xFF8B93A1);
            if (showBadges) {
                StringBuilder meta = new StringBuilder();
                if (item.isVaultItem) meta.append("Encrypted");
                if (!resTag.isEmpty()) {
                    if (meta.length() > 0) meta.append(" • ");
                    meta.append(resTag);
                }
                if (!sizeTag.isEmpty()) {
                    if (meta.length() > 0) meta.append(" • ");
                    meta.append(sizeTag);
                }
                if (meta.length() == 0) meta.append(fmt(item.duration));
                h.tvMeta.setText(meta.toString());
            } else {
                h.tvMeta.setText(item.isVaultItem ? "Encrypted" : fmt(item.duration));
            }
            h.thumbProgressTrack.setVisibility(View.GONE);
        }

        if (selectedPaths.contains(item.path)) {
            h.root.setBackgroundColor(prefs.getAccentSoftColor());
        } else if (selectableBgResId != 0) {
            h.root.setBackgroundResource(selectableBgResId);
        } else {
            h.root.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        }
        h.btnMore.setVisibility(pickerMode ? View.GONE : View.VISIBLE);
        h.ivThumb.setImageBitmap(null);
        h.ivThumb.setTag(item.path);
        Context appCtx = h.itemView.getContext().getApplicationContext();
        if (!item.isVaultItem && item.path != null) {
            Bitmap cached = cache.get(item.path);
            if (cached != null) h.ivThumb.setImageBitmap(cached);
            else EXEC.execute(() -> {
                Bitmap b = null;
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.id != null) {
                        b = appCtx.getContentResolver().loadThumbnail(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(item.id)), new Size(360, 204), null);
                    }
                } catch (Exception ignored) {}
                if (b == null) try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b = ThumbnailUtils.createVideoThumbnail(new File(item.path), new Size(360, 204), null);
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
        h.btnMore.setOnClickListener(v -> listener.onMore(item, v));
    }

    @Override public int getItemCount() { return items.size(); }

    private String qualityTag(int w, int h) {
        int m = Math.min(w, h);
        if (m >= 2100 || w >= 3800) return "4K";
        if (m >= 1080) return "1080p";
        if (m >= 720) return "720p";
        if (m >= 480) return "480p";
        return "";
    }

    private String formatSize(long bytes) {
        if (bytes <= 0) return "";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 1024.0) return String.format(Locale.US, "%.1f GB", mb / 1024.0);
        return String.format(Locale.US, "%d MB", Math.max(1, Math.round(mb)));
    }

    private String fmt(long ms) {
        if (ms <= 0) return "00:00";
        long s = ms / 1000, hr = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return hr > 0 ? String.format(Locale.US, "%d:%02d:%02d", hr, m, sc) : String.format(Locale.US, "%02d:%02d", m, sc);
    }

    static class VH extends RecyclerView.ViewHolder {
        View root, thumbProgressTrack, thumbProgressFill, thumbContainer;
        ImageView ivThumb, btnMore, ivFavStar;
        TextView tvTitle, tvBadgeNew, tvBadgeSrt, tvBadge4k, tvMeta, tvThumbDuration;
        VH(View v) {
            super(v);
            root = v.findViewById(R.id.videoRowRoot);
            thumbContainer = v.findViewById(R.id.thumbContainer);
            if (thumbContainer != null) {
                final float radius = 8f * v.getResources().getDisplayMetrics().density;
                thumbContainer.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                    }
                });
                thumbContainer.setClipToOutline(true);
            }
            ivThumb = v.findViewById(R.id.ivThumb);
            btnMore = v.findViewById(R.id.btnMoreVideo);
            tvTitle = v.findViewById(R.id.tvVideoTitle);
            tvBadgeNew = v.findViewById(R.id.tvBadgeNew);
            tvBadgeSrt = v.findViewById(R.id.tvBadgeSrt);
            tvBadge4k = v.findViewById(R.id.tvBadge4k);
            tvMeta = v.findViewById(R.id.tvVideoMeta);
            tvThumbDuration = v.findViewById(R.id.tvThumbDuration);
            ivFavStar = v.findViewById(R.id.ivFavStar);
            thumbProgressTrack = v.findViewById(R.id.thumbProgressTrack);
            thumbProgressFill = v.findViewById(R.id.thumbProgressFill);
        }
    }
}
