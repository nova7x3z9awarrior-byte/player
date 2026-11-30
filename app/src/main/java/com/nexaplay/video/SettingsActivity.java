package com.nexaplay.video;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.ArrayList;

public class SettingsActivity extends AppCompatActivity {
    private PrefsManager prefs;
    private LinearLayout container;
    private TextView tvSettingsEmpty;
    private final ArrayList<View> rows = new ArrayList<>();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_settings);
        View root = findViewById(R.id.settingsRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });

        prefs = new PrefsManager(this);
        container = findViewById(R.id.settingsContainer);
        tvSettingsEmpty = findViewById(R.id.tvSettingsEmpty);
        findViewById(R.id.btnSettingsBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnResetSettings).setOnClickListener(v -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Reset Settings").setMessage("Restore all preferences to defaults?")
                .setPositiveButton("Reset", (d, w) -> { prefs.resetAll(); buildRows(); Toast.makeText(this, "Reset complete", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Cancel", null)));
        ((EditText) findViewById(R.id.etSearchSettings)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().toLowerCase().trim();
                int visibleCount = 0;
                for (View r : rows) {
                    String tag = r.getTag() != null ? r.getTag().toString().toLowerCase() : "";
                    boolean match = q.isEmpty() || tag.contains(q);
                    r.setVisibility(match ? View.VISIBLE : View.GONE);
                    if (match) visibleCount++;
                }
                tvSettingsEmpty.setVisibility(visibleCount == 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        buildRows();
    }

    private void buildRows() {
        container.removeAllViews();
        rows.clear();
        addH("CUSTOMIZATION");
        addC("Accent Color", new String[]{"Cobalt Blue (Default)", "Royal Violet", "Emerald Green", "Crimson Rose", "Warm Amber"}, prefs.getAccentIndex(), i -> {
            prefs.setAccentIndex(i);
            buildRows();
            Toast.makeText(this, "Accent color updated", Toast.LENGTH_SHORT).show();
        });
        addS("Show Resume Floating Button", "Quick-resume button on library", prefs.isShowResumeFab(), v -> prefs.raw().edit().putBoolean("show_resume_fab", v).apply());
        addS("Detailed Video Badges", "Show NEW, SRT, 4K & progress bar", prefs.isShowVideoBadges(), v -> prefs.raw().edit().putBoolean("show_video_badges", v).apply());
        addC("Grid Columns", new String[]{"2 Columns (Default)", "3 Columns"}, prefs.getGridColumns() == 3 ? 1 : 0, i -> prefs.raw().edit().putInt("grid_cols", i == 1 ? 3 : 2).apply());
        addS("Show Remaining Time", "Display -00:00 instead of total", prefs.isShowRemainingTime(), v -> prefs.raw().edit().putBoolean("show_rem_time", v).apply());
        addS("Show Clock With Controls", "Display status bar time when tapped", prefs.isShowPlayerClock(), v -> prefs.raw().edit().putBoolean("show_player_clock", v).apply());

        addH("GENERAL");
        addC("Theme", new String[]{"System", "Light", "Dark (Default)"}, prefs.getThemeMode(), i -> prefs.setThemeMode(i));
        addI("App Version", "Suii Player v3.0");
        addA("View Last Crash Log", "Check diagnostic log", () -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Last Crash Log").setMessage(prefs.getLastCrash()).setPositiveButton("OK", null)));
        addH("PLAYER & GESTURES");
        addC("Default Orientation", new String[]{"Auto (Match Video)", "Landscape", "Portrait", "System Sensor"}, prefs.getOrientationMode(), i -> prefs.raw().edit().putInt("orient_mode", i).apply());
        addC("Volume Swipe Side", new String[]{"Left Side", "Right Side"}, prefs.getVolumeSide(), i -> { prefs.raw().edit().putInt("vol_side", i).putInt("bright_side", i == 0 ? 1 : 0).apply(); buildRows(); });
        addC("Brightness Swipe Side", new String[]{"Left Side", "Right Side"}, prefs.getBrightSide(), i -> { prefs.raw().edit().putInt("bright_side", i).putInt("vol_side", i == 0 ? 1 : 0).apply(); buildRows(); });
        addC("Volume / Brightness Sensitivity", new String[]{"Normal (1x)", "High (2.5x)", "Ultra (3.5x)"}, prefs.getVerticalSensitivity() < 1.5f ? 0 : prefs.getVerticalSensitivity() > 3.0f ? 2 : 1, i -> prefs.raw().edit().putFloat("v_sens", new float[]{1.0f, 2.5f, 3.5f}[i]).apply());
        addS("Resume Playback", "Continue from last position", prefs.isResumeEnabled(), v -> prefs.raw().edit().putBoolean("resume_play", v).apply());
        addS("Automatic Next Video", "Play next item when finished", prefs.isAutoNext(), v -> prefs.raw().edit().putBoolean("auto_next", v).apply());
        addC("Double-Tap Seek Interval", new String[]{"5s", "10s", "15s", "20s", "30s", "60s"}, idx(new int[]{5,10,15,20,30,60}, prefs.getSeekSec()), i -> prefs.raw().edit().putInt("seek_sec", new int[]{5,10,15,20,30,60}[i]).apply());
        addC("Swipe Seek Span", new String[]{"60s", "120s", "180s", "300s", "600s"}, idx(new int[]{60,120,180,300,600}, prefs.getSwipeSeekSpanSec()), i -> prefs.raw().edit().putInt("swipe_span_sec", new int[]{60,120,180,300,600}[i]).apply());
        addC("Auto-Hide Controls", new String[]{"2s", "4s", "6s", "10s"}, idx(new int[]{2000,4000,6000,10000}, prefs.getAutoHideMs()), i -> prefs.raw().edit().putInt("autohide_ms", new int[]{2000,4000,6000,10000}[i]).apply());
        addS("Tap Show/Hide Controls", "Single tap overlay", prefs.isGestureTap(), v -> prefs.raw().edit().putBoolean("g_tap", v).apply());
        addS("Double-Tap Seek/Play", "Left/Center/Right actions", prefs.isGestureDblTap(), v -> prefs.raw().edit().putBoolean("g_dbl", v).apply());
        addS("Horizontal Swipe Seek", "Drag left/right to seek", prefs.isGestureSwipeSeek(), v -> prefs.raw().edit().putBoolean("g_seek", v).apply());
        addS("Brightness Swipe", "Vertical brightness gesture", prefs.isGestureBright(), v -> prefs.raw().edit().putBoolean("g_bright", v).apply());
        addS("Volume Swipe", "Vertical volume gesture", prefs.isGestureVol(), v -> prefs.raw().edit().putBoolean("g_vol", v).apply());
        addS("Pinch to Zoom", "Scale video size", prefs.isGesturePinch(), v -> prefs.raw().edit().putBoolean("g_pinch", v).apply());
        addS("Long-Press Fast Speed", "Hold video for 2X speed", prefs.isGestureLongPress(), v -> prefs.raw().edit().putBoolean("g_long", v).apply());
        addH("DECODER & AUDIO");
        addC("Default Decoder", new String[]{"Auto", "HW", "HW+", "SW"}, prefs.getDecoderMode(), i -> prefs.setDecoderMode(i));
        addS("Background Audio", "Continue audio when minimized", prefs.isBgAudioDefault(), v -> prefs.raw().edit().putBoolean("bg_audio", v).apply());
        addS("Audio Focus", "Pause on other media", prefs.isAudioFocus(), v -> prefs.raw().edit().putBoolean("audio_focus", v).apply());
        addS("Mono Audio Output", "Combine stereo channels", prefs.isStereoMono(), v -> prefs.raw().edit().putBoolean("mono_audio", v).apply());
        addH("SUBTITLES & LIBRARY");
        addS("Auto-Load Subtitles", "Detect .srt/.ass files", prefs.isSubAutoLoad(), v -> prefs.raw().edit().putBoolean("sub_auto", v).apply());
        addC("Subtitle Font Size", new String[]{"Small", "Medium", "Large", "Extra Large"}, idx(new int[]{14,20,26,32}, prefs.getSubSize()), i -> prefs.raw().edit().putInt("sub_size", new int[]{14,20,26,32}[i]).apply());
        addC("Subtitle Encoding", new String[]{"UTF-8", "ISO-8859-1", "Windows-1256"}, 0, i -> prefs.raw().edit().putString("sub_enc", new String[]{"UTF-8","ISO-8859-1","Windows-1256"}[i]).apply());
        addS("Show Hidden Files", "Include dot-prefixed folders", prefs.isShowHidden(), v -> { prefs.raw().edit().putBoolean("show_hidden", v).apply(); MainActivity.markLibraryDirty(); });
        addS("Show File Extensions", "Display .mp4 / .mkv", prefs.isShowExt(), v -> prefs.raw().edit().putBoolean("show_ext", v).apply());
        addA("Unhide All Hidden Folders", "Restore hidden folders", () -> { prefs.clearExcludedFolders(); MainActivity.markLibraryDirty(); Toast.makeText(this, "Hidden folders restored", Toast.LENGTH_SHORT).show(); });
    }

    private int idx(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }

    private void addH(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextColor(prefs.getAccentColor());
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 18), UiHelper.dp(this, 16), UiHelper.dp(this, 6));
        tv.setTag(t);
        container.addView(tv);
        rows.add(tv);
    }

    private LinearLayout card() {
        LinearLayout r = new LinearLayout(this);
        android.util.TypedValue tvAttr = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvAttr, true);
        r.setBackgroundResource(tvAttr.resourceId);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(UiHelper.dp(this, 58));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        r.setLayoutParams(lp);
        r.setPadding(UiHelper.dp(this, 16), UiHelper.dp(this, 12), UiHelper.dp(this, 16), UiHelper.dp(this, 12));
        return r;
    }

    private void addS(String t, String s, boolean def, java.util.function.Consumer<Boolean> cb) {
        int accent = prefs.getAccentColor();
        int accentSoft = prefs.getAccentSoftColor();
        LinearLayout r = card();
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.setMarginEnd(UiHelper.dp(this, 12));
        c.setLayoutParams(clp);
        TextView t1 = new TextView(this);
        t1.setText(t); t1.setTextColor(0xFFF3F4F6); t1.setTextSize(15f);
        TextView t2 = new TextView(this);
        t2.setText(s); t2.setTextColor(0xFF9CA3AF); t2.setTextSize(12.5f);
        c.addView(t1); c.addView(t2);
        Switch sw = new Switch(this);
        sw.setChecked(def);
        sw.setThumbTintList(ColorStateList.valueOf(def ? accent : 0xFF9CA3AF));
        sw.setTrackTintList(ColorStateList.valueOf(def ? accentSoft : 0xFF232836));
        sw.setOnCheckedChangeListener((b, chk) -> {
            sw.setThumbTintList(ColorStateList.valueOf(chk ? accent : 0xFF9CA3AF));
            sw.setTrackTintList(ColorStateList.valueOf(chk ? accentSoft : 0xFF232836));
            cb.accept(chk);
        });
        r.addView(c); r.addView(sw);
        r.setTag(t + " " + s);
        container.addView(r);
        rows.add(r);
    }

    private void addC(String t, String[] o, int cur, java.util.function.IntConsumer cb) {
        int accent = prefs.getAccentColor();
        LinearLayout r = card();
        r.setOrientation(LinearLayout.HORIZONTAL);
        TextView t1 = new TextView(this);
        t1.setText(t); t1.setTextColor(0xFFF3F4F6); t1.setTextSize(15f);
        LinearLayout.LayoutParams t1lp = new LinearLayout.LayoutParams(0, -2, 1f);
        t1lp.setMarginEnd(UiHelper.dp(this, 12));
        t1.setLayoutParams(t1lp);
        TextView t2 = new TextView(this);
        t2.setText(o[Math.max(0, Math.min(cur, o.length - 1))]);
        t2.setTextColor(accent); t2.setTextSize(13f); t2.setTypeface(Typeface.DEFAULT_BOLD);
        r.addView(t1); r.addView(t2);
        r.setTag(t);
        r.setOnClickListener(v -> UiHelper.showDialog(UiHelper.dialogBuilder(this).setTitle(t).setItems(o, (d, w) -> { t2.setText(o[w]); cb.accept(w); })));
        container.addView(r);
        rows.add(r);
    }

    private void addA(String t, String s, Runnable a) {
        LinearLayout r = card();
        r.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(t); t1.setTextColor(0xFFF3F4F6); t1.setTextSize(15f);
        TextView t2 = new TextView(this);
        t2.setText(s); t2.setTextColor(prefs.getAccentColor()); t2.setTextSize(12.5f);
        r.addView(t1); r.addView(t2);
        r.setTag(t + " " + s);
        r.setOnClickListener(v -> a.run());
        container.addView(r);
        rows.add(r);
    }

    private void addI(String t, String s) {
        LinearLayout r = card();
        r.setOrientation(LinearLayout.VERTICAL);
        TextView t1 = new TextView(this);
        t1.setText(t); t1.setTextColor(0xFFF3F4F6); t1.setTextSize(15f);
        TextView t2 = new TextView(this);
        t2.setText(s); t2.setTextColor(0xFF9CA3AF); t2.setTextSize(12.5f);
        r.addView(t1); r.addView(t2);
        r.setTag(t + " " + s);
        container.addView(r);
        rows.add(r);
    }
}
