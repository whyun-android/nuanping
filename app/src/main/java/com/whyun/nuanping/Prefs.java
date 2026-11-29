package com.whyun.nuanping;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 所有配置，以及“本次开机是否已自动启动过”的判定。 */
final class Prefs {
    static final int[] DELAYS = {0, 3, 5, 10};
    static final int MAX_FAVORITES = 12;

    private static final String K_TARGET = "target";
    private static final String K_AUTO = "auto";
    private static final String K_DELAY = "delay";
    private static final String K_ALWAYS = "always";
    private static final String K_LAUNCHED_BOOT = "launched_boot";
    private static final String K_FAV = "favorites";
    private static final String K_HIDDEN = "hidden";
    private static final String K_WALLPAPER = "wallpaper";
    private static final String K_BIG_TEXT = "big_text";
    private static final String K_LANG = "lang";
    private static final String K_WEATHER = "weather";
    private static final String K_CITY = "city";
    private static final String K_LAT = "lat";
    private static final String K_LON = "lon";
    private static final String K_W_TEXT = "w_text";
    private static final String K_W_TIME = "w_time";
    private static final String K_LAN = "lan";
    private static final String K_LAN_CLIENTS = "lan_clients";

    /** BOOT_COUNT 不可用（API < 24）时退回到进程内标记。 */
    private static boolean sLaunchedInProcess;

    private final Context ctx;
    private final SharedPreferences sp;

    Prefs(Context ctx) {
        this.ctx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        this.sp = this.ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE);
    }

    // ---------- 开机应用 ----------

    String target() { return sp.getString(K_TARGET, null); }
    void setTarget(String pkg) { sp.edit().putString(K_TARGET, pkg).apply(); }

    boolean auto() { return sp.getBoolean(K_AUTO, true); }
    void setAuto(boolean v) { sp.edit().putBoolean(K_AUTO, v).apply(); }

    int delay() { return sp.getInt(K_DELAY, 3); }
    void setDelay(int v) { sp.edit().putInt(K_DELAY, v).apply(); }

    int nextDelay() {
        int cur = delay();
        for (int i = 0; i < DELAYS.length; i++) {
            if (DELAYS[i] == cur) return DELAYS[(i + 1) % DELAYS.length];
        }
        return DELAYS[1];
    }

    /** 每次回到桌面都自动进入（不只是开机那一次）。 */
    boolean always() { return sp.getBoolean(K_ALWAYS, false); }
    void setAlways(boolean v) { sp.edit().putBoolean(K_ALWAYS, v).apply(); }

    private int bootCount() {
        if (Build.VERSION.SDK_INT < 24) return -1;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    boolean launchedThisBoot() {
        int boot = bootCount();
        if (boot < 0) return sLaunchedInProcess;
        return sp.getInt(K_LAUNCHED_BOOT, Integer.MIN_VALUE) == boot;
    }

    void markLaunched() {
        sLaunchedInProcess = true;
        int boot = bootCount();
        if (boot >= 0) sp.edit().putInt(K_LAUNCHED_BOOT, boot).apply();
    }

    // ---------- 常用 ----------

    List<String> favorites() {
        String s = sp.getString(K_FAV, "");
        List<String> out = new ArrayList<>();
        if (!TextUtils.isEmpty(s)) out.addAll(Arrays.asList(s.split(",")));
        return out;
    }

    void setFavorites(List<String> list) {
        sp.edit().putString(K_FAV, TextUtils.join(",", list)).apply();
    }

    boolean isFavorite(String pkg) { return favorites().contains(pkg); }

    boolean addFavorite(String pkg) {
        List<String> l = favorites();
        if (l.contains(pkg)) return true;
        if (l.size() >= MAX_FAVORITES) return false;
        l.add(pkg);
        setFavorites(l);
        return true;
    }

    void removeFavorite(String pkg) {
        List<String> l = favorites();
        if (l.remove(pkg)) setFavorites(l);
    }

    /** 在常用里左右移动，返回新位置。 */
    int moveFavorite(String pkg, int delta) {
        List<String> l = favorites();
        int i = l.indexOf(pkg);
        if (i < 0) return -1;
        int j = Math.max(0, Math.min(l.size() - 1, i + delta));
        if (i != j) {
            l.remove(i);
            l.add(j, pkg);
            setFavorites(l);
        }
        return j;
    }

    // ---------- 隐藏 ----------

    Set<String> hidden() { return new HashSet<>(sp.getStringSet(K_HIDDEN, new HashSet<String>())); }

    void hide(String pkg) {
        Set<String> s = hidden();
        s.add(pkg);
        sp.edit().putStringSet(K_HIDDEN, s).apply();
        removeFavorite(pkg);
    }

    void unhide(String pkg) {
        Set<String> s = hidden();
        if (s.remove(pkg)) sp.edit().putStringSet(K_HIDDEN, s).apply();
    }

    /** 整体替换隐藏列表；被隐藏的应用同时移出常用。 */
    void setHidden(Set<String> pkgs) {
        sp.edit().putStringSet(K_HIDDEN, new HashSet<>(pkgs)).apply();
        List<String> fav = favorites();
        if (fav.removeAll(pkgs)) setFavorites(fav);
    }

    // ---------- 外观 ----------

    int wallpaper() { return sp.getInt(K_WALLPAPER, 0); }
    void setWallpaper(int v) { sp.edit().putInt(K_WALLPAPER, v).apply(); }

    boolean bigText() { return sp.getBoolean(K_BIG_TEXT, false); }
    void setBigText(boolean v) { sp.edit().putBoolean(K_BIG_TEXT, v).apply(); }

    /** 界面语言：""＝跟随系统，"zh"＝简体中文，"en"＝English。 */
    String lang() { return sp.getString(K_LANG, ""); }
    void setLang(String v) { sp.edit().putString(K_LANG, v).apply(); }

    /** 首页左上角显示的名称；null＝用默认名称（随界面语言：暖屏 / NuanPing）。 */
    String homeName() {
        String s = sp.getString("home_name", null);
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
    void setHomeName(String v) {
        if (v == null || v.trim().isEmpty()) sp.edit().remove("home_name").apply();
        else sp.edit().putString("home_name", v.trim()).apply();
    }

    // ---------- 天气 ----------

    boolean weatherOn() { return sp.getBoolean(K_WEATHER, true); }
    void setWeatherOn(boolean v) { sp.edit().putBoolean(K_WEATHER, v).apply(); }

    String city() { return sp.getString(K_CITY, null); }
    double lat() { return Double.longBitsToDouble(sp.getLong(K_LAT, 0)); }
    double lon() { return Double.longBitsToDouble(sp.getLong(K_LON, 0)); }

    void setCity(String name, double lat, double lon) {
        sp.edit().putString(K_CITY, name)
                .putLong(K_LAT, Double.doubleToRawLongBits(lat))
                .putLong(K_LON, Double.doubleToRawLongBits(lon))
                .remove(K_W_TEXT).remove(K_W_TIME)
                .apply();
    }

    void clearCity() {
        sp.edit().remove(K_CITY).remove(K_LAT).remove(K_LON).remove(K_W_TEXT).remove(K_W_TIME).apply();
    }

    /** 天气缓存，格式为“天气代码,当前温度,最低,最高”。 */
    String weatherText() { return sp.getString(K_W_TEXT, null); }
    long weatherTime() { return sp.getLong(K_W_TIME, 0); }

    void setWeather(String text, long time) {
        sp.edit().putString(K_W_TEXT, text).putLong(K_W_TIME, time).apply();
    }

    // ---------- 局域网控制 ----------

    boolean lanOn() { return sp.getBoolean(K_LAN, false); }

    /** 关闭时同时清空所有已配对的客户端。 */
    void setLanOn(boolean v) {
        SharedPreferences.Editor e = sp.edit().putBoolean(K_LAN, v);
        if (!v) e.remove(K_LAN_CLIENTS);
        e.apply();
    }

    /** 已配对的客户端：[{"hash": 令牌的 SHA-256, "client": 名称, "created": 毫秒, "lastUsed": 毫秒}]。 */
    String lanClients() { return sp.getString(K_LAN_CLIENTS, "[]"); }
    void setLanClients(String json) { sp.edit().putString(K_LAN_CLIENTS, json).apply(); }
}
