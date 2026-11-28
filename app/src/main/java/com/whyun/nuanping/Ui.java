package com.whyun.nuanping;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Build;
import android.view.View;

import java.util.Locale;

/** 界面公共工具：壁纸、大字、焦点效果、网络状态。 */
final class Ui {
    private Ui() {}

    static final float BIG_FONT_SCALE = 1.2f;

    /** 内置壁纸：渐变色，从左上到右下。名称在 R.array.wallpapers。 */
    static final int[][] WALLPAPERS = {
            {0xFF2B1A12, 0xFF4A2A18, 0xFF1C1210}, // 暖夜（默认）
            {0xFF0F2027, 0xFF203A43, 0xFF2C5364}, // 深海
            {0xFF1F1C2C, 0xFF3A3556, 0xFF1F1C2C}, // 暮紫
            {0xFF0B2B1F, 0xFF1D4B36, 0xFF0B2B1F}, // 松绿
            {0xFF111111, 0xFF111111, 0xFF111111}, // 纯黑
    };

    static void applyWallpaper(Activity a, int idx) {
        int[] colors = WALLPAPERS[Math.max(0, Math.min(WALLPAPERS.length - 1, idx))];
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        a.getWindow().setBackgroundDrawable(g);
    }

    /** 按设置包装 Context：大字模式放大字体；lang 非空时强制界面语言（"zh" / "en"）。 */
    static Context wrap(Context base, boolean bigText, String lang) {
        boolean hasLang = lang != null && !lang.isEmpty();
        if (!bigText && !hasLang) return base;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        if (bigText) c.fontScale = c.fontScale * BIG_FONT_SCALE;
        if (hasLang) {
            Locale l = "zh".equals(lang) ? Locale.SIMPLIFIED_CHINESE : new Locale(lang);
            c.setLocale(l);
        }
        return base.createConfigurationContext(c);
    }

    /** 当前界面实际使用的语言。 */
    @SuppressWarnings("deprecation")
    static Locale locale(Context ctx) {
        Configuration c = ctx.getResources().getConfiguration();
        if (Build.VERSION.SDK_INT >= 24) return c.getLocales().get(0);
        return c.locale;
    }

    /** 当前界面是不是中文。 */
    static boolean isChinese(Context ctx) {
        return "zh".equals(locale(ctx).getLanguage());
    }

    /** 获得焦点时放大，并在 5.0+ 上浮到相邻卡片之上。 */
    static void zoomOnFocus(View v, final float scale) {
        final float lift = v.getResources().getDisplayMetrics().density * 8;
        v.setOnFocusChangeListener((view, has) -> {
            float s = has ? scale : 1f;
            view.animate().scaleX(s).scaleY(s).setDuration(140).start();
            if (Build.VERSION.SDK_INT >= 21) view.setTranslationZ(has ? lift : 0);
        });
    }

    static AlertDialog.Builder dialog(Context ctx) {
        //noinspection deprecation
        return new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK);
    }

    /** -1 表示未连网；否则是 ConnectivityManager.TYPE_*。 */
    @SuppressWarnings("deprecation")
    static int networkType(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return -1;
            return ni.getType();
        } catch (Exception e) {
            return -1;
        }
    }
}
