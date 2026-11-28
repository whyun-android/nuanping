package com.whyun.nuanping;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 天气：Open-Meteo（开源、免费、无需 key）。只发送城市名（搜索时）或城市坐标（查天气时）。
 * 老盒子上 HTTPS 可能因 TLS 版本或根证书失败，此时退回 HTTP。
 */
final class Weather {
    private Weather() {}

    interface Callback<T> {
        /** 在主线程回调；失败时 result 为 null。 */
        void done(T result);
    }

    static final class Place {
        final String name;
        /** 上级行政区和国家，已去重，按 Open-Meteo 返回的语言。 */
        final List<String> parents;
        final double lat;
        final double lon;

        Place(String name, List<String> parents, double lat, double lon) {
            this.name = name;
            this.parents = parents;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** 按名称搜索城市（中文、拼音、英文都可以）。lang 是结果的语言，如 "zh"、"en"。 */
    static void search(final String query, final String lang, final Callback<List<Place>> cb) {
        new Thread(() -> {
            List<Place> out = null;
            try {
                String q = URLEncoder.encode(query.trim(), "UTF-8");
                JSONObject o = new JSONObject(get("geocoding-api.open-meteo.com",
                        "/v1/search?count=10&format=json&language=" + lang + "&name=" + q));
                out = new ArrayList<>();
                JSONArray arr = o.optJSONArray("results");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject r = arr.getJSONObject(i);
                        List<String> parents = new ArrayList<>();
                        for (String k : new String[]{"admin2", "admin1", "country"}) {
                            String s = r.optString(k, "");
                            if (!s.isEmpty() && !parents.contains(s)) parents.add(s);
                        }
                        out.add(new Place(r.getString("name"), parents,
                                r.getDouble("latitude"), r.getDouble("longitude")));
                    }
                }
            } catch (Exception ignored) {
                out = null;
            }
            final List<Place> res = out;
            MAIN.post(() -> cb.done(res));
        }, "weather-search").start();
    }

    /** 查询当前天气。返回原始数据“天气代码,当前温度,最低,最高”，显示时用 {@link #format}。 */
    static void fetch(final double lat, final double lon, final Callback<String> cb) {
        new Thread(() -> {
            String raw = null;
            try {
                String path = String.format(Locale.US,
                        "/v1/forecast?latitude=%.4f&longitude=%.4f"
                                + "&current=temperature_2m,weather_code"
                                + "&daily=temperature_2m_max,temperature_2m_min"
                                + "&timezone=auto&forecast_days=1", lat, lon);
                JSONObject o = new JSONObject(get("api.open-meteo.com", path));
                JSONObject cur = o.getJSONObject("current");
                JSONObject daily = o.getJSONObject("daily");
                raw = cur.getInt("weather_code")
                        + "," + Math.round(cur.getDouble("temperature_2m"))
                        + "," + Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0))
                        + "," + Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0));
            } catch (Exception ignored) {
            }
            final String res = raw;
            MAIN.post(() -> cb.done(res));
        }, "weather-fetch").start();
    }

    /** 把缓存的原始数据格式化成当前语言的一行文字；数据无效返回 null。 */
    static String format(Context ctx, String raw) {
        if (raw == null) return null;
        String[] p = raw.split(",");
        if (p.length != 4) return null;
        try {
            int code = Integer.parseInt(p[0]);
            return ctx.getString(R.string.weather_fmt, ctx.getString(describe(code)),
                    Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String get(String host, String path) throws IOException {
        try {
            return getUrl("https://" + host + path);
        } catch (IOException e) {
            return getUrl("http://" + host + path);
        }
    }

    private static String getUrl(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "NuanPing/" + BuildConfig.VERSION_NAME);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return bo.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    /** WMO 天气代码对应的文字资源。 */
    static int describe(int code) {
        switch (code) {
            case 0: return R.string.wmo_clear;
            case 1: return R.string.wmo_mainly_clear;
            case 2: return R.string.wmo_partly_cloudy;
            case 3: return R.string.wmo_overcast;
            case 45: case 48: return R.string.wmo_fog;
            case 51: case 53: case 55: return R.string.wmo_drizzle;
            case 56: case 57: return R.string.wmo_freezing_drizzle;
            case 61: return R.string.wmo_light_rain;
            case 63: return R.string.wmo_rain;
            case 65: return R.string.wmo_heavy_rain;
            case 66: case 67: return R.string.wmo_freezing_rain;
            case 71: return R.string.wmo_light_snow;
            case 73: return R.string.wmo_snow;
            case 75: return R.string.wmo_heavy_snow;
            case 77: return R.string.wmo_snow_grains;
            case 80: case 81: return R.string.wmo_showers;
            case 82: return R.string.wmo_heavy_showers;
            case 85: case 86: return R.string.wmo_snow_showers;
            case 95: return R.string.wmo_thunderstorm;
            case 96: case 99: return R.string.wmo_thunderstorm_hail;
            default: return R.string.wmo_unknown;
        }
    }
}
