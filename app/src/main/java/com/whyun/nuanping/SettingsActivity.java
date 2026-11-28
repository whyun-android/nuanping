package com.whyun.nuanping;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 设置页：一个列表，确定键切换或进入。 */
public class SettingsActivity extends BaseActivity {

    private static final class Item {
        final String title;
        final String value;
        final Runnable action;

        Item(String title, String value, Runnable action) {
            this.title = title;
            this.value = value;
            this.action = action;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private ListView list;
    private BaseAdapter adapter;
    private boolean searching;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        list = findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> items.get(pos).action.run());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (recreating) return;
        refresh();
        list.requestFocus();
    }

    private String onOff(boolean b) {
        return getString(b ? R.string.on : R.string.off);
    }

    private void refresh() {
        items.clear();
        String target = prefs.target();
        String targetLabel = target == null ? null : Launch.label(this, target);
        items.add(new Item(getString(R.string.s_target),
                target == null ? getString(R.string.not_set)
                        : targetLabel != null ? targetLabel : getString(R.string.not_installed, target),
                () -> startActivity(new Intent(this, AppsActivity.class)
                        .putExtra(AppsActivity.EXTRA_MODE, AppsActivity.MODE_TARGET))));
        items.add(new Item(getString(R.string.s_auto), onOff(prefs.auto()),
                () -> { prefs.setAuto(!prefs.auto()); refresh(); }));
        items.add(new Item(getString(R.string.s_delay), getString(R.string.seconds, prefs.delay()),
                () -> { prefs.setDelay(prefs.nextDelay()); refresh(); }));
        items.add(new Item(getString(R.string.s_always), onOff(prefs.always()),
                () -> { prefs.setAlways(!prefs.always()); refresh(); }));

        String[] wps = getResources().getStringArray(R.array.wallpapers);
        items.add(new Item(getString(R.string.s_wallpaper), wps[Math.min(prefs.wallpaper(), wps.length - 1)],
                () -> {
                    prefs.setWallpaper((prefs.wallpaper() + 1) % Ui.WALLPAPERS.length);
                    Ui.applyWallpaper(this, prefs.wallpaper());
                    refresh();
                }));
        items.add(new Item(getString(R.string.s_big_text), onOff(prefs.bigText()),
                () -> { prefs.setBigText(!prefs.bigText()); recreate(); }));

        // 语言：跟随系统 → 简体中文 → English → 跟随系统
        final String[] langs = {"", "zh", "en"};
        String[] langNames = getResources().getStringArray(R.array.languages);
        int li = Math.max(0, java.util.Arrays.asList(langs).indexOf(prefs.lang()));
        items.add(new Item(getString(R.string.s_language), langNames[li],
                () -> { prefs.setLang(langs[(li + 1) % langs.length]); recreate(); }));

        items.add(new Item(getString(R.string.s_weather), onOff(prefs.weatherOn()),
                () -> { prefs.setWeatherOn(!prefs.weatherOn()); refresh(); }));
        String city = prefs.city();
        items.add(new Item(getString(R.string.s_city), city != null ? city : getString(R.string.not_set),
                this::askCity));

        items.add(new Item(getString(R.string.s_hidden), getString(R.string.count, prefs.hidden().size()),
                () -> startActivity(new Intent(this, AppsActivity.class)
                        .putExtra(AppsActivity.EXTRA_MODE, AppsActivity.MODE_HIDDEN))));
        items.add(new Item(getString(R.string.s_default_home), "",
                () -> { if (!Launch.openHomeSettings(this)) toast(getString(R.string.no_settings)); }));
        items.add(new Item(getString(R.string.s_other_home), "", this::openOtherHome));
        items.add(new Item(getString(R.string.s_system), "",
                () -> { if (!Launch.systemSettings(this)) toast(getString(R.string.no_settings)); }));
        items.add(new Item(getString(R.string.s_about), version(), () -> {}));
        adapter.notifyDataSetChanged();
    }

    private String version() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return getString(R.string.app_name) + " " + pi.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void askCity() {
        if (searching) return;
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(R.string.city_hint);
        if (prefs.city() != null) input.setText(prefs.city());
        input.setSelectAllOnFocus(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        final AlertDialog dlg = Ui.dialog(this)
                .setTitle(R.string.s_city)
                .setView(input)
                .setPositiveButton(R.string.search, (d, w) -> {
                    String q = input.getText().toString().trim();
                    if (TextUtils.isEmpty(q)) toast(getString(R.string.city_hint));
                    else searchCity(q);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        // 输入法里的“搜索”键也能直接搜索
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                dlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                return true;
            }
            return false;
        });
        if (dlg.getWindow() != null) {
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dlg.show();
        input.requestFocus();
    }

    private void searchCity(String q) {
        searching = true;
        toast(getString(R.string.searching));
        Weather.search(q, Ui.isChinese(this) ? "zh" : "en", places -> {
            searching = false;
            if (isFinishing()) return;
            if (places == null) {
                toast(getString(R.string.search_failed));
                return;
            }
            if (places.isEmpty()) {
                toast(getString(R.string.search_none, q));
                return;
            }
            CharSequence[] names = new CharSequence[places.size()];
            for (int i = 0; i < places.size(); i++) {
                Weather.Place p = places.get(i);
                names[i] = p.parents.isEmpty() ? p.name
                        : getString(R.string.city_item, p.name, TextUtils.join(getString(R.string.list_sep), p.parents));
            }
            Ui.dialog(this)
                    .setTitle(R.string.pick_city)
                    .setItems(names, (d, which) -> {
                        Weather.Place p = places.get(which);
                        prefs.setCity(p.name, p.lat, p.lon);
                        prefs.setWeatherOn(true);
                        toast(getString(R.string.city_set, p.name));
                        refresh();
                    })
                    .show();
        });
    }

    private void openOtherHome() {
        final List<ResolveInfo> homes = Launch.otherHomes(this);
        if (homes.isEmpty()) {
            toast(getString(R.string.no_other_home));
            return;
        }
        PackageManager pm = getPackageManager();
        CharSequence[] names = new CharSequence[homes.size()];
        for (int k = 0; k < homes.size(); k++) names[k] = homes.get(k).loadLabel(pm);
        Ui.dialog(this)
                .setTitle(R.string.s_other_home)
                .setItems(names, (d, which) -> Launch.start(this, Launch.homeIntent(homes.get(which))))
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_setting, parent, false);
            Item it = items.get(i);
            ((TextView) v.findViewById(R.id.s_title)).setText(it.title);
            ((TextView) v.findViewById(R.id.s_value)).setText(it.value);
            return v;
        }
    }
}
