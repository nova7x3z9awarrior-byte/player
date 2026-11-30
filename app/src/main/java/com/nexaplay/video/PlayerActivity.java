package com.nexaplay.video;

import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.app.ProgressDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.ScaleGestureDetector;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

public class PlayerActivity extends AppCompatActivity {
    private LibVLC mLibVLC;
    private MediaPlayer mMediaPlayer;
    private VLCVideoLayout mVideoLayout;
    private PrefsManager prefs;
    private VaultManager vaultManager;

    private RelativeLayout controlsOverlay;
    private LinearLayout verticalHudPill, seekHudContainer;
    private View nightOverlay, verticalFillBar;
    private FrameLayout verticalTrackBox;
    private TextView tvTitle, tvCurrentTime, tvRemainingTime, tvGestureHud, tvFastBadge, tvVerticalPercent, tvSeekTarget, tvSeekDelta;
    private ImageView btnPlayPause, btnLockScreen, btnUnlock, ivVerticalIcon, btnBgPlay, btnMute;
    private SeekBar seekBar;

    private boolean isLocked = false, kidsLock = false, isBgPlay = false, isNightMode = false, isMuted = false, isDraggingSeek = false, isLongPressing = false, pendingResumeApplied = false;
    private long pendingResumeMs = 0, abPointA = -1, abPointB = -1, audioDelayMs = 0, subDelayMs = 0, totalLen = 0;
    private int decoderMode, repeatMode = 0, ratioMode = 0, volumeBoost = 100;
    private float zoomScale = 1.0f, currentSpeed = 1.0f;
    private final float[] speeds = {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 3.0f, 4.0f};
    private File tempVaultFile = null, tempSubFile = null, tempIntentVideoFile = null;
    private VideoItem activeVaultItem = null;
    private AudioManager.OnAudioFocusChangeListener focusListener;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideRun = () -> {
        if (!isFinishing() && !isDestroyed() && controlsOverlay != null && mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            controlsOverlay.setVisibility(View.GONE);
            hideSystemUI();
        }
    };
    private final Runnable hideHudRun = () -> {
        if (!isDestroyed()) {
            verticalHudPill.setVisibility(View.GONE);
            seekHudContainer.setVisibility(View.GONE);
            tvGestureHud.setVisibility(View.GONE);
        }
    };
    private final Runnable sleepStopRun = () -> {
        if (mMediaPlayer != null) mMediaPlayer.pause();
        finish();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        setContentView(R.layout.activity_player);

        prefs = new PrefsManager(this);
        vaultManager = new VaultManager(this);
        decoderMode = prefs.getDecoderMode();
        isBgPlay = prefs.isBgAudioDefault() || PlaylistHolder.startInBg;
        currentSpeed = prefs.getDefaultSpeed();

        mVideoLayout = findViewById(R.id.vlcVideoLayout);
        nightOverlay = findViewById(R.id.nightOverlay);
        controlsOverlay = findViewById(R.id.controlsOverlay);
        verticalHudPill = findViewById(R.id.verticalHudPill);
        tvVerticalPercent = findViewById(R.id.tvVerticalPercent);
        verticalTrackBox = findViewById(R.id.verticalTrackBox);
        verticalFillBar = findViewById(R.id.verticalFillBar);
        ivVerticalIcon = findViewById(R.id.ivVerticalIcon);
        seekHudContainer = findViewById(R.id.seekHudContainer);
        tvSeekTarget = findViewById(R.id.tvSeekTarget);
        tvSeekDelta = findViewById(R.id.tvSeekDelta);
        tvTitle = findViewById(R.id.tvPlayerTitle);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvRemainingTime = findViewById(R.id.tvRemainingTime);
        tvGestureHud = findViewById(R.id.tvGestureHud);
        tvFastBadge = findViewById(R.id.tvFastBadge);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnLockScreen = findViewById(R.id.btnLockScreen);
        btnUnlock = findViewById(R.id.btnUnlock);
        btnBgPlay = findViewById(R.id.btnBgPlay);
        btnMute = findViewById(R.id.btnMute);
        seekBar = findViewById(R.id.seekBar);

        ViewCompat.setOnApplyWindowInsetsListener(controlsOverlay, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(sys.left, 0, sys.right, sys.bottom);
            return insets;
        });
        hideSystemUI();

        handleLaunchIntent(getIntent());

        try {
            ArrayList<String> opts = new ArrayList<>();
            opts.add("--aout=opensles");
            opts.add("--audio-time-stretch");
            opts.add("--input-fast-seek");
            opts.add("--file-caching=600");
            opts.add("--network-caching=400");
            opts.add("--drop-late-frames");
            opts.add("--skip-frames");
            opts.add("--avcodec-fast");
            opts.add("--avcodec-threads=0");
            opts.add("--no-stats");
            opts.add("--freetype-fontsize=" + prefs.getSubSize());
            opts.add("--subsdec-encoding=" + prefs.getSubEncoding());
            if (prefs.isStereoMono()) opts.add("--stereo-mode=4");
            mLibVLC = new LibVLC(this, opts);
            mMediaPlayer = new MediaPlayer(mLibVLC);
            mMediaPlayer.attachViews(mVideoLayout, null, true, false);
        } catch (Throwable t) {
            Toast.makeText(this, "Player error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        updateBgPlayTint();
        setupEvents();
        setupButtons();
        setupGestures();

        if (prefs.isAudioFocus()) {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                focusListener = fc -> {
                    if (fc == AudioManager.AUDIOFOCUS_LOSS && mMediaPlayer != null && mMediaPlayer.isPlaying()) {
                        mMediaPlayer.pause();
                    }
                };
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        }

        playCurrentIndex();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
        playCurrentIndex();
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && data != null) {
            VideoItem ext = new VideoItem();
            ext.title = resolveDisplayName(data);
            if ("content".equalsIgnoreCase(data.getScheme())) {
                File copied = copyUriToCache(data, "ext_vid_" + System.currentTimeMillis() + ".mp4");
                if (copied != null) {
                    if (tempIntentVideoFile != null && tempIntentVideoFile.exists()) tempIntentVideoFile.delete();
                    tempIntentVideoFile = copied;
                    ext.path = copied.getAbsolutePath();
                } else {
                    ext.path = data.toString();
                }
            } else if ("file".equalsIgnoreCase(data.getScheme()) && data.getPath() != null) {
                ext.path = data.getPath();
            } else {
                ext.path = data.toString();
                ext.isNetworkItem = true;
            }
            PlaylistHolder.currentList = new ArrayList<>();
            PlaylistHolder.currentList.add(ext);
            PlaylistHolder.currentIndex = 0;
        } else if (PlaylistHolder.currentList.isEmpty() && intent.hasExtra("fallback_path")) {
            VideoItem fb = new VideoItem();
            fb.path = intent.getStringExtra("fallback_path");
            fb.title = intent.getStringExtra("fallback_title");
            PlaylistHolder.currentList.add(fb);
            PlaylistHolder.currentIndex = 0;
        }
    }

    private String resolveDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Exception ignored) {}
        String last = uri.getLastPathSegment();
        return last != null && !last.isEmpty() ? last : "Video";
    }

    private File copyUriToCache(Uri uri, String fileName) {
        File out = new File(getCacheDir(), fileName);
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream fos = new FileOutputStream(out)) {
            if (in == null) return null;
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            return out;
        } catch (Exception e) {
            out.delete();
            return null;
        }
    }

    private void updateBgPlayTint() {
        if (btnBgPlay != null) {
            btnBgPlay.setImageTintList(isBgPlay ? ColorStateList.valueOf(0xFF64B5F6) : null);
            btnBgPlay.setAlpha(1.0f);
        }
    }

    private void applyAutoOrientation(String filePath, VideoItem item) {
        int om = prefs.getOrientationMode();
        if (om == 1) { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); return; }
        if (om == 2) { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT); return; }
        if (om == 3) { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR); return; }
        int w = item.width, h = item.height;
        if (filePath != null && !filePath.startsWith("http") && !filePath.startsWith("rtsp")) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(filePath);
                String sw = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                String sh = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                String rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                if (sw != null && sh != null) { w = Integer.parseInt(sw); h = Integer.parseInt(sh); }
                if ("90".equals(rot) || "270".equals(rot)) { int tmp = w; w = h; h = tmp; }
            } catch (Exception ignored) {} finally {
                try { mmr.release(); } catch (Exception ignored) {}
            }
        }
        if (w > 0 && h > 0) {
            setRequestedOrientation(h > w ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
        }
    }

    private void hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    private void showSystemNavigationBar() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars());
                c.show(WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    private void playCurrentIndex() {
        if (PlaylistHolder.currentList == null || PlaylistHolder.currentList.isEmpty()) { finish(); return; }
        if (PlaylistHolder.currentIndex < 0) PlaylistHolder.currentIndex = 0;
        if (PlaylistHolder.currentIndex >= PlaylistHolder.currentList.size()) PlaylistHolder.currentIndex = 0;
        VideoItem item = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        tvTitle.setText(item.title != null ? item.title : "Video");
        abPointA = -1;
        abPointB = -1;
        cleanupVaultPlay();
        if (!item.isVaultItem && !item.isNetworkItem && item.path != null) {
            prefs.addHistory(item.path, item.title);
            prefs.markWatched(item.path);
        }
        if (item.isVaultItem) {
            ProgressDialog pd = ProgressDialog.show(this, "Opening", "Preparing private video...", true, false);
            new Thread(() -> {
                File f = vaultManager.getPlayableFile(item);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    pd.dismiss();
                    if (f != null && f.exists()) {
                        activeVaultItem = item;
                        if (f.getAbsolutePath().contains("/cache/")) tempVaultFile = f;
                        applyAutoOrientation(f.getAbsolutePath(), item);
                        startMedia(f.getAbsolutePath(), item.path);
                    } else {
                        Toast.makeText(this, "Decryption failed", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                });
            }).start();
        } else if (item.path != null) {
            applyAutoOrientation(item.path, item);
            startMedia(item.path, item.path);
        } else {
            finish();
        }
    }

    private void startMedia(String playPath, String keyPath) {
        if (mLibVLC == null || mMediaPlayer == null) return;
        try {
            Media media = (playPath.startsWith("http") || playPath.startsWith("rtsp") || playPath.startsWith("content://"))
                    ? new Media(mLibVLC, Uri.parse(playPath))
                    : new Media(mLibVLC, playPath);
            media.addOption(":input-fast-seek");
            media.addOption(":file-caching=600");
            if (decoderMode == 3) media.setHWDecoderEnabled(false, false);
            else media.setHWDecoderEnabled(true, decoderMode == 2);
            mMediaPlayer.setMedia(media);
            media.release();
            pendingResumeApplied = false;
            totalLen = 0;
            pendingResumeMs = (prefs.isResumeEnabled() && keyPath != null && !playPath.startsWith("http")) ? prefs.getPosition(keyPath) : 0;
            mMediaPlayer.setRate(currentSpeed);
            mMediaPlayer.setVolume(isMuted ? 0 : volumeBoost);
            mMediaPlayer.play();
            if (prefs.isSubAutoLoad() && !playPath.startsWith("http")) {
                int dot = playPath.lastIndexOf('.');
                if (dot > 0) {
                    String base = playPath.substring(0, dot);
                    for (String ext : new String[]{".srt", ".ass", ".ssa", ".sub", ".txt"}) {
                        File sf = new File(base + ext);
                        if (sf.exists()) {
                            mMediaPlayer.addSlave(Media.Slave.Type.Subtitle, Uri.fromFile(sf), true);
                            break;
                        }
                    }
                }
            }
            scheduleHide();
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open video", Toast.LENGTH_SHORT).show();
        }
    }

    private void seekToPosition(long positionMs) {
        if (mMediaPlayer == null) return;
        long length = Math.max(0, mMediaPlayer.getLength());
        long target = Math.max(0, length > 0 ? Math.min(length, positionMs) : positionMs);
        mMediaPlayer.setTime(target);
        if (!isDraggingSeek) {
            seekBar.setProgress((int) target);
            tvCurrentTime.setText(fmt(target));
            tvRemainingTime.setText("-" + fmt(Math.max(0, Math.max(totalLen, length) - target)));
        }
    }

    private void setupEvents() {
        mMediaPlayer.setEventListener(ev -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || mMediaPlayer == null) return;
            if (ev.type == MediaPlayer.Event.LengthChanged) {
                long len = ev.getLengthChanged();
                if (len > 0) {
                    totalLen = len;
                    seekBar.setMax((int) len);
                    tvRemainingTime.setText("-" + fmt(len));
                }
            } else if (ev.type == MediaPlayer.Event.TimeChanged) {
                long t = ev.getTimeChanged();
                if (abPointA >= 0 && abPointB > abPointA && t >= abPointB) mMediaPlayer.setTime(abPointA);
                if (!isDraggingSeek) {
                    seekBar.setProgress((int) t);
                    tvCurrentTime.setText(fmt(t));
                    tvRemainingTime.setText("-" + fmt(Math.max(0, totalLen - t)));
                }
            } else if (ev.type == MediaPlayer.Event.Playing) {
                btnPlayPause.setImageResource(R.drawable.ic_pause);
                if (!pendingResumeApplied && pendingResumeMs > 3000) {
                    pendingResumeApplied = true;
                    mMediaPlayer.setTime(pendingResumeMs);
                }
            } else if (ev.type == MediaPlayer.Event.Paused) {
                btnPlayPause.setImageResource(R.drawable.ic_play);
                handler.removeCallbacks(hideRun);
            } else if (ev.type == MediaPlayer.Event.EndReached) {
                btnPlayPause.setImageResource(R.drawable.ic_play);
                if (repeatMode == 1) playCurrentIndex();
                else if (PlaylistHolder.currentIndex + 1 < PlaylistHolder.currentList.size() && (prefs.isAutoNext() || repeatMode == 2)) {
                    PlaylistHolder.currentIndex++;
                    playCurrentIndex();
                } else if (repeatMode == 2) {
                    PlaylistHolder.currentIndex = 0;
                    playCurrentIndex();
                }
            } else if (ev.type == MediaPlayer.Event.EncounteredError) {
                Toast.makeText(this, "Playback error — try switching HW/SW", Toast.LENGTH_SHORT).show();
            }
        }));

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                if (u) {
                    tvCurrentTime.setText(fmt(p));
                    tvRemainingTime.setText("-" + fmt(Math.max(0, totalLen - p)));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                isDraggingSeek = true;
                handler.removeCallbacks(hideRun);
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                isDraggingSeek = false;
                if (mMediaPlayer != null) mMediaPlayer.setTime(sb.getProgress());
                scheduleHide();
            }
        });
    }

    private void setupButtons() {
        findViewById(R.id.btnPlayerBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnPlaylistQueue).setOnClickListener(v -> { scheduleHide(); showQueueDialog(); });
        findViewById(R.id.btnScreenshot).setOnClickListener(v -> { scheduleHide(); takeScreenshot(); });

        btnMute.setOnClickListener(v -> {
            isMuted = !isMuted;
            if (mMediaPlayer != null) mMediaPlayer.setVolume(isMuted ? 0 : volumeBoost);
            btnMute.setImageResource(isMuted ? R.drawable.ic_mute : R.drawable.ic_volume);
            btnMute.setAlpha(isMuted ? 0.85f : 1.0f);
            showHud(isMuted ? "Muted" : "Unmuted");
            scheduleHide();
        });

        findViewById(R.id.btnRotate).setOnClickListener(v -> { toggleOrientation(); scheduleHide(); });

        btnPlayPause.setOnClickListener(v -> {
            if (mMediaPlayer != null) {
                if (mMediaPlayer.isPlaying()) {
                    mMediaPlayer.pause();
                    btnPlayPause.setImageResource(R.drawable.ic_play);
                    handler.removeCallbacks(hideRun);
                } else {
                    mMediaPlayer.play();
                    btnPlayPause.setImageResource(R.drawable.ic_pause);
                    scheduleHide();
                }
            }
        });

        findViewById(R.id.btnSeekBack10).setOnClickListener(v -> {
            if (mMediaPlayer != null) {
                long step = 10000L;
                long t = Math.max(0, mMediaPlayer.getTime() - step);
                seekToPosition(t);
                showSeekHud(t, -step);
            }
            scheduleHide();
        });

        findViewById(R.id.btnSeekForward10).setOnClickListener(v -> {
            if (mMediaPlayer != null) {
                long step = 10000L;
                long max = Math.max(totalLen, mMediaPlayer.getLength());
                long cur = mMediaPlayer.getTime();
                long t = max > 0 ? Math.min(max, cur + step) : cur + step;
                seekToPosition(t);
                showSeekHud(t, step);
            }
            scheduleHide();
        });

        findViewById(R.id.btnFullscreen).setOnClickListener(v -> {
            cycleAspectRatio();
            scheduleHide();
        });
        findViewById(R.id.btnFullscreen).setOnLongClickListener(v -> {
            toggleOrientation();
            scheduleHide();
            return true;
        });

        findViewById(R.id.btnPrevVideo).setOnClickListener(v -> {
            if (PlaylistHolder.currentIndex > 0) {
                saveCurrentPos();
                PlaylistHolder.currentIndex--;
                playCurrentIndex();
            } else {
                showHud("First video in queue");
            }
            scheduleHide();
        });

        findViewById(R.id.btnNextVideo).setOnClickListener(v -> {
            if (PlaylistHolder.currentIndex + 1 < PlaylistHolder.currentList.size()) {
                saveCurrentPos();
                PlaylistHolder.currentIndex++;
                playCurrentIndex();
            } else {
                showHud("Last video in queue");
            }
            scheduleHide();
        });

        findViewById(R.id.btnAudioTrack).setOnClickListener(v -> { scheduleHide(); showTrackDialog(true); });
        findViewById(R.id.btnSubtitles).setOnClickListener(v -> { scheduleHide(); showTrackDialog(false); });

        btnBgPlay.setOnClickListener(v -> {
            isBgPlay = !isBgPlay;
            updateBgPlayTint();
            showHud(isBgPlay ? "Background Play: ON" : "Background Play: OFF");
            scheduleHide();
        });

        findViewById(R.id.btnSpeed).setOnClickListener(v -> { scheduleHide(); showSpeedDialog(); });
        findViewById(R.id.btnPlaybackMore).setOnClickListener(v -> {
            handler.removeCallbacks(hideRun);
            showPlaybackMenu(v);
        });

        btnLockScreen.setOnClickListener(v -> {
            isLocked = true;
            kidsLock = false;
            controlsOverlay.setVisibility(View.GONE);
            hideSystemUI();
            btnUnlock.setVisibility(View.VISIBLE);
        });
        btnLockScreen.setOnLongClickListener(v -> {
            isLocked = true;
            kidsLock = true;
            controlsOverlay.setVisibility(View.GONE);
            hideSystemUI();
            btnUnlock.setVisibility(View.VISIBLE);
            showHud("Kids Lock Active (Long-press to unlock)");
            return true;
        });

        btnUnlock.setOnClickListener(v -> {
            if (!kidsLock) {
                isLocked = false;
                btnUnlock.setVisibility(View.GONE);
                showControls();
            } else {
                showHud("Long-press lock to exit");
            }
        });
        btnUnlock.setOnLongClickListener(v -> {
            isLocked = false;
            kidsLock = false;
            btnUnlock.setVisibility(View.GONE);
            showControls();
            return true;
        });

        findViewById(R.id.btnPip).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                try {
                    controlsOverlay.setVisibility(View.GONE);
                    PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
                    int w = mVideoLayout.getWidth();
                    int h = mVideoLayout.getHeight();
                    if (w > 0 && h > 0) {
                        float r = (float) w / h;
                        if (r >= 0.4184f && r <= 2.39f) builder.setAspectRatio(new Rational(w, h));
                    }
                    enterPictureInPictureMode(builder.build());
                } catch (Exception e) {
                    showHud("PiP unavailable");
                }
            } else {
                showHud("PiP not supported");
            }
        });
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            controlsOverlay.setVisibility(View.GONE);
            btnUnlock.setVisibility(View.GONE);
        } else if (!isLocked) {
            showControls();
        }
    }

    private void showQueueDialog() {
        if (PlaylistHolder.currentList.isEmpty()) return;
        String[] names = new String[PlaylistHolder.currentList.size()];
        for (int i = 0; i < names.length; i++) {
            String title = PlaylistHolder.currentList.get(i).title;
            names[i] = (i == PlaylistHolder.currentIndex ? "▶ " : "") + (title != null ? title : "Video");
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Playing Queue")
                .setItems(names, (d, w) -> {
                    if (w != PlaylistHolder.currentIndex) {
                        saveCurrentPos();
                        PlaylistHolder.currentIndex = w;
                        playCurrentIndex();
                    }
                }).show();
    }

    private void showPlaybackMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Decoder (HW / SW)");
        pm.getMenu().add(0, 2, 1, "Audio Effect & Sync");
        pm.getMenu().add(0, 3, 2, "Equalizer");
        pm.getMenu().add(0, 4, 3, "Aspect Ratio");
        pm.getMenu().add(0, 5, 4, "A-B Repeat (" + (abPointA < 0 ? "Set A" : abPointB < 0 ? "Set B" : "Clear") + ")");
        pm.getMenu().add(0, 6, 5, "Loop Mode: " + new String[]{"Off", "One", "All"}[repeatMode]);
        pm.getMenu().add(0, 7, 6, "Shuffle Queue");
        pm.getMenu().add(0, 8, 7, "Sleep Timer");
        pm.getMenu().add(0, 9, 8, isNightMode ? "Night Mode: ON" : "Night Mode: OFF");
        pm.getMenu().add(0, 10, 9, "Frame Step (+1 Frame)");
        pm.getMenu().add(0, 11, 10, "Video Info");
        pm.getMenu().add(0, 12, 11, "Player Settings");
        pm.setOnDismissListener(menu -> scheduleHide());
        pm.setOnMenuItemClickListener(m -> {
            int id = m.getItemId();
            if (id == 1) showDecoderDialog();
            else if (id == 2) showAudioEffectDialog();
            else if (id == 3) showEqualizerDialog();
            else if (id == 4) cycleAspectRatio();
            else if (id == 5 && mMediaPlayer != null) {
                if (abPointA < 0) { abPointA = mMediaPlayer.getTime(); showHud("Point A Set"); }
                else if (abPointB < 0) { abPointB = mMediaPlayer.getTime(); showHud("A-B Loop Active"); }
                else { abPointA = -1; abPointB = -1; showHud("A-B Cleared"); }
            } else if (id == 6) {
                repeatMode = (repeatMode + 1) % 3;
                showHud("Loop: " + new String[]{"Off", "One", "All"}[repeatMode]);
            } else if (id == 7 && PlaylistHolder.currentList.size() > 1) {
                VideoItem cur = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
                Collections.shuffle(PlaylistHolder.currentList);
                PlaylistHolder.currentIndex = Math.max(0, PlaylistHolder.currentList.indexOf(cur));
                showHud("Shuffled");
            } else if (id == 8) showSleepDialog();
            else if (id == 9) { isNightMode = !isNightMode; nightOverlay.setVisibility(isNightMode ? View.VISIBLE : View.GONE); }
            else if (id == 10 && mMediaPlayer != null) {
                if (mMediaPlayer.isPlaying()) mMediaPlayer.pause();
                seekToPosition(mMediaPlayer.getTime() + 42);
                showHud("Step +1 Frame");
            } else if (id == 11 && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
                VideoItem vi = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Video Info")
                        .setMessage("File: " + vi.title + "\nResolution: " + vi.width + "x" + vi.height
                                + "\nDecoder: " + new String[]{"Auto", "HW", "HW+", "SW"}[decoderMode]
                                + "\nSpeed: " + currentSpeed + "x")
                        .setPositiveButton("OK", null).show();
            } else if (id == 12) startActivity(new Intent(this, SettingsActivity.class));
            return true;
        });
        pm.show();
    }

    private void toggleOrientation() {
        setRequestedOrientation(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private Dialog createRoundedTrackDialog(View root) {
        Dialog dialog = new Dialog(this);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setLayout((int) Math.min(getResources().getDisplayMetrics().widthPixels * 0.85f, 360 * getResources().getDisplayMetrics().density), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        return dialog;
    }

    private CheckBox makeDialogCheck(String text, boolean checked, View.OnClickListener click) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextColor(Color.WHITE);
        cb.setTextSize(14f);
        cb.setButtonTintList(ColorStateList.valueOf(0xFF64B5F6));
        cb.setChecked(checked);
        cb.setPadding(8, 12, 8, 12);
        cb.setOnClickListener(click);
        return cb;
    }

    private void showDecoderDialog() {
        if (mMediaPlayer == null) return;
        View root = getLayoutInflater().inflate(R.layout.dialog_tracks, null);
        ((TextView) root.findViewById(R.id.tvDialogTitle)).setText("Decoder");
        root.findViewById(R.id.rowOpenExternal).setVisibility(View.GONE);
        LinearLayout list = root.findViewById(R.id.trackListContainer);
        Dialog dialog = createRoundedTrackDialog(root);
        String[] names = {"Auto", "HW (Hardware)", "HW+ (Hardware+)", "SW (Software)"};
        for (int i = 0; i < names.length; i++) {
            int mode = i;
            list.addView(makeDialogCheck(names[i], decoderMode == mode, v -> {
                decoderMode = mode;
                long pos = mMediaPlayer.getTime();
                VideoItem it = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
                String p = (it.isVaultItem && tempVaultFile != null) ? tempVaultFile.getAbsolutePath() : it.path;
                startMedia(p, it.path);
                pendingResumeApplied = true;
                handler.postDelayed(() -> { if (mMediaPlayer != null && !isDestroyed()) mMediaPlayer.setTime(pos); }, 200);
                dialog.dismiss();
                showHud("Decoder: " + names[mode]);
            }));
        }
        root.findViewById(R.id.rowTrackSettings).setOnClickListener(v -> { dialog.dismiss(); startActivity(new Intent(this, SettingsActivity.class)); });
        dialog.show();
    }

    private void showAudioEffectDialog() {
        View root = getLayoutInflater().inflate(R.layout.dialog_tracks, null);
        ((TextView) root.findViewById(R.id.tvDialogTitle)).setText("Audio Effect");
        root.findViewById(R.id.rowOpenExternal).setVisibility(View.GONE);
        LinearLayout list = root.findViewById(R.id.trackListContainer);
        Dialog dialog = createRoundedTrackDialog(root);
        int[] boosts = {100, 125, 150, 200};
        String[] bNames = {"Volume 100% (Normal)", "Volume Boost 125%", "Volume Boost 150%", "Volume Boost 200% (Max)"};
        for (int i = 0; i < boosts.length; i++) {
            int bv = boosts[i];
            list.addView(makeDialogCheck(bNames[i], volumeBoost == bv, v -> {
                volumeBoost = bv;
                if (!isMuted && mMediaPlayer != null) mMediaPlayer.setVolume(volumeBoost);
                dialog.dismiss();
                showHud("Boost: " + volumeBoost + "%");
            }));
        }
        list.addView(makeDialogCheck("Audio Sync: -100 ms (" + audioDelayMs + "ms)", false, v -> { audioDelayMs -= 100; if (mMediaPlayer != null) mMediaPlayer.setAudioDelay(audioDelayMs * 1000L); dialog.dismiss(); showHud("Audio Delay: " + audioDelayMs + "ms"); }));
        list.addView(makeDialogCheck("Audio Sync: +100 ms (" + audioDelayMs + "ms)", false, v -> { audioDelayMs += 100; if (mMediaPlayer != null) mMediaPlayer.setAudioDelay(audioDelayMs * 1000L); dialog.dismiss(); showHud("Audio Delay: " + audioDelayMs + "ms"); }));
        list.addView(makeDialogCheck("Reset Audio Sync (0 ms)", audioDelayMs == 0, v -> { audioDelayMs = 0; if (mMediaPlayer != null) mMediaPlayer.setAudioDelay(0); dialog.dismiss(); showHud("Audio Sync Reset"); }));
        root.findViewById(R.id.rowTrackSettings).setOnClickListener(v -> { dialog.dismiss(); startActivity(new Intent(this, SettingsActivity.class)); });
        dialog.show();
    }

    private void showTrackDialog(boolean isAudio) {
        if (mMediaPlayer == null) return;
        MediaPlayer.TrackDescription[] tracks = isAudio ? mMediaPlayer.getAudioTracks() : mMediaPlayer.getSpuTracks();
        if (tracks == null) tracks = new MediaPlayer.TrackDescription[0];
        View root = getLayoutInflater().inflate(R.layout.dialog_tracks, null);
        ((TextView) root.findViewById(R.id.tvDialogTitle)).setText(isAudio ? "Audio Track" : "Subtitle");
        root.findViewById(R.id.rowOpenExternal).setVisibility(isAudio ? View.GONE : View.VISIBLE);
        LinearLayout list = root.findViewById(R.id.trackListContainer);
        Dialog dialog = createRoundedTrackDialog(root);
        root.findViewById(R.id.rowOpenExternal).setOnClickListener(v -> {
            dialog.dismiss();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, 202);
        });
        int currentId = isAudio ? mMediaPlayer.getAudioTrack() : mMediaPlayer.getSpuTrack();
        for (MediaPlayer.TrackDescription td : tracks) {
            String nm = td.name == null || td.name.trim().isEmpty() ? (isAudio ? "Audio Track" : "Subtitle") : td.name.trim();
            list.addView(makeDialogCheck(nm, td.id == currentId, v -> {
                if (mMediaPlayer != null) {
                    if (isAudio) mMediaPlayer.setAudioTrack(td.id);
                    else mMediaPlayer.setSpuTrack(td.id);
                }
                dialog.dismiss();
            }));
        }
        if (tracks.length == 0) {
            TextView empty = new TextView(this);
            empty.setText(isAudio ? "No audio tracks" : "No subtitles found");
            empty.setTextColor(0xFF999999);
            empty.setPadding(12, 16, 12, 16);
            list.addView(empty);
        }
        root.findViewById(R.id.rowTrackSettings).setOnClickListener(v -> {
            dialog.dismiss();
            if (isAudio) showAudioEffectDialog();
            else showSubtitleDelayDialog();
        });
        dialog.show();
    }

    private void showSpeedDialog() {
        String[] labels = {"0.25X","0.5X","0.75X","1X","1.25X","1.5X","1.75X","2X","3X","4X"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Playback Speed")
                .setItems(labels, (d, w) -> {
                    currentSpeed = speeds[w];
                    if (mMediaPlayer != null) mMediaPlayer.setRate(currentSpeed);
                    showHud("Speed: " + labels[w]);
                }).show();
    }

    private void showSleepDialog() {
        String[] mins = {"Off", "15 min", "30 min", "60 min"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Sleep Timer")
                .setItems(mins, (d, w) -> {
                    handler.removeCallbacks(sleepStopRun);
                    if (w > 0) {
                        int mVal = new int[]{0, 15, 30, 60}[w];
                        handler.postDelayed(sleepStopRun, mVal * 60000L);
                        showHud("Sleep in " + mVal + " min");
                    } else showHud("Sleep Timer Off");
                }).show();
    }

    private void showSubtitleDelayDialog() {
        String[] dl = {"-500 ms", "-100 ms", "0 ms", "+100 ms", "+500 ms"};
        long[] dv = {-500, -100, 0, 100, 500};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Subtitle Synchronization")
                .setItems(dl, (d, k) -> {
                    subDelayMs = dv[k] == 0 ? 0 : subDelayMs + dv[k];
                    if (mMediaPlayer != null) mMediaPlayer.setSpuDelay(subDelayMs * 1000L);
                    showHud("Sub Delay: " + subDelayMs + "ms");
                }).show();
    }

    @Override
    protected void onActivityResult(int req, int res, @Nullable Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 202 && res == RESULT_OK && data != null && data.getData() != null && mMediaPlayer != null) {
            Uri uri = data.getData();
            String name = resolveDisplayName(uri);
            if (!name.contains(".")) name += ".srt";
            File copied = copyUriToCache(uri, "ext_sub_" + System.currentTimeMillis() + "_" + name);
            if (copied != null) {
                if (tempSubFile != null && tempSubFile.exists()) tempSubFile.delete();
                tempSubFile = copied;
                mMediaPlayer.addSlave(Media.Slave.Type.Subtitle, Uri.fromFile(copied), true);
            } else {
                mMediaPlayer.addSlave(Media.Slave.Type.Subtitle, uri, true);
            }
            showHud("Subtitle loaded");
        }
    }

    private void showEqualizerDialog() {
        int c = MediaPlayer.Equalizer.getPresetCount();
        String[] p = new String[c + 1];
        p[0] = "Off (Flat)";
        for (int i = 0; i < c; i++) p[i + 1] = MediaPlayer.Equalizer.getPresetName(i);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Equalizer")
                .setItems(p, (d, w) -> {
                    if (mMediaPlayer != null) mMediaPlayer.setEqualizer(w == 0 ? null : MediaPlayer.Equalizer.createFromPreset(w - 1));
                    showHud("EQ: " + p[w]);
                }).show();
    }

    private void cycleAspectRatio() {
        if (mMediaPlayer == null) return;
        ratioMode = (ratioMode + 1) % 6;
        String[] names = {"Best Fit", "16:9", "4:3", "1:1", "Crop", "Stretch"};
        if (ratioMode == 0) { mMediaPlayer.setAspectRatio(null); mMediaPlayer.setScale(0); }
        else if (ratioMode == 1) { mMediaPlayer.setAspectRatio("16:9"); mMediaPlayer.setScale(0); }
        else if (ratioMode == 2) { mMediaPlayer.setAspectRatio("4:3"); mMediaPlayer.setScale(0); }
        else if (ratioMode == 3) { mMediaPlayer.setAspectRatio("1:1"); mMediaPlayer.setScale(0); }
        else if (ratioMode == 4) { mMediaPlayer.setAspectRatio(null); mMediaPlayer.setScale(1.35f); }
        else { mMediaPlayer.setAspectRatio(mVideoLayout.getWidth() + ":" + mVideoLayout.getHeight()); mMediaPlayer.setScale(0); }
        showHud("Ratio: " + names[ratioMode]);
    }

    private SurfaceView findVideoSurfaceView(View v) {
        if (v instanceof SurfaceView) {
            SurfaceView sv = (SurfaceView) v;
            if (sv.getWidth() > 0 && sv.getHolder().getSurface().isValid()) return sv;
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                SurfaceView s = findVideoSurfaceView(vg.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    private void takeScreenshot() {
        try {
            SurfaceView sv = findVideoSurfaceView(mVideoLayout);
            if (sv == null || sv.getWidth() <= 0 || !sv.getHolder().getSurface().isValid()) {
                Toast.makeText(this, "Screenshot unavailable", Toast.LENGTH_SHORT).show();
                return;
            }
            Bitmap bmp = Bitmap.createBitmap(sv.getWidth(), sv.getHeight(), Bitmap.Config.ARGB_8888);
            PixelCopy.request(sv, bmp, res -> {
                if (res == PixelCopy.SUCCESS) {
                    try {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "NexaPlayer_" + System.currentTimeMillis() + ".jpg");
                        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/NexaPlayer");
                        }
                        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                        if (uri != null) {
                            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                                if (os != null) {
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 95, os);
                                    Toast.makeText(this, "Saved to Pictures", Toast.LENGTH_SHORT).show();
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                } else {
                    Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show();
                }
            }, handler);
        } catch (Exception e) {
            Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupGestures() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        ScaleGestureDetector sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                if (!prefs.isGesturePinch() || isLocked || mMediaPlayer == null) return false;
                zoomScale = Math.max(0.5f, Math.min(3.0f, zoomScale * d.getScaleFactor()));
                mMediaPlayer.setScale(zoomScale);
                showHud(String.format(Locale.US, "Zoom: %.1fx", zoomScale));
                return true;
            }
        });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isLocked) {
                    btnUnlock.setVisibility(btnUnlock.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    return true;
                }
                if (!prefs.isGestureTap()) return true;
                if (controlsOverlay.getVisibility() == View.VISIBLE) {
                    handler.removeCallbacks(hideRun);
                    controlsOverlay.setVisibility(View.GONE);
                    hideSystemUI();
                } else {
                    showControls();
                }
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (isLocked || !prefs.isGestureDblTap() || mMediaPlayer == null) return true;
                float x = e.getX(), w = mVideoLayout.getWidth();
                long step = prefs.getSeekSec() * 1000L, cur = mMediaPlayer.getTime();
                if (x < w * 0.35f) {
                    long tgt = Math.max(0, cur - step);
                    seekToPosition(tgt);
                    showSeekHud(tgt, -step);
                } else if (x > w * 0.65f) {
                    long maxL = Math.max(totalLen, mMediaPlayer.getLength());
                    long tgt = maxL > 0 ? Math.min(maxL, cur + step) : cur + step;
                    seekToPosition(tgt);
                    showSeekHud(tgt, step);
                } else {
                    if (mMediaPlayer.isPlaying()) {
                        mMediaPlayer.pause();
                        btnPlayPause.setImageResource(R.drawable.ic_play);
                        showHud("Pause");
                    } else {
                        mMediaPlayer.play();
                        btnPlayPause.setImageResource(R.drawable.ic_pause);
                        showHud("Play");
                    }
                }
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                if (!isLocked && prefs.isGestureLongPress() && mMediaPlayer != null) {
                    isLongPressing = true;
                    mMediaPlayer.setRate(2.0f);
                    tvFastBadge.setVisibility(View.VISIBLE);
                }
            }
        });

        findViewById(R.id.touchOverlay).setOnTouchListener(new View.OnTouchListener() {
            float sx, sy, sb;
            int sv, mode = 0;
            long startTimePos = 0;

            @Override public boolean onTouch(View v, MotionEvent e) {
                sgd.onTouchEvent(e);
                gd.onTouchEvent(e);
                if (e.getAction() == MotionEvent.ACTION_UP && isLongPressing) {
                    isLongPressing = false;
                    if (mMediaPlayer != null) mMediaPlayer.setRate(currentSpeed);
                    tvFastBadge.setVisibility(View.GONE);
                }
                if (isLocked || e.getPointerCount() > 1 || mMediaPlayer == null) return true;
                int w = Math.max(1, v.getWidth()), h = Math.max(1, v.getHeight());
                long spanMs = prefs.getSwipeSeekSpanSec() * 1000L;
                float sens = prefs.getVerticalSensitivity();
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    sx = e.getX(); sy = e.getY(); mode = 0;
                    sv = am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
                    float b = getWindow().getAttributes().screenBrightness;
                    sb = b < 0 ? 0.5f : b;
                    startTimePos = mMediaPlayer.getTime();
                } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    float dx = e.getX() - sx, dy = sy - e.getY();
                    if (mode == 0 && (Math.abs(dx) > 28 || Math.abs(dy) > 22)) {
                        if (Math.abs(dy) > Math.abs(dx)) {
                            int touchSide = sx < w / 2f ? 0 : 1;
                            if (prefs.isGestureVol() && touchSide == prefs.getVolumeSide()) mode = 2;
                            else if (prefs.isGestureBright() && touchSide == prefs.getBrightSide()) mode = 1;
                        } else if (prefs.isGestureSwipeSeek()) {
                            mode = 3;
                        }
                    }
                    boolean showOnLeft = (sx >= w / 2f);
                    if (mode == 1) {
                        float nb = Math.max(0.01f, Math.min(1f, sb + (dy / h) * sens));
                        WindowManager.LayoutParams lp = getWindow().getAttributes();
                        lp.screenBrightness = nb;
                        getWindow().setAttributes(lp);
                        showVerticalHud(false, (int) (nb * 100), showOnLeft);
                    } else if (mode == 2 && am != null) {
                        int mv = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                        int nv = Math.max(0, Math.min(mv, Math.round(sv + (dy / h) * sens * mv)));
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                        showVerticalHud(true, (int) ((nv / (float) mv) * 100), showOnLeft);
                    } else if (mode == 3) {
                        long dt = (long) ((dx / w) * spanMs), maxL = Math.max(0, mMediaPlayer.getLength());
                        long target = maxL > 0 ? Math.max(0, Math.min(maxL, startTimePos + dt)) : Math.max(0, startTimePos + dt);
                        showSeekHud(target, target - startTimePos);
                    }
                } else if (e.getAction() == MotionEvent.ACTION_UP) {
                    if (mode == 3) {
                        long dt = (long) (((e.getX() - sx) / w) * spanMs);
                        seekToPosition(Math.max(0, startTimePos + dt));
                    }
                    if (mode != 0) {
                        handler.removeCallbacks(hideHudRun);
                        handler.postDelayed(hideHudRun, 350);
                    }
                }
                return true;
            }
        });
    }

    private void showVerticalHud(boolean isVol, int pct, boolean showOnLeft) {
        handler.removeCallbacks(hideHudRun);
        RelativeLayout.LayoutParams rlp = (RelativeLayout.LayoutParams) verticalHudPill.getLayoutParams();
        rlp.removeRule(RelativeLayout.ALIGN_PARENT_START);
        rlp.removeRule(RelativeLayout.ALIGN_PARENT_END);
        int m = (int) (32 * getResources().getDisplayMetrics().density);
        if (showOnLeft) { rlp.addRule(RelativeLayout.ALIGN_PARENT_START); rlp.setMargins(m, 0, 0, 0); }
        else { rlp.addRule(RelativeLayout.ALIGN_PARENT_END); rlp.setMargins(0, 0, m, 0); }
        verticalHudPill.setLayoutParams(rlp);
        verticalHudPill.setVisibility(View.VISIBLE);
        seekHudContainer.setVisibility(View.GONE);
        tvGestureHud.setVisibility(View.GONE);
        tvVerticalPercent.setText(pct + "%");
        ivVerticalIcon.setImageResource(isVol ? R.drawable.ic_volume : R.drawable.ic_brightness);
        int trackH = verticalTrackBox.getHeight();
        if (trackH <= 0) trackH = (int) (130 * getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams lp = verticalFillBar.getLayoutParams();
        lp.height = Math.max(1, (int) (trackH * (pct / 100f)));
        verticalFillBar.setLayoutParams(lp);
        handler.postDelayed(hideHudRun, 700);
    }

    private void showSeekHud(long targetMs, long deltaMs) {
        handler.removeCallbacks(hideHudRun);
        seekHudContainer.setVisibility(View.VISIBLE);
        verticalHudPill.setVisibility(View.GONE);
        tvGestureHud.setVisibility(View.GONE);
        tvSeekTarget.setText(fmt(targetMs));
        tvSeekDelta.setText("[" + (deltaMs >= 0 ? "+" : "-") + fmt(Math.abs(deltaMs)) + "]");
        handler.postDelayed(hideHudRun, 800);
    }

    private void showControls() {
        showSystemNavigationBar();
        controlsOverlay.setVisibility(View.VISIBLE);
        scheduleHide();
    }

    private void showHud(String t) {
        handler.removeCallbacks(hideHudRun);
        tvGestureHud.setText(t);
        tvGestureHud.setVisibility(View.VISIBLE);
        verticalHudPill.setVisibility(View.GONE);
        seekHudContainer.setVisibility(View.GONE);
        handler.postDelayed(hideHudRun, 800);
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRun);
        handler.postDelayed(hideRun, prefs.getAutoHideMs());
    }

    private String fmt(long ms) {
        if (ms <= 0) return "00:00";
        long s = ms / 1000, hr = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        return hr > 0 ? String.format(Locale.US, "%d:%02d:%02d", hr, m, sc) : String.format(Locale.US, "%02d:%02d", m, sc);
    }

    private void saveCurrentPos() {
        if (mMediaPlayer != null && PlaylistHolder.currentList != null && PlaylistHolder.currentIndex >= 0 && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
            VideoItem vi = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
            if (!vi.isVaultItem && !vi.isNetworkItem && vi.path != null) prefs.savePosition(vi.path, mMediaPlayer.getTime());
        }
    }

    private void cleanupVaultPlay() {
        if (activeVaultItem != null) { vaultManager.reLockIfNeeded(activeVaultItem); activeVaultItem = null; }
        if (tempVaultFile != null && tempVaultFile.exists()) tempVaultFile.delete();
        tempVaultFile = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveCurrentPos();
        boolean pip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
        if (!isBgPlay && !pip && mMediaPlayer != null && mMediaPlayer.isPlaying()) mMediaPlayer.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        saveCurrentPos();
        if (focusListener != null) {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(focusListener);
        }
        if (mMediaPlayer != null) {
            mMediaPlayer.stop();
            mMediaPlayer.detachViews();
            mMediaPlayer.release();
            mMediaPlayer = null;
        }
        if (mLibVLC != null) { mLibVLC.release(); mLibVLC = null; }
        cleanupVaultPlay();
        if (tempSubFile != null && tempSubFile.exists()) tempSubFile.delete();
        if (tempIntentVideoFile != null && tempIntentVideoFile.exists()) tempIntentVideoFile.delete();
    }
}
