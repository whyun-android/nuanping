package com.whyun.nuanping;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 查询可启动的应用，缓存图标和电视横幅图。 */
final class AppRepo {
    private AppRepo() {}

    static final class Entry {
        final String pkg;
        final String label;

        Entry(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    /** 只缓存 ConstantState，每次取用都 newDrawable，避免 Drawable 持有旧界面。 */
    private static final Map<String, Drawable.ConstantState> ICONS = new HashMap<>();
    private static final Map<String, Drawable.ConstantState> BANNERS = new HashMap<>();
    private static final Set<String> NO_BANNER = new HashSet<>();

    static synchronized void clearCache() {
        ICONS.clear();
        BANNERS.clear();
        NO_BANNER.clear();
    }

    /** 所有可启动的应用（LAUNCHER + LEANBACK_LAUNCHER），按名称排序，不含本应用。 */
    static List<Entry> all(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Set<String> seen = new HashSet<>();
        seen.add(ctx.getPackageName());
        List<Entry> out = new ArrayList<>();
        List<String> cats = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 21) cats.add(Intent.CATEGORY_LEANBACK_LAUNCHER);
        cats.add(Intent.CATEGORY_LAUNCHER);
        for (String cat : cats) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> list;
            try {
                list = pm.queryIntentActivities(q, 0);
            } catch (Exception e) {
                continue;
            }
            for (ResolveInfo ri : list) {
                String pkg = ri.activityInfo.packageName;
                if (!seen.add(pkg)) continue;
                String label;
                try {
                    label = pm.getApplicationLabel(ri.activityInfo.applicationInfo).toString();
                } catch (Exception e) {
                    label = String.valueOf(ri.loadLabel(pm));
                }
                out.add(new Entry(pkg, label.trim()));
            }
        }
        final Collator c = Collator.getInstance(Ui.locale(ctx));
        Collections.sort(out, (x, y) -> c.compare(x.label, y.label));
        return out;
    }

    /** 未被隐藏的应用。 */
    static List<Entry> visible(Context ctx, Prefs prefs) {
        Set<String> hidden = prefs.hidden();
        List<Entry> out = new ArrayList<>();
        for (Entry e : all(ctx)) if (!hidden.contains(e.pkg)) out.add(e);
        return out;
    }

    static Drawable icon(Context ctx, String pkg) {
        synchronized (AppRepo.class) {
            Drawable.ConstantState cs = ICONS.get(pkg);
            if (cs != null) return cs.newDrawable(ctx.getResources());
        }
        Drawable d = null;
        PackageManager pm = ctx.getPackageManager();
        try {
            Intent i = Launch.intentFor(ctx, pkg);
            if (i != null && i.getComponent() != null) d = pm.getActivityIcon(i.getComponent());
        } catch (Exception ignored) {
        }
        if (d == null) {
            try {
                d = pm.getApplicationIcon(pkg);
            } catch (Exception e) {
                d = pm.getDefaultActivityIcon();
            }
        }
        if (d != null && d.getConstantState() != null) {
            synchronized (AppRepo.class) {
                ICONS.put(pkg, d.getConstantState());
            }
        }
        return d;
    }

    /** 电视横幅图（Android 5.0+ 的应用可能提供），没有返回 null。 */
    static Drawable banner(Context ctx, String pkg) {
        if (Build.VERSION.SDK_INT < 21) return null;
        synchronized (AppRepo.class) {
            if (NO_BANNER.contains(pkg)) return null;
            Drawable.ConstantState cs = BANNERS.get(pkg);
            if (cs != null) return cs.newDrawable(ctx.getResources());
        }
        Drawable d = null;
        PackageManager pm = ctx.getPackageManager();
        try {
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i != null && i.getComponent() != null) d = pm.getActivityBanner(i.getComponent());
            if (d == null) d = pm.getApplicationBanner(pkg);
        } catch (Exception ignored) {
        }
        synchronized (AppRepo.class) {
            if (d == null || d.getConstantState() == null) NO_BANNER.add(pkg);
            else BANNERS.put(pkg, d.getConstantState());
        }
        return d;
    }
}
