package com.nexaplay.video;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

public class PrefsManager {
    private final SharedPreferences p;

    public PrefsManager(Context ctx) {
        p = ctx.getApplicationContext().getSharedPreferences("nexa_cfg", Context.MODE_PRIVATE);
    }

    public SharedPreferences raw() { return p; }
    public int getThemeMode() { return p.getInt("theme_mode", 2); }
    public void setThemeMode(int v) { p.edit().putInt("theme_mode", v).apply(); }
    public int getOrientationMode() { return p.getInt("orient_mode", 0); }
    public int getVolumeSide() { return p.getInt("vol_side", 1); }
    public int getBrightSide() { return p.getInt("bright_side", 0); }
    public float getVerticalSensitivity() { return p.getFloat("v_sens", 2.5f); }
    public int getSortMode() { return p.getInt("sort_mode", 0); }
    public boolean isSortAsc() { return p.getBoolean("sort_asc", true); }
    public void setSort(int m, boolean asc) { p.edit().putInt("sort_mode", m).putBoolean("sort_asc", asc).apply(); }
    public float getDefaultSpeed() { return p.getFloat("def_speed", 1.0f); }
    public void setDefaultSpeed(float s) { p.edit().putFloat("def_speed", s).apply(); }
    public boolean isResumeEnabled() { return p.getBoolean("resume_play", true); }
    public boolean isAutoNext() { return p.getBoolean("auto_next", true); }
    public int getSeekSec() { return p.getInt("seek_sec", 10); }
    public int getSwipeSeekSpanSec() { return p.getInt("swipe_span_sec", 180); }
    public int getAutoHideMs() { return p.getInt("autohide_ms", 4000); }
    public int getDecoderMode() { return p.getInt("decoder_mode", 0); }
    public void setDecoderMode(int d) { p.edit().putInt("decoder_mode", d).apply(); }
    public boolean isBgAudioDefault() { return p.getBoolean("bg_audio", false); }
    public boolean isAudioFocus() { return p.getBoolean("audio_focus", true); }
    public boolean isStereoMono() { return p.getBoolean("mono_audio", false); }
    public boolean isSubAutoLoad() { return p.getBoolean("sub_auto", true); }
    public int getSubSize() { return p.getInt("sub_size", 20); }
    public String getSubEncoding() { return p.getString("sub_enc", "UTF-8"); }
    public boolean isGestureTap() { return p.getBoolean("g_tap", true); }
    public boolean isGestureDblTap() { return p.getBoolean("g_dbl", true); }
    public boolean isGestureSwipeSeek() { return p.getBoolean("g_seek", true); }
    public boolean isGestureBright() { return p.getBoolean("g_bright", true); }
    public boolean isGestureVol() { return p.getBoolean("g_vol", true); }
    public boolean isGesturePinch() { return p.getBoolean("g_pinch", true); }
    public boolean isGestureLongPress() { return p.getBoolean("g_long", true); }
    public boolean isGridView() { return p.getBoolean("grid_view", false); }
    public void setGridView(boolean g) { p.edit().putBoolean("grid_view", g).apply(); }
    public boolean isShowHidden() { return p.getBoolean("show_hidden", false); }
    public boolean isShowExt() { return p.getBoolean("show_ext", true); }
    public int getAccentIndex() { return p.getInt("accent_idx", 0); }
    public void setAccentIndex(int idx) { p.edit().putInt("accent_idx", idx).apply(); }
    public int getAccentColor() {
        int[] cols = {0xFF4A89F3, 0xFF8B5CF6, 0xFF10B981, 0xFFF43F5E, 0xFFF59E0B};
        int idx = Math.max(0, Math.min(cols.length - 1, getAccentIndex()));
        return cols[idx];
    }
    public int getAccentSoftColor() {
        int[] cols = {0xFF20293D, 0xFF292145, 0xFF14352B, 0xFF3E1C28, 0xFF3B2B14};
        int idx = Math.max(0, Math.min(cols.length - 1, getAccentIndex()));
        return cols[idx];
    }
    public boolean isShowResumeFab() { return p.getBoolean("show_resume_fab", true); }
    public boolean isShowVideoBadges() { return p.getBoolean("show_video_badges", false); }
    public int getGridColumns() { return p.getInt("grid_cols", 2); }
    public boolean isShowRemainingTime() { return p.getBoolean("show_rem_time", true); }
    public boolean isShowPlayerClock() { return p.getBoolean("show_player_clock", true); }

    public void savePosition(String path, long pos) {
        p.edit().putLong("pos_" + path.hashCode(), pos).apply();
    }

    public long getPosition(String path) {
        return p.getLong("pos_" + path.hashCode(), 0);
    }

    public void markWatched(String path) {
        if (path == null) return;
        Set<String> s = new HashSet<>(p.getStringSet("watched", new HashSet<>()));
        s.add(path);
        p.edit().putStringSet("watched", s).apply();
    }

    public boolean isWatched(String path) {
        return path != null && p.getStringSet("watched", new HashSet<>()).contains(path);
    }

    public Set<String> getFavorites() {
        return new HashSet<>(p.getStringSet("favs", new HashSet<>()));
    }

    public void toggleFavorite(String path) {
        Set<String> s = getFavorites();
        if (s.contains(path)) s.remove(path); else s.add(path);
        p.edit().putStringSet("favs", s).apply();
    }

    public boolean isFavorite(String path) {
        return getFavorites().contains(path);
    }

    public Set<String> getExcludedFolders() {
        return new HashSet<>(p.getStringSet("excluded", new HashSet<>()));
    }

    public void excludeFolder(String name) {
        Set<String> s = getExcludedFolders();
        s.add(name);
        p.edit().putStringSet("excluded", s).apply();
    }

    public void clearExcludedFolders() {
        p.edit().remove("excluded").apply();
    }

    public void addToPlaylist(String name, ArrayList<VideoItem> items) {
        try {
            JSONObject obj = new JSONObject(p.getString("playlists", "{}"));
            JSONArray arr = obj.optJSONArray(name);
            if (arr == null) arr = new JSONArray();
            HashSet<String> existing = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) existing.add(arr.getString(i));
            for (VideoItem v : items) {
                if (v.path != null && !existing.contains(v.path)) {
                    arr.put(v.path);
                    existing.add(v.path);
                }
            }
            obj.put(name, arr);
            p.edit().putString("playlists", obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void deletePlaylist(String name) {
        try {
            JSONObject obj = new JSONObject(p.getString("playlists", "{}"));
            obj.remove(name);
            p.edit().putString("playlists", obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public void removeFromPlaylist(String name, String path) {
        try {
            JSONObject obj = new JSONObject(p.getString("playlists", "{}"));
            JSONArray arr = obj.optJSONArray(name);
            if (arr == null) return;
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                String val = arr.getString(i);
                if (!val.equals(path)) next.put(val);
            }
            obj.put(name, next);
            p.edit().putString("playlists", obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public ArrayList<String> getPlaylistNames() {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONObject o = new JSONObject(p.getString("playlists", "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) out.add(it.next());
        } catch (Exception ignored) {}
        return out;
    }

    public ArrayList<String> getPlaylistPaths(String name) {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(p.getString("playlists", "{}")).optJSONArray(name);
            if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    public void addHistory(String path, String title) {
        p.edit().putString("last_title", title).apply();
        String cur = p.getString("history", "");
        StringBuilder sb = new StringBuilder(path);
        int count = 1;
        for (String item : cur.split("\\|\\|")) {
            if (!item.isEmpty() && !item.equals(path) && count < 40) {
                sb.append("||").append(item);
                count++;
            }
        }
        p.edit().putString("history", sb.toString()).apply();
    }

    public String getLastTitle() { return p.getString("last_title", "Resume"); }

    public String[] getHistoryPaths() {
        String cur = p.getString("history", "");
        return cur.isEmpty() ? new String[0] : cur.split("\\|\\|");
    }

    public String getLastCrash() { return p.getString("last_crash", "No crashes recorded"); }
    public void resetAll() { p.edit().clear().apply(); }
}
