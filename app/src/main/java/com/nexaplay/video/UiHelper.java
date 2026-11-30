package com.nexaplay.video;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

final class UiHelper {
    private UiHelper() {}

    static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    static AlertDialog.Builder dialogBuilder(Context ctx) {
        return new AlertDialog.Builder(ctx, R.style.NexaDialogTheme);
    }

    static AlertDialog showDialog(AlertDialog.Builder b) {
        AlertDialog dlg = b.create();
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(R.drawable.bg_dialog_rounded);
            int screenW = dlg.getContext().getResources().getDisplayMetrics().widthPixels;
            int maxW = Math.min((int) (screenW * 0.90f), dp(dlg.getContext(), 400));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return dlg;
    }

    static FrameLayout wrapDialogInput(Context ctx, EditText et) {
        FrameLayout wrapper = new FrameLayout(ctx);
        int hPad = dp(ctx, 20);
        int vPad = dp(ctx, 8);
        wrapper.setPadding(hPad, vPad, hPad, vPad);
        wrapper.addView(et, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrapper;
    }

    static EditText styledInput(Context ctx, String hint, @Nullable String initialText) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        if (initialText != null) {
            et.setText(initialText);
            et.setSelection(initialText.length());
        }
        et.setTextColor(0xFFF3F4F6);
        et.setHintTextColor(0xFF6B7280);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        et.setBackgroundResource(R.drawable.bg_dialog_border);
        int pH = dp(ctx, 14);
        int pV = dp(ctx, 12);
        et.setPadding(pH, pV, pH, pV);
        et.setSingleLine(true);
        return et;
    }

    static void setupBottomSheet(BottomSheetDialog bs) {
        bs.setOnShowListener(dialog -> {
            View sheet = bs.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        View sheet = bs.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackgroundColor(Color.TRANSPARENT);
        }
    }

    static void capScrollHeight(View scrollView, float maxScreenFraction) {
        if (scrollView == null) return;
        int screenH = scrollView.getResources().getDisplayMetrics().heightPixels;
        int maxH = Math.round(screenH * maxScreenFraction);
        scrollView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                lp.height = maxH;
                v.setLayoutParams(lp);
            }
        });
    }

    static PopupMenu popupMenu(Context ctx, View anchor) {
        Context themed = new ContextThemeWrapper(ctx, R.style.NexaPopupOverlay);
        return new PopupMenu(themed, anchor);
    }

    static void addSheetRow(Context ctx, LinearLayout parent, BottomSheetDialog bs, int iconRes,
                            String label, @Nullable String valueBadge, boolean danger, Runnable action) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 48));
        int pH = dp(ctx, 8);
        int pV = dp(ctx, 11);
        row.setPadding(pH, pV, pH, pV);

        TypedValue tvAttr = new TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvAttr, true);
        row.setBackgroundResource(tvAttr.resourceId);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(danger ? 0xFFF87171 : 0xFFE5E7EB));
        int iconSize = dp(ctx, 22);
        row.addView(iv, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(danger ? 0xFFF87171 : 0xFFF3F4F6);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(ctx, 14), 0, dp(ctx, 8), 0);
        row.addView(tv, tlp);

        if (valueBadge != null && !valueBadge.isEmpty()) {
            TextView tvVal = new TextView(ctx);
            tvVal.setText(valueBadge);
            tvVal.setTextColor(new PrefsManager(ctx).getAccentColor());
            tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tvVal.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(tvVal);
        }

        row.setOnClickListener(v -> {
            bs.dismiss();
            action.run();
        });
        parent.addView(row);
    }
}
