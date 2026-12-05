package com.lichader.hipdanext.utils;

import android.content.Context;
import android.util.TypedValue;

import androidx.core.content.ContextCompat;

import com.lichader.hipdanext.R;

import java.util.concurrent.ThreadLocalRandom;

/**
 * get color id from theme attr id
 */
public class ColorHelper {

    public static int getColorIdByAttr(Context ctx, int attrId) {
        return getColor(ctx, attrId);
    }

    public static int getTextColorPrimary(Context ctx) {
        return ContextCompat.getColor(ctx, R.color.textColorPrimary);
    }

    public static int getTextColorSecondary(Context ctx) {
        return ContextCompat.getColor(ctx, R.color.textColorSecondary);
    }

    public static int getColorAccent(Context ctx) {
        return ContextCompat.getColor(ctx, R.color.colorAccent);
    }

    public static int getColorPrimary(Context ctx) {
        return getColorIdByAttr(ctx, R.attr.colorPrimary);
    }

    public static int getWindowBackgroundColor(Context ctx) {
        return getColorIdByAttr(ctx, R.attr.window_background);
    }

    public static int getSwipeBackgroundColor(Context ctx) {
        return ContextCompat.getColor(ctx, R.color.swipe_background);
    }

    public static int getSwipeColor(Context ctx) {
        return ContextCompat.getColor(ctx, R.color.swipe_color);
    }

    private static int getColor(Context ctx, int attrId) {
        final TypedValue typedValue = new TypedValue();
        ctx.getTheme().resolveAttribute(attrId, typedValue, true);
        return typedValue.data;
    }

    public static int getRandomColor() {
        int[] colors = {
                R.color.md_red_700
                , R.color.md_pink_700
                , R.color.md_purple_700
                , R.color.md_deep_purple_700
                , R.color.md_indigo_700
                , R.color.md_blue_700
                , R.color.md_light_blue_700
                , R.color.md_cyan_700
                , R.color.md_teal_700
                , R.color.md_green_700
                , R.color.md_light_green_700
                , R.color.md_lime_700
                , R.color.md_yellow_700
                , R.color.md_amber_700
                , R.color.md_orange_700
                , R.color.md_deep_orange_700
                , R.color.md_brown_700
        };
        return colors[ThreadLocalRandom.current().nextInt(0, colors.length)];
    }

}
