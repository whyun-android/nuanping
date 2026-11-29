package com.whyun.nuanping;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 局域网控制的各个接口。在 LanServer 的工作线程里执行。字段说明见 docs/agent-api.md。 */
final class LanApi {
    static final int API_VERSION = 1;
    private static final String PREFIX = "/api/v1";

    /** 与 Ui.WALLPAPERS 一一对应。 */
    static final String[] WALLPAPER_IDS = {"warm_night", "deep_sea", "dusk", "pine", "black"};
    private static final int MAX_HOME_NAME = 20;
    private static final int MAX_CLIENT_NAME = 40;

    static final class ApiError extends Exception {
        final int status;
        final String code;
        final String field;

        ApiError(int status, String code, String field, String message) {
            super(message);
            this.status = status;
            this.code = code;
            this.field = field;
        }

        LanServer.Response toResponse() {
            JSONObject e = new JSONObject();
            try {
                e.put("code", code);
                if (field != null) e.put("field", field);
                e.put("message", getMessage());
                return new LanServer.Response(status, new JSONObject().put("error", e));
            } catch (JSONException x) {
                return new LanServer.Response(status, new JSONObject());
            }
        }
    }

    private final Context ctx;
    private final LanServer server;
    private final Prefs prefs;

    LanApi(Context ctx, LanServer server) {
        this.ctx = ctx;
        this.server = server;
        this.prefs = new Prefs(ctx);
    }

    LanServer.Response handle(LanServer.Request r) throws ApiError, JSONException {
        if (!LanServer.allowedHost(r.headers.get("host"))) {
            throw new ApiError(403, "forbidden_host", null, "Host must be an IP address, localhost or a .local name");
        }
        // 有请求体时必须是 JSON：浏览器里的网页发这种请求要先预检，而我们不回应预检，网页就发不过来
        if (!r.body.isEmpty()) {
            String ct = r.headers.get("content-type");
            if (ct == null || !ct.toLowerCase(Locale.US).startsWith("application/json")) {
                throw new ApiError(415, "unsupported_media_type", null, "send the body as Content-Type: application/json");
            }
        }
        String p = r.path;
        if (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        if (!p.startsWith(PREFIX + "/")) throw notFound();
        p = p.substring(PREFIX.length());
        String m = r.method;

        if (p.equals("/info")) {
            if (!m.equals("GET")) throw badMethod();
            return ok(info());
        }
        if (p.equals("/pair") && m.equals("POST")) return ok(pair(body(r)));

        String auth = r.headers.get("authorization");
        String token = auth != null && auth.regionMatches(true, 0, "Bearer ", 0, 7) ? auth.substring(7).trim() : null;
        if (!server.checkToken(token)) {
            throw new ApiError(401, "unauthorized", null, "missing or revoked token; pair first with POST /api/v1/pair");
        }

        switch (p) {
            case "/pair":
                if (!m.equals("DELETE")) throw badMethod();
                server.revokeToken(token);
                return ok(new JSONObject().put("ok", true));
            case "/settings":
                if (m.equals("GET")) return ok(settings());
                if (m.equals("PATCH")) {
                    Change c = parseSettings(body(r));
                    apply(c);
                    changed(c);
                    return ok(settings());
                }
                throw badMethod();
            case "/apps":
                if (!m.equals("GET")) throw badMethod();
                return ok(apps());
            case "/favorites":
                if (!m.equals("PUT")) throw badMethod();
                return ok(putFavorites(body(r)));
            case "/hidden":
                if (!m.equals("PUT")) throw badMethod();
                return ok(putHidden(body(r)));
            case "/weather/cities":
                if (!m.equals("GET")) throw badMethod();
                return ok(searchCities(r.query.get("q")));
            case "/config":
                if (m.equals("GET")) return ok(exportConfig());
                if (m.equals("PUT")) return ok(importConfig(body(r)));
                throw badMethod();
            case "/actions/open":
                if (!m.equals("POST")) throw badMethod();
                return ok(openApp(body(r)));
            case "/actions/home":
                if (!m.equals("POST")) throw badMethod();
                return ok(goHome());
            default:
                throw notFound();
        }
    }

    // ---------- 信息与配对 ----------

    private JSONObject info() throws JSONException {
        String name = prefs.homeName();
        return new JSONObject()
                .put("app", "NuanPing")
                .put("version", versionName())
                .put("api", API_VERSION)
                .put("name", name != null ? name : ctx.getString(R.string.app_name))
                .put("pairing", server.pairingActive())
                .put("defaultHome", isDefaultHome());
    }

    private JSONObject pair(JSONObject in) throws ApiError, JSONException {
        String code = str(in, "code", false);
        String client = str(in, "client", true);
        if (client == null || client.trim().isEmpty()) client = "unnamed";
        client = client.trim();
        if (client.length() > MAX_CLIENT_NAME) client = client.substring(0, MAX_CLIENT_NAME);
        return new JSONObject().put("token", server.pair(code.trim(), client));
    }

    private String versionName() {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    // ---------- 设置 ----------

    private JSONObject settings() throws JSONException {
        String target = prefs.target();
        String name = prefs.homeName();
        String lang = prefs.lang();
        JSONObject city = null;
        if (prefs.city() != null) {
            city = new JSONObject().put("name", prefs.city()).put("lat", prefs.lat()).put("lon", prefs.lon());
        }
        int wp = Math.max(0, Math.min(WALLPAPER_IDS.length - 1, prefs.wallpaper()));
        return new JSONObject()
                .put("startupApp", target != null ? target : JSONObject.NULL)
                .put("openAtBoot", prefs.auto())
                .put("countdown", prefs.delay())
                .put("openOnHome", prefs.always())
                .put("wallpaper", WALLPAPER_IDS[wp])
                .put("largeText", prefs.bigText())
                .put("language", lang.isEmpty() ? "system" : lang)
                .put("homeName", name != null ? name : JSONObject.NULL)
                .put("weather", new JSONObject()
                        .put("enabled", prefs.weatherOn())
                        .put("city", city != null ? city : JSONObject.NULL));
    }

    /** 一次 PATCH 里的改动；先全部校验，再一起写入。null 表示不改。 */
    private static final class Change {
        boolean hasTarget;
        String target;
        Boolean auto, always, bigText, weatherOn;
        Integer delay, wallpaper;
        String lang;
        boolean hasName;
        String name;
        boolean hasCity;
        String cityName;
        double lat, lon;
    }

    private Change parseSettings(JSONObject in) throws ApiError {
        Change c = new Change();
        Iterator<String> keys = in.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = in.opt(k);
            switch (k) {
                case "startupApp":
                    c.hasTarget = true;
                    c.target = v == JSONObject.NULL ? null : string(v, k);
                    if (c.target != null) requireInstalled(c.target, k);
                    break;
                case "openAtBoot": c.auto = bool(v, k); break;
                case "openOnHome": c.always = bool(v, k); break;
                case "largeText": c.bigText = bool(v, k); break;
                case "countdown": {
                    int d = integer(v, k);
                    boolean okDelay = false;
                    for (int x : Prefs.DELAYS) if (x == d) okDelay = true;
                    if (!okDelay) throw invalid(k, "countdown must be one of 0, 3, 5, 10");
                    c.delay = d;
                    break;
                }
                case "wallpaper": {
                    int i = Arrays.asList(WALLPAPER_IDS).indexOf(string(v, k));
                    if (i < 0) throw invalid(k, "wallpaper must be one of " + TextUtils.join(", ", WALLPAPER_IDS));
                    c.wallpaper = i;
                    break;
                }
                case "language": {
                    String l = string(v, k);
                    if (l.equals("system")) c.lang = "";
                    else if (l.equals("zh") || l.equals("en")) c.lang = l;
                    else throw invalid(k, "language must be one of system, zh, en");
                    break;
                }
                case "homeName": {
                    c.hasName = true;
                    String n = v == JSONObject.NULL ? null : string(v, k).trim();
                    if (n != null && n.length() > MAX_HOME_NAME) {
                        throw invalid(k, "homeName must be at most " + MAX_HOME_NAME + " characters");
                    }
                    c.name = n == null || n.isEmpty() ? null : n;
                    break;
                }
                case "weather":
                    parseWeather(v, c);
                    break;
                default:
                    throw invalid(k, "unknown field: " + k);
            }
        }
        return c;
    }

    private void parseWeather(Object v, Change c) throws ApiError {
        if (!(v instanceof JSONObject)) throw invalid("weather", "weather must be an object");
        JSONObject w = (JSONObject) v;
        Iterator<String> keys = w.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object x = w.opt(k);
            if (k.equals("enabled")) {
                c.weatherOn = bool(x, "weather.enabled");
            } else if (k.equals("city")) {
                c.hasCity = true;
                if (x == JSONObject.NULL) continue;
                if (!(x instanceof JSONObject)) throw invalid("weather.city", "city must be an object or null");
                JSONObject city = (JSONObject) x;
                String name = string(city.opt("name"), "weather.city.name").trim();
                if (name.isEmpty() || name.length() > 60) throw invalid("weather.city.name", "city name must be 1-60 characters");
                double lat = number(city.opt("lat"), "weather.city.lat");
                double lon = number(city.opt("lon"), "weather.city.lon");
                if (lat < -90 || lat > 90) throw invalid("weather.city.lat", "lat must be between -90 and 90");
                if (lon < -180 || lon > 180) throw invalid("weather.city.lon", "lon must be between -180 and 180");
                c.cityName = name;
                c.lat = lat;
                c.lon = lon;
            } else {
                throw invalid("weather." + k, "unknown field: weather." + k);
            }
        }
    }

    private void apply(Change c) {
        if (c.hasTarget) {
            prefs.setTarget(c.target);
            // 开机应用不能是隐藏的
            if (c.target != null) prefs.unhide(c.target);
        }
        if (c.auto != null) prefs.setAuto(c.auto);
        if (c.always != null) prefs.setAlways(c.always);
        if (c.delay != null) prefs.setDelay(c.delay);
        if (c.wallpaper != null) prefs.setWallpaper(c.wallpaper);
        if (c.bigText != null) prefs.setBigText(c.bigText);
        if (c.lang != null) prefs.setLang(c.lang);
        if (c.hasName) prefs.setHomeName(c.name);
        if (c.hasCity) {
            if (c.cityName == null) {
                prefs.clearCity();
            } else {
                prefs.setCity(c.cityName, c.lat, c.lon);
                // 和电视上选城市一样：选了城市就打开天气，除非同时明确关闭
                if (c.weatherOn == null) prefs.setWeatherOn(true);
            }
        }
        if (c.weatherOn != null) prefs.setWeatherOn(c.weatherOn);
    }

    private void changed(Change c) {
        if (c.hasName) server.refreshNsd();
        LanServer.notifyChanged();
    }

    // ---------- 应用 ----------

    private JSONObject apps() throws JSONException {
        Set<String> hidden = prefs.hidden();
        List<String> favs = installedOnly(prefs.favorites());
        String target = prefs.target();
        JSONArray arr = new JSONArray();
        for (AppRepo.Entry e : AppRepo.all(ctx)) {
            arr.put(new JSONObject()
                    .put("package", e.pkg)
                    .put("label", e.label)
                    .put("favorite", favs.contains(e.pkg))
                    .put("hidden", hidden.contains(e.pkg))
                    .put("startup", e.pkg.equals(target)));
        }
        return new JSONObject()
                .put("apps", arr)
                .put("favorites", new JSONArray(favs))
                .put("maxFavorites", Prefs.MAX_FAVORITES);
    }

    private JSONObject putFavorites(JSONObject in) throws ApiError, JSONException {
        List<String> list = packages(in, "packages");
        checkFavorites(list, "packages");
        for (String p : list) requireInstalled(p, "packages");
        for (String p : list) prefs.unhide(p);
        prefs.setFavorites(list);
        LanServer.notifyChanged();
        return apps();
    }

    private JSONObject putHidden(JSONObject in) throws ApiError, JSONException {
        List<String> list = packages(in, "packages");
        for (String p : list) requireInstalled(p, "packages");
        String target = prefs.target();
        if (target != null && list.contains(target)) {
            throw new ApiError(409, "conflict", "packages", "can't hide the startup app " + target);
        }
        prefs.setHidden(new HashSet<>(list));
        LanServer.notifyChanged();
        return apps();
    }

    private void checkFavorites(List<String> list, String field) throws ApiError {
        if (list.size() > Prefs.MAX_FAVORITES) {
            throw invalid(field, "at most " + Prefs.MAX_FAVORITES + " favorites");
        }
    }

    private List<String> installedOnly(List<String> pkgs) {
        List<String> out = new ArrayList<>();
        for (String p : pkgs) if (Launch.installed(ctx, p)) out.add(p);
        return out;
    }

    // ---------- 天气城市 ----------

    private JSONObject searchCities(String q) throws ApiError, JSONException {
        if (q == null || q.trim().isEmpty()) throw invalid("q", "add ?q=<city name>");
        String lang = prefs.lang();
        if (lang.isEmpty()) lang = "zh".equals(Locale.getDefault().getLanguage()) ? "zh" : "en";
        final List<List<Weather.Place>> box = new ArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);
        Weather.search(q.trim(), lang, places -> {
            box.add(places);
            done.countDown();
        });
        try {
            if (!done.await(20, TimeUnit.SECONDS)) throw new ApiError(504, "upstream_failed", null, "city search timed out");
        } catch (InterruptedException e) {
            throw new ApiError(500, "internal", null, "interrupted");
        }
        List<Weather.Place> places = box.get(0);
        if (places == null) throw new ApiError(502, "upstream_failed", null, "city search failed; check the TV's network");
        JSONArray arr = new JSONArray();
        for (Weather.Place p : places) {
            arr.put(new JSONObject()
                    .put("name", p.name)
                    .put("region", TextUtils.join(", ", p.parents))
                    .put("lat", p.lat)
                    .put("lon", p.lon));
        }
        return new JSONObject().put("cities", arr);
    }

    // ---------- 导入导出 ----------

    private JSONObject exportConfig() throws JSONException {
        List<String> hidden = new ArrayList<>(prefs.hidden());
        java.util.Collections.sort(hidden);
        return new JSONObject()
                .put("format", "nuanping-config")
                .put("version", 1)
                .put("settings", settings())
                .put("favorites", new JSONArray(installedOnly(prefs.favorites())))
                .put("hidden", new JSONArray(hidden));
    }

    /** 导入整份配置（包括天气城市）。目标电视上没装的应用跳过，并在 skipped 里列出。 */
    private JSONObject importConfig(JSONObject in) throws ApiError, JSONException {
        if (!"nuanping-config".equals(in.optString("format"))) {
            throw invalid("format", "format must be \"nuanping-config\"");
        }
        if (in.optInt("version", -1) != 1) throw invalid("version", "version must be 1");
        Set<String> skipped = new LinkedHashSet<>();

        Change c = null;
        if (in.has("settings")) {
            Object s = in.opt("settings");
            if (!(s instanceof JSONObject)) throw invalid("settings", "settings must be an object");
            JSONObject copy = new JSONObject(s.toString());
            Object t = copy.opt("startupApp");
            if (t instanceof String && !Launch.installed(ctx, (String) t)) {
                skipped.add((String) t);
                copy.remove("startupApp");
            }
            c = parseSettings(copy);
        }
        List<String> favs = null;
        if (in.has("favorites")) {
            favs = new ArrayList<>();
            for (String p : packages(in, "favorites")) {
                if (Launch.installed(ctx, p)) favs.add(p);
                else skipped.add(p);
            }
            checkFavorites(favs, "favorites");
        }
        Set<String> hidden = null;
        if (in.has("hidden")) {
            hidden = new HashSet<>();
            for (String p : packages(in, "hidden")) {
                if (Launch.installed(ctx, p)) hidden.add(p);
                else skipped.add(p);
            }
        }

        // 冲突检查：开机应用和常用都不能是隐藏的
        Set<String> finalHidden = hidden != null ? hidden : prefs.hidden();
        String finalTarget = c != null && c.hasTarget ? c.target : prefs.target();
        if (finalTarget != null && finalHidden.contains(finalTarget)) {
            throw new ApiError(409, "conflict", "hidden", "the startup app " + finalTarget + " is in the hidden list");
        }
        if (favs != null) {
            for (String p : favs) {
                if (finalHidden.contains(p)) throw new ApiError(409, "conflict", "hidden", p + " is both a favorite and hidden");
            }
        }

        if (hidden != null) prefs.setHidden(hidden);
        if (c != null) apply(c);
        if (favs != null) prefs.setFavorites(favs);
        if (c != null && c.hasName) server.refreshNsd();
        LanServer.notifyChanged();
        return new JSONObject().put("ok", true).put("skipped", new JSONArray(new ArrayList<>(skipped)));
    }

    // ---------- 动作 ----------

    /**
     * Android 10 起，后台应用不能打开界面；默认桌面例外。
     * 暖屏不是默认桌面时系统会静默拦截，这里提前报错，而不是假装成功。
     */
    private boolean isDefaultHome() {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        android.content.pm.ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && ctx.getPackageName().equals(ri.activityInfo.packageName);
    }

    private void requireDefaultHome() throws ApiError {
        if (android.os.Build.VERSION.SDK_INT < 29) return;
        if (!isDefaultHome()) {
            throw new ApiError(409, "not_default_home", null,
                    "NuanPing must be the default home app for actions to work on Android 10 and newer");
        }
    }

    private JSONObject openApp(JSONObject in) throws ApiError, JSONException {
        String pkg = str(in, "package", false);
        requireInstalled(pkg, "package");
        requireDefaultHome();
        if (!Launch.open(ctx, pkg)) throw new ApiError(500, "launch_failed", "package", "the TV refused to open " + pkg);
        return new JSONObject().put("ok", true);
    }

    private JSONObject goHome() throws ApiError, JSONException {
        requireDefaultHome();
        // 不带 HOME 类别：回到首页时不会触发开机倒计时
        Intent i = new Intent(ctx, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (!Launch.start(ctx, i)) throw new ApiError(500, "launch_failed", null, "the TV refused to show the home screen");
        return new JSONObject().put("ok", true);
    }

    // ---------- 工具 ----------

    private static LanServer.Response ok(JSONObject o) {
        return new LanServer.Response(200, o);
    }

    private static ApiError notFound() {
        return new ApiError(404, "not_found", null, "no such endpoint; see GET /api/v1/info");
    }

    private static ApiError badMethod() {
        return new ApiError(405, "method_not_allowed", null, "method not allowed for this endpoint");
    }

    private static ApiError invalid(String field, String msg) {
        return new ApiError(400, "invalid_field", field, msg);
    }

    private static JSONObject body(LanServer.Request r) throws ApiError {
        if (r.body.trim().isEmpty()) return new JSONObject();
        try {
            return new JSONObject(r.body);
        } catch (JSONException e) {
            throw new ApiError(400, "invalid_json", null, "body is not a JSON object");
        }
    }

    private void requireInstalled(String pkg, String field) throws ApiError {
        if (!Launch.installed(ctx, pkg)) {
            throw new ApiError(404, "app_not_installed", field, pkg + " is not installed or can't be opened; see GET /api/v1/apps");
        }
    }

    private static String str(JSONObject o, String k, boolean optional) throws ApiError {
        Object v = o.opt(k);
        if (v == null || v == JSONObject.NULL) {
            if (optional) return null;
            throw invalid(k, k + " is required");
        }
        return string(v, k);
    }

    private static String string(Object v, String k) throws ApiError {
        if (!(v instanceof String)) throw invalid(k, k + " must be a string");
        return (String) v;
    }

    private static boolean bool(Object v, String k) throws ApiError {
        if (!(v instanceof Boolean)) throw invalid(k, k + " must be true or false");
        return (Boolean) v;
    }

    private static int integer(Object v, String k) throws ApiError {
        if (!(v instanceof Number)) throw invalid(k, k + " must be a number");
        double d = ((Number) v).doubleValue();
        if (d != Math.rint(d)) throw invalid(k, k + " must be a whole number");
        return (int) d;
    }

    private static double number(Object v, String k) throws ApiError {
        if (!(v instanceof Number)) throw invalid(k, k + " must be a number");
        return ((Number) v).doubleValue();
    }

    /** 读取包名数组：必须是字符串数组，不能重复。 */
    private static List<String> packages(JSONObject in, String k) throws ApiError {
        Object v = in.opt(k);
        if (!(v instanceof JSONArray)) throw invalid(k, k + " must be an array of package names");
        JSONArray a = (JSONArray) v;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            Object x = a.opt(i);
            if (!(x instanceof String) || ((String) x).isEmpty()) throw invalid(k, k + " must contain package names");
            if (out.contains(x)) throw invalid(k, "duplicate package: " + x);
            out.add((String) x);
        }
        return out;
    }
}
