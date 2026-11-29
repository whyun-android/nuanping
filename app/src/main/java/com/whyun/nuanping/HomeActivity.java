package com.whyun.nuanping;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 首页。作为 HOME 被系统拉起时，倒计时后自动打开开机应用；倒计时期间按任意键取消。
 * 默认每次开机只自动进入一次：从开机应用返回（或它崩溃）时停在首页，不会循环拉起。
 */
public class HomeActivity extends BaseActivity {

    private static final long WEATHER_TTL = 30 * 60 * 1000L;
    private static final long WEATHER_RETRY = 5 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private SimpleDateFormat dateFmt;

    private boolean safeMode;
    private View hero;
    private ImageView heroIcon;
    private TextView heroSub, clock, date, weather, net;
    private LinearLayout favRow;
    private View overlay;
    private TextView overlayNum, overlayText;

    private String favSignature;
    private int remaining = -1;
    /** onCreate / onNewIntent 收到 HOME 意图后置位，在 onResume 里消费一次。 */
    private boolean pendingHome;
    private boolean weatherLoading;
    private long weatherFailedAt;
    private boolean receiversOn;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (remaining <= 0) {
                hideOverlay();
                launchTarget(true);
                return;
            }
            overlayNum.setText(String.valueOf(remaining));
            remaining--;
            handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver timeRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            updateClock();
            refreshWeatherIfNeeded();
        }
    };

    private final BroadcastReceiver netRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            updateNet();
            refreshWeatherIfNeeded();
        }
    };

    private final BroadcastReceiver pkgRx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            AppRepo.clearCache();
            refreshHero();
            favSignature = null;
            buildFavorites(-1);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 界面重建（换语言、大字）时不算一次“按了 Home”，否则会重新触发开机倒计时
        pendingHome = savedInstanceState == null && isHomeIntent(getIntent());
        try {
            setContentView(R.layout.activity_home);
            bindViews();
        } catch (Throwable t) {
            // 首页出错时退回最简界面，保证还能打开应用和设置
            safeMode = true;
            showSafeMode();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isHomeIntent(intent)) pendingHome = true;
    }

    private static boolean isHomeIntent(Intent i) {
        return i != null && i.hasCategory(Intent.CATEGORY_HOME);
    }

    private void bindViews() {
        hero = findViewById(R.id.hero);
        heroIcon = findViewById(R.id.hero_icon);
        heroSub = findViewById(R.id.hero_sub);
        clock = findViewById(R.id.clock);
        date = findViewById(R.id.date);
        weather = findViewById(R.id.weather);
        net = findViewById(R.id.net);
        favRow = findViewById(R.id.fav_row);
        overlay = findViewById(R.id.overlay);
        overlayNum = findViewById(R.id.overlay_num);
        overlayText = findViewById(R.id.overlay_text);

        Ui.zoomOnFocus(hero, 1.04f);
        hero.setOnClickListener(v -> launchTarget(false));
        hero.setOnLongClickListener(v -> {
            if (!acceptLongPress()) return true;
            pickTarget();
            return true;
        });

        bindButton(R.id.btn_apps, v -> startActivity(new Intent(this, AppsActivity.class)));
        bindButton(R.id.btn_settings, v -> startActivity(new Intent(this, SettingsActivity.class)));
        bindButton(R.id.btn_system, v -> {
            if (!Launch.systemSettings(this)) toast(getString(R.string.no_settings));
        });
    }

    private void bindButton(int id, View.OnClickListener l) {
        View b = findViewById(id);
        b.setOnClickListener(l);
        Ui.zoomOnFocus(b, 1.08f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (recreating || safeMode) return;
        registerReceivers();
        showContent();

        boolean home = pendingHome;
        pendingHome = false;
        String target = prefs.target();
        if (home && target != null && prefs.auto() && (prefs.always() || !prefs.launchedThisBoot())) {
            if (Launch.installed(this, target)) {
                startCountdown();
                return;
            }
            prefs.markLaunched();
            toast(getString(R.string.target_missing, target));
        }
        if (getCurrentFocus() == null) hero.requestFocus();
    }

    private void showContent() {
        String name = prefs.homeName();
        ((TextView) findViewById(R.id.home_name)).setText(name != null ? name : getString(R.string.app_name));
        refreshHero();
        buildFavorites(-1);
        updateClock();
        updateNet();
        showWeather();
        refreshWeatherIfNeeded();
    }

    @Override
    protected void reloadContent() {
        if (safeMode) return;
        favSignature = null;
        showContent();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelCountdown();
        if (receiversOn) {
            unregisterReceiver(timeRx);
            unregisterReceiver(netRx);
            unregisterReceiver(pkgRx);
            receiversOn = false;
        }
    }

    @SuppressWarnings("deprecation")
    private void registerReceivers() {
        if (receiversOn) return;
        IntentFilter tf = new IntentFilter(Intent.ACTION_TIME_TICK);
        tf.addAction(Intent.ACTION_TIME_CHANGED);
        tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeRx, tf);
        registerReceiver(netRx, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
        IntentFilter pf = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pf.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pf.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pf.addDataScheme("package");
        registerReceiver(pkgRx, pf);
        receiversOn = true;
    }

    // ---------- 开机倒计时 ----------

    private void startCountdown() {
        cancelCountdown();
        remaining = prefs.delay();
        if (remaining <= 0) {
            launchTarget(true);
            return;
        }
        overlayText.setText(getString(R.string.countdown, targetName()));
        overlay.setVisibility(View.VISIBLE);
        hero.requestFocus();
        handler.post(tick);
    }

    private void cancelCountdown() {
        handler.removeCallbacks(tick);
        remaining = -1;
        hideOverlay();
    }

    private void hideOverlay() {
        remaining = -1;
        if (overlay != null) overlay.setVisibility(View.GONE);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (remaining >= 0) {
            // 倒计时中：任意键取消自动进入，这次按键不再往下传
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                cancelCountdown();
                prefs.markLaunched();
                hero.requestFocus();
                toast(getString(R.string.cancelled));
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        // 桌面不退出，只把焦点放回“看电视”
        if (hero != null) hero.requestFocus();
    }

    private void launchTarget(boolean auto) {
        String pkg = prefs.target();
        if (pkg == null) {
            // 还没选开机应用：手动点击时打开选择列表
            if (!auto) pickTarget();
            return;
        }
        if (Launch.open(this, pkg)) {
            prefs.markLaunched();
        } else {
            if (auto) prefs.markLaunched(); // 启动失败不反复重试
            toast(getString(R.string.target_missing, pkg));
        }
    }

    private void pickTarget() {
        startActivity(new Intent(this, AppsActivity.class).putExtra(AppsActivity.EXTRA_MODE, AppsActivity.MODE_TARGET));
    }

    private String targetName() {
        String pkg = prefs.target();
        if (pkg == null) return "";
        String label = Launch.label(this, pkg);
        return label != null ? label : pkg;
    }

    // ---------- 首页内容 ----------

    private void refreshHero() {
        String pkg = prefs.target();
        if (pkg == null) {
            heroIcon.setImageResource(R.drawable.ic_launcher);
            heroSub.setText(R.string.hero_choose);
        } else if (Launch.installed(this, pkg)) {
            heroIcon.setImageDrawable(AppRepo.icon(this, pkg));
            heroSub.setText(targetName());
        } else {
            heroIcon.setImageResource(R.drawable.ic_launcher);
            heroSub.setText(R.string.hero_missing);
        }
    }

    /** 重建“常用”一行；focusIndex >= 0 时把焦点放到该位置。内容没变则不重建，以保留焦点。 */
    private void buildFavorites(int focusIndex) {
        List<String> shown = new ArrayList<>();
        for (String pkg : prefs.favorites()) if (Launch.installed(this, pkg)) shown.add(pkg);
        String sig = TextUtils.join(",", shown);
        if (sig.equals(favSignature) && focusIndex < 0) return;
        favSignature = sig;

        favRow.removeAllViews();
        LayoutInflater inf = getLayoutInflater();
        for (int i = 0; i < shown.size(); i++) {
            final String pkg = shown.get(i);
            final int index = i;
            View card = inf.inflate(R.layout.item_card, favRow, false);
            fillCard(card, pkg);
            card.setOnClickListener(v -> {
                if (!Launch.open(this, pkg)) toast(getString(R.string.launch_failed));
            });
            card.setOnLongClickListener(v -> {
                if (!acceptLongPress()) return true;
                favoriteMenu(pkg, index, shown.size());
                return true;
            });
            card.setId(View.generateViewId());
            Ui.zoomOnFocus(card, 1.1f);
            favRow.addView(card);
        }
        if (shown.size() < Prefs.MAX_FAVORITES) {
            View add = inf.inflate(R.layout.item_card, favRow, false);
            ((ImageView) add.findViewById(R.id.card_icon)).setImageResource(R.drawable.ic_add);
            ((TextView) add.findViewById(R.id.card_label)).setText(R.string.add_favorite);
            add.setOnClickListener(v -> startActivity(new Intent(this, AppsActivity.class)
                    .putExtra(AppsActivity.EXTRA_MODE, AppsActivity.MODE_PICK_FAVORITE)));
            Ui.zoomOnFocus(add, 1.1f);
            favRow.addView(add);
        }
        // 从“看电视”按下键，总是落到常用的第一个
        if (favRow.getChildCount() > 0) {
            View first = favRow.getChildAt(0);
            if (first.getId() == View.NO_ID) first.setId(View.generateViewId());
            hero.setNextFocusDownId(first.getId());
        }
        if (focusIndex >= 0 && favRow.getChildCount() > 0) {
            favRow.getChildAt(Math.min(focusIndex, favRow.getChildCount() - 1)).requestFocus();
        }
    }

    private void fillCard(View card, String pkg) {
        ImageView banner = card.findViewById(R.id.card_banner);
        String label = Launch.label(this, pkg);
        if (label == null) label = pkg;
        Drawable b = AppRepo.banner(this, pkg);
        if (b != null) {
            banner.setImageDrawable(b);
            banner.setVisibility(View.VISIBLE);
            TextView bl = card.findViewById(R.id.card_banner_label);
            bl.setText(label);
            bl.setVisibility(View.VISIBLE);
            card.findViewById(R.id.card_body).setVisibility(View.GONE);
        } else {
            ((ImageView) card.findViewById(R.id.card_icon)).setImageDrawable(AppRepo.icon(this, pkg));
            ((TextView) card.findViewById(R.id.card_label)).setText(label);
        }
    }

    private void favoriteMenu(final String pkg, final int index, final int count) {
        final List<String> names = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        if (index > 0) {
            names.add(getString(R.string.move_left));
            actions.add(() -> buildFavoritesAt(prefs.moveFavorite(pkg, -1)));
        }
        if (index < count - 1) {
            names.add(getString(R.string.move_right));
            actions.add(() -> buildFavoritesAt(prefs.moveFavorite(pkg, 1)));
        }
        names.add(getString(R.string.set_target));
        actions.add(() -> {
            prefs.setTarget(pkg);
            refreshHero();
            toast(getString(R.string.target_set, Launch.label(this, pkg)));
        });
        names.add(getString(R.string.remove_favorite));
        actions.add(() -> {
            prefs.removeFavorite(pkg);
            buildFavoritesAt(index);
        });
        names.add(getString(R.string.app_info));
        actions.add(() -> Launch.appInfo(this, pkg));

        String title = Launch.label(this, pkg);
        Ui.dialog(this)
                .setTitle(title != null ? title : pkg)
                .setItems(names.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void buildFavoritesAt(int index) {
        favSignature = null;
        buildFavorites(Math.max(0, index));
    }

    private void updateClock() {
        Date now = new Date();
        if (dateFmt == null) {
            // 日期格式随界面语言：中文“11月28日 星期六”，英文“Saturday, Nov 28”
            dateFmt = new SimpleDateFormat(getString(R.string.date_pattern), Ui.locale(this));
        }
        clock.setText(timeFmt.format(now));
        date.setText(dateFmt.format(now));
    }

    private void updateNet() {
        int t = Ui.networkType(this);
        if (t < 0) {
            net.setText(R.string.net_none);
            net.setTextColor(0xFFFF8A80);
        } else {
            net.setText(t == ConnectivityManager.TYPE_WIFI ? R.string.net_wifi
                    : t == ConnectivityManager.TYPE_ETHERNET ? R.string.net_ethernet : R.string.net_other);
            net.setTextColor(0xB3FFFFFF);
        }
    }

    // ---------- 天气 ----------

    private void showWeather() {
        if (!prefs.weatherOn()) {
            weather.setVisibility(View.GONE);
            return;
        }
        weather.setVisibility(View.VISIBLE);
        String city = prefs.city();
        if (city == null) {
            weather.setText(R.string.weather_no_city);
            return;
        }
        String text = Weather.format(this, prefs.weatherText());
        if (text != null) weather.setText(city + "  " + text);
        else if (weatherFailedAt > 0) weather.setText(getString(R.string.weather_failed, city));
        else weather.setText(getString(R.string.weather_loading, city));
    }

    private void refreshWeatherIfNeeded() {
        if (!prefs.weatherOn() || prefs.city() == null || weatherLoading) return;
        long now = System.currentTimeMillis();
        if (prefs.weatherText() != null && now - prefs.weatherTime() < WEATHER_TTL) return;
        if (weatherFailedAt > 0 && now - weatherFailedAt < WEATHER_RETRY) return;
        if (Ui.networkType(this) < 0) return;
        weatherLoading = true;
        Weather.fetch(prefs.lat(), prefs.lon(), text -> {
            weatherLoading = false;
            if (text != null) {
                weatherFailedAt = 0;
                prefs.setWeather(text, System.currentTimeMillis());
            } else {
                weatherFailedAt = System.currentTimeMillis();
            }
            if (!isFinishing()) showWeather();
        });
    }

    // ---------- 其他 ----------

    private void showSafeMode() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        TextView t = new TextView(this);
        t.setText(R.string.safe_mode);
        t.setTextSize(22);
        t.setTextColor(0xFFFFFFFF);
        t.setPadding(0, 0, 0, 32);
        root.addView(t);
        Button tv = new Button(this);
        tv.setText(R.string.watch_tv);
        tv.setOnClickListener(v -> launchTarget(false));
        root.addView(tv);
        Button apps = new Button(this);
        apps.setText(R.string.all_apps);
        apps.setOnClickListener(v -> startActivity(new Intent(this, AppsActivity.class)));
        root.addView(apps);
        Button sys = new Button(this);
        sys.setText(R.string.system_settings);
        sys.setOnClickListener(v -> Launch.systemSettings(this));
        root.addView(sys);
        setContentView(root);
        tv.requestFocus();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
