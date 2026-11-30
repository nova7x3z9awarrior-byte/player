package com.nexaplay.video;

import android.content.ContentUris;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;

public class VaultActivity extends AppCompatActivity {
    private VaultManager vault;
    private PrefsManager prefs;
    private View pinArea, vaultContentArea;
    private TextView tvVaultTitle, tvPinPrompt, tvVaultEmpty, btnForgotPin;
    private final TextView[] boxes = new TextView[4];
    private RecyclerView recycler;
    private Button btnConfirmEncrypt;
    private FloatingActionButton fabAdd;
    private String pinMode = "unlock", firstPin = "", entered = "";
    private boolean unlocked = false, inPickerFolders = false;
    private FolderItem openPickerFolder = null;
    private final ArrayList<VideoItem> vaultVideos = new ArrayList<>();
    private final HashSet<String> pickedPaths = new HashSet<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_vault);
        View root = findViewById(R.id.vaultRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });

        vault = new VaultManager(this);
        prefs = new PrefsManager(this);
        pinArea = findViewById(R.id.pinArea);
        vaultContentArea = findViewById(R.id.vaultContentArea);
        tvVaultTitle = findViewById(R.id.tvVaultTitle);
        tvPinPrompt = findViewById(R.id.tvPinPrompt);
        tvVaultEmpty = findViewById(R.id.tvVaultEmpty);
        btnForgotPin = findViewById(R.id.btnForgotPin);
        boxes[0] = findViewById(R.id.pinBox1);
        boxes[1] = findViewById(R.id.pinBox2);
        boxes[2] = findViewById(R.id.pinBox3);
        boxes[3] = findViewById(R.id.pinBox4);
        recycler = findViewById(R.id.vaultRecycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        btnConfirmEncrypt = findViewById(R.id.btnConfirmEncrypt);
        fabAdd = findViewById(R.id.fabVaultAdd);
        int accent = prefs.getAccentColor();
        btnForgotPin.setTextColor(accent);
        android.widget.ImageView ivHero = findViewById(R.id.ivVaultHero);
        if (ivHero != null) ivHero.setImageTintList(android.content.res.ColorStateList.valueOf(accent));
        fabAdd.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(accent);
        btnBg.setCornerRadius(UiHelper.dp(this, 24));
        btnConfirmEncrypt.setBackground(btnBg);
        findViewById(R.id.btnVaultBack).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btnVaultInfo).setOnClickListener(v -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Private Folder")
                .setMessage("Videos here are encrypted with AES-256 and hidden from all gallery apps.")
                .setPositiveButton("OK", null)));
        btnForgotPin.setOnClickListener(v -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Reset PIN")
                .setMessage("Verify with biometrics to set a new PIN.")
                .setPositiveButton("Use Biometric", (d, w) -> tryBiometric(true))
                .setNegativeButton("Cancel", null)));
        fabAdd.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                UiHelper.showDialog(UiHelper.dialogBuilder(this)
                        .setTitle("Enable Instant Locking")
                        .setMessage("Grant All Files Access for instant locking.")
                        .setPositiveButton("Allow", (d, w) -> startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))))
                        .setNegativeButton("Skip", (d, w) -> { inPickerFolders = true; openPickerFolder = null; pickedPaths.clear(); renderVaultView(); }));
            } else {
                inPickerFolders = true; openPickerFolder = null; pickedPaths.clear(); renderVaultView();
            }
        });
        btnConfirmEncrypt.setOnClickListener(v -> encryptSelected());
        buildKeypad();
        if (!vault.hasPin()) {
            pinMode = "create"; tvPinPrompt.setText("Create 4-Digit PIN"); btnForgotPin.setVisibility(View.GONE);
        } else {
            pinMode = "unlock"; tvPinPrompt.setText("Enter PIN"); tryBiometric(false);
        }
        updateBoxes();
    }

    private void tryBiometric(boolean resetOnAuth) {
        try {
            if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) return;
            new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult r) {
                    if (resetOnAuth) { pinMode = "create"; entered = ""; updateBoxes(); tvPinPrompt.setText("Create New PIN"); }
                    else unlockSuccess();
                }
            }).authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("Private Folder").setNegativeButtonText("Use PIN").build());
        } catch (Exception ignored) {}
    }

    private void buildKeypad() {
        LinearLayout kp = findViewById(R.id.pinKeypad);
        int keyH = UiHelper.dp(this, 50);
        int margin = UiHelper.dp(this, 5);
        int radius = UiHelper.dp(this, 12);
        int accent = prefs.getAccentColor();
        String[][] keys = {{"1","2","3"},{"4","5","6"},{"7","8","9"},{"C","0","⌫"}};
        for (String[] row : keys) {
            LinearLayout r = new LinearLayout(this);
            for (String k : row) {
                TextView t = new TextView(this);
                t.setText(k);
                t.setTextSize(k.equals("C") ? 15.5f : 19.5f);
                t.setTextColor(k.equals("⌫") ? accent : k.equals("C") ? 0xFF9CA3AF : Color.WHITE);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setGravity(Gravity.CENTER);
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(0xFF161922);
                gd.setCornerRadius(radius);
                t.setBackground(gd);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, keyH, 1f);
                lp.setMargins(margin, margin, margin, margin);
                t.setOnClickListener(v -> onKey(k));
                r.addView(t, lp);
            }
            kp.addView(r);
        }
    }

    private void onKey(String k) {
        if (k.equals("C")) entered = "";
        else if (k.equals("⌫")) { if (!entered.isEmpty()) entered = entered.substring(0, entered.length() - 1); }
        else if (entered.length() < 4) entered += k;
        updateBoxes();
        if (entered.length() == 4) {
            if (pinMode.equals("create")) {
                firstPin = entered; entered = ""; pinMode = "confirm"; tvPinPrompt.setText("Confirm PIN"); updateBoxes();
            } else if (pinMode.equals("confirm")) {
                if (firstPin.equals(entered)) { vault.setPin(firstPin); unlockSuccess(); }
                else { Toast.makeText(this, "PINs do not match", Toast.LENGTH_SHORT).show(); entered = ""; pinMode = "create"; tvPinPrompt.setText("Create PIN"); updateBoxes(); }
            } else {
                if (vault.verifyPin(entered)) unlockSuccess();
                else { Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show(); entered = ""; updateBoxes(); }
            }
        }
    }

    private void updateBoxes() {
        GradientDrawable activeBox = new GradientDrawable();
        activeBox.setColor(prefs.getAccentSoftColor());
        activeBox.setCornerRadius(UiHelper.dp(this, 12));
        for (int i = 0; i < 4; i++) {
            boolean filled = i < entered.length();
            boxes[i].setText(filled ? "●" : "");
            if (filled || i == entered.length()) {
                boxes[i].setBackground(activeBox.getConstantState().newDrawable());
            } else {
                boxes[i].setBackgroundResource(R.drawable.bg_pin_box);
            }
        }
    }

    private void unlockSuccess() { unlocked = true; pinArea.setVisibility(View.GONE); vaultContentArea.setVisibility(View.VISIBLE); renderVaultView(); }

    private void renderVaultView() {
        if (inPickerFolders) {
            fabAdd.setVisibility(View.GONE);
            if (openPickerFolder == null) {
                tvVaultTitle.setText("Select Folder");
                btnConfirmEncrypt.setVisibility(View.GONE);
                ArrayList<FolderItem> folders = MainActivity.getCachedFolders(this);
                tvVaultEmpty.setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
                recycler.setAdapter(new FolderAdapter(folders, prefs, false, new FolderAdapter.OnFolderClick() {
                    @Override public void onClick(FolderItem f) { openPickerFolder = f; renderVaultView(); }
                    @Override public void onMore(FolderItem f, View anchor) {}
                }));
            } else {
                tvVaultTitle.setText(openPickerFolder.name);
                tvVaultEmpty.setVisibility(openPickerFolder.videos.isEmpty() ? View.VISIBLE : View.GONE);
                btnConfirmEncrypt.setVisibility(View.VISIBLE);
                btnConfirmEncrypt.setText("Encrypt Selected (" + pickedPaths.size() + ")");
                recycler.setAdapter(new VideoAdapter(openPickerFolder.videos, pickedPaths, prefs, true, false, new VideoAdapter.OnVideoAction() {
                    @Override public void onPlay(int pos) {}
                    @Override public void onMore(VideoItem item, View anchor) {}
                    @Override public void onToggleSelect(VideoItem item) {
                        if (pickedPaths.contains(item.path)) pickedPaths.remove(item.path); else pickedPaths.add(item.path);
                        btnConfirmEncrypt.setText("Encrypt Selected (" + pickedPaths.size() + ")");
                        if (recycler.getAdapter() != null) recycler.getAdapter().notifyDataSetChanged();
                    }
                }));
            }
            return;
        }
        tvVaultTitle.setText("Private Folder");
        btnConfirmEncrypt.setVisibility(View.GONE);
        fabAdd.setVisibility(View.VISIBLE);
        vaultVideos.clear();
        vaultVideos.addAll(vault.getVaultVideos());
        tvVaultEmpty.setVisibility(vaultVideos.isEmpty() ? View.VISIBLE : View.GONE);
        recycler.setAdapter(new VideoAdapter(vaultVideos, new HashSet<>(), prefs, false, false, new VideoAdapter.OnVideoAction() {
            @Override public void onPlay(int pos) {
                PlaylistHolder.currentList = new ArrayList<>(vaultVideos);
                PlaylistHolder.currentIndex = pos;
                PlaylistHolder.startInBg = false;
                startActivity(new Intent(VaultActivity.this, PlayerActivity.class));
            }
            @Override public void onMore(VideoItem item, View anchor) {
                PopupMenu pm = UiHelper.popupMenu(VaultActivity.this, anchor);
                pm.getMenu().add(0, 1, 0, "Unlock & Restore");
                pm.getMenu().add(0, 2, 1, "Delete Permanently");
                pm.setOnMenuItemClickListener(m -> {
                    if (m.getItemId() == 1) {
                        AlertDialog waitDlg = showWaitDialog("Unlocking", "Restoring...");
                        new Thread(() -> {
                            vault.restoreFromVault(item);
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (waitDlg.isShowing()) waitDlg.dismiss();
                                MainActivity.markLibraryDirty();
                                renderVaultView();
                            });
                        }).start();
                    } else { vault.deleteVaultItem(item); renderVaultView(); }
                    return true;
                });
                pm.show();
            }
            @Override public void onToggleSelect(VideoItem item) {}
        }));
    }

    private void encryptSelected() {
        if (pickedPaths.isEmpty() || openPickerFolder == null) { Toast.makeText(this, "Select videos first", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<VideoItem> targets = new ArrayList<>();
        for (VideoItem v : openPickerFolder.videos) if (pickedPaths.contains(v.path)) targets.add(v);
        AlertDialog waitDlg = showWaitDialog("Locking", "Securing videos...");
        new Thread(() -> {
            ArrayList<Uri> delUris = new ArrayList<>();
            int ok = 0;
            for (VideoItem item : targets) {
                if (vault.encryptIntoVault(item)) { ok++; continue; }
                if (item.id != null) {
                    File tmp = null;
                    try {
                        Uri uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(item.id));
                        tmp = new File(getCacheDir(), "vtmp_" + System.nanoTime());
                        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(tmp)) {
                            if (in != null) { byte[] b = new byte[262144]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n); }
                        }
                        if (vault.encryptImportedFile(item, tmp)) { ok++; delUris.add(uri); }
                    } catch (Exception ignored) {} finally { if (tmp != null) tmp.delete(); }
                }
            }
            int finalOk = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (waitDlg.isShowing()) waitDlg.dismiss();
                pickedPaths.clear(); inPickerFolders = false; openPickerFolder = null; MainActivity.markLibraryDirty();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !delUris.isEmpty()) {
                    try { startIntentSenderForResult(MediaStore.createDeleteRequest(getContentResolver(), delUris).getIntentSender(), 420, null, 0, 0, 0); } catch (Exception ignored) {}
                }
                Toast.makeText(this, finalOk + " video(s) locked", Toast.LENGTH_SHORT).show();
                renderVaultView();
            });
        }).start();
    }

    private AlertDialog showWaitDialog(String title, String message) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = UiHelper.dp(this, 22);
        int padV = UiHelper.dp(this, 18);
        row.setPadding(padH, padV, padH, padV);

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(UiHelper.dp(this, 28), UiHelper.dp(this, 28));
        pblp.setMarginEnd(UiHelper.dp(this, 16));
        row.addView(pb, pblp);

        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextColor(0xFFE5E7EB);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        row.addView(tv);

        return UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle(title)
                .setView(row)
                .setCancelable(false));
    }

    @Override public void onBackPressed() {
        if (unlocked && inPickerFolders) {
            if (openPickerFolder != null) { openPickerFolder = null; pickedPaths.clear(); renderVaultView(); }
            else { inPickerFolders = false; renderVaultView(); }
        } else super.onBackPressed();
    }
}
