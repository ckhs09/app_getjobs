package com.getjobs.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

final class UiDesign {
    static final int BG = Color.rgb(244, 247, 246);
    static final int SURFACE = Color.WHITE;
    static final int PRIMARY = Color.rgb(10, 122, 107);
    static final int PRIMARY_DARK = Color.rgb(7, 92, 81);
    static final int PRIMARY_SOFT = Color.rgb(230, 244, 240);
    static final int TEXT = Color.rgb(23, 43, 42);
    static final int TEXT_SECONDARY = Color.rgb(92, 113, 110);
    static final int HINT = Color.rgb(137, 154, 151);
    static final int BORDER = Color.rgb(224, 234, 231);
    static final int SOFT = Color.rgb(247, 250, 249);
    static final int DANGER = Color.rgb(195, 66, 59);
    static final int DANGER_SOFT = Color.rgb(251, 235, 233);
    static final int WARNING = Color.rgb(157, 99, 28);
    static final int WARNING_SOFT = Color.rgb(251, 243, 227);
    static final int INFO = Color.rgb(53, 102, 145);
    static final int INFO_SOFT = Color.rgb(232, 241, 248);

    private UiDesign() {
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context context, String value, int sp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setLineSpacing(dp(context, 3), 1.08f);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 18), dp(context, 18), dp(context, 18), dp(context, 18));
        card.setBackground(materialSurface(context, SURFACE, 16, BORDER));
        card.setElevation(dp(context, 1));
        return card;
    }

    static LinearLayout softPanel(Context context) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12));
        panel.setBackground(materialSurface(context, SOFT, 12, Color.TRANSPARENT));
        return panel;
    }

    static Button primaryButton(Context context, String label) {
        return styledButton(context, label, PRIMARY, Color.WHITE);
    }

    static Button secondaryButton(Context context, String label) {
        return styledButton(context, label, PRIMARY_SOFT, PRIMARY_DARK);
    }

    static Button ghostButton(Context context, String label) {
        Button button = styledButton(context, label, SURFACE, TEXT_SECONDARY);
        if (button instanceof MaterialButton) {
            MaterialButton material = (MaterialButton) button;
            material.setStrokeColor(ColorStateList.valueOf(BORDER));
            material.setStrokeWidth(dp(context, 1));
        }
        return button;
    }

    static Button dangerButton(Context context, String label) {
        return styledButton(context, label, DANGER, Color.WHITE);
    }

    static Button chip(Context context, String label, boolean selected) {
        Button button = styledButton(context, label,
                selected ? PRIMARY : SOFT,
                selected ? Color.WHITE : TEXT_SECONDARY);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(context, 38));
        button.setMinimumHeight(dp(context, 38));
        button.setPadding(dp(context, 14), dp(context, 7), dp(context, 14), dp(context, 7));
        styleChip(button, selected);
        return button;
    }

    static void styleChip(Button button, boolean selected) {
        if (button == null) return;
        int background = selected ? PRIMARY : SOFT;
        int foreground = selected ? Color.WHITE : TEXT_SECONDARY;
        button.setTextColor(foreground);
        if (button instanceof MaterialButton) {
            ((MaterialButton) button).setBackgroundTintList(
                    ColorStateList.valueOf(background));
        } else {
            button.setBackgroundColor(background);
        }
    }

    static Button navButton(Context context, String label, int iconResource) {
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setIncludeFontPadding(false);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(0, dp(context, 7), 0, dp(context, 4));
        button.setCompoundDrawablePadding(dp(context, 4));
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(context, 14));
        button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        Drawable icon = context.getDrawable(iconResource);
        if (icon != null) {
            icon = icon.mutate();
        }
        button.setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null);
        return button;
    }

    static void styleNavButton(Context context, Button button, boolean selected) {
        button.setTextColor(selected ? PRIMARY_DARK : TEXT_SECONDARY);
        button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        Drawable[] drawables = button.getCompoundDrawables();
        Drawable icon = drawables[1];
        if (icon != null) {
            icon.setTint(selected ? PRIMARY_DARK : HINT);
        }
        button.setBackground(ripple(context,
                rounded(selected ? PRIMARY_SOFT : Color.TRANSPARENT, dp(context, 14))));
    }

    static LinearLayout navBar(Context context) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 7));
        bar.setBackground(materialSurface(context, SURFACE, 20, Color.TRANSPARENT));
        bar.setElevation(dp(context, 6));
        return bar;
    }

    static TextView pill(Context context, String label, int background, int foreground) {
        TextView view = text(context, label, 12, foreground, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5));
        view.setBackground(rounded(background, dp(context, 99)));
        return view;
    }

    static void setInputStyle(TextView input) {
        Context context = input.getContext();
        input.setTextColor(TEXT);
        input.setHintTextColor(HINT);
        input.setBackground(roundedStroke(SOFT, dp(context, 12), BORDER));
    }

    static GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static MaterialShapeDrawable materialSurface(Context context, int color,
                                                          int radiusDp, int strokeColor) {
        ShapeAppearanceModel shape = new ShapeAppearanceModel.Builder()
                .setAllCorners(CornerFamily.ROUNDED, dp(context, radiusDp))
                .build();
        MaterialShapeDrawable drawable = new MaterialShapeDrawable(shape);
        drawable.setFillColor(ColorStateList.valueOf(color));
        if (Color.alpha(strokeColor) > 0) {
            drawable.setStroke(dp(context, 1), strokeColor);
        }
        return drawable;
    }

    static GradientDrawable roundedStroke(int color, int radius, int strokeColor) {
        GradientDrawable drawable = rounded(color, radius);
        drawable.setStroke(dpColor(strokeColor), strokeColor);
        return drawable;
    }

    private static int dpColor(int color) {
        return Math.max(1, Math.round((float) Color.alpha(color) / 255f));
    }

    private static Button styledButton(Context context, String label, int background, int foreground) {
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(foreground);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(context, 48));
        button.setMinimumHeight(dp(context, 48));
        button.setPadding(dp(context, 16), dp(context, 10),
                dp(context, 16), dp(context, 10));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(context, 12));
        button.setBackgroundTintList(ColorStateList.valueOf(background));
        button.setRippleColor(ColorStateList.valueOf(Color.argb(28, 255, 255, 255)));
        button.setStateListAnimator(null);
        button.setElevation(0);
        return button;
    }

    private static RippleDrawable ripple(Context context, GradientDrawable base) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(28, 0, 0, 0)), base, null);
    }
}
