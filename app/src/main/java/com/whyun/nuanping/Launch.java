package com.whyun.nuanping;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;

/** 启动其他应用、系统设置页的工具方法。启动失败一律返回 false，不抛异常。 */
final class Launch {
    private Launch() {}

    static Intent intentFor(Context ctx, String pkg) {
        if (pkg == null) return null;
        PackageManager pm = ctx.getPackageManager();
        Intent i = null;
        try {
            // 电视上优先用 LEANBACK 入口
            if (Build.VERSION.SDK_INT >= 21) i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        } catch (Exception ignored) {
        }
        if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    static boolean installed(Context ctx, String pkg) {
        return intentFor(ctx, pkg) != null;
    }

    static boolean start(Context ctx, Intent i) {
        if (i == null) return false;
        try {
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean open(Context ctx, String pkg) {
        return start(ctx, intentFor(ctx, pkg));
    }

    static String label(Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return null;
        }
    }

    static boolean appInfo(Context ctx, String pkg) {
        return start(ctx, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:" + pkg))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static boolean systemSettings(Context ctx) {
        return start(ctx, new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** 除本应用外的其他桌面。 */
    static List<ResolveInfo> otherHomes(Context ctx) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> out = new ArrayList<>();
        for (ResolveInfo ri : ctx.getPackageManager().queryIntentActivities(q, 0)) {
            if (!ctx.getPackageName().equals(ri.activityInfo.packageName)) out.add(ri);
        }
        return out;
    }

    static Intent homeIntent(ResolveInfo ri) {
        return new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** 系统“默认桌面”设置页；很多电视系统没有，逐级降级到系统设置。 */
    static boolean openHomeSettings(Context ctx) {
        if (Build.VERSION.SDK_INT >= 24
                && start(ctx, new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= 21
                && start(ctx, new Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
            return true;
        }
        return systemSettings(ctx);
    }
}
