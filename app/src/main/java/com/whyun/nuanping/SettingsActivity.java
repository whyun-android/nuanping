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

        /** 分组标题：没有动作，不能选中。 */
        boolean isHeader() { return action == null; }
    }

    private void header(int title) {
        items.add(new Item(getString(title), null, null));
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
        fitWidth();
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Item it = items.get(pos);
            if (!it.isHeader()) it.action.run();
        });
        // 往上移到一组的第一项时，把这一组的标题也滚出来（标题不能选中，ListView 不会自动露出它）
        list.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                int above = pos - 1;
                if (above >= 0 && items.get(above).isHeader() && above < list.getFirstVisiblePosition() + 1) {
                    list.post(() -> list.setSelectionFromTop(pos, headerHeight(above)));
                }
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
    }

    private int headerHeight(int pos) {
        View h = list.getChildAt(pos - list.getFirstVisiblePosition());
        if (h != null) return h.getHeight() + list.getDividerHeight();
        return (int) (48 * getResources().getDisplayMetrics().density);
    }

    /**
     * 列表宽度跟着屏幕走：占屏幕宽度的 72%，最多 1000dp；屏幕窄时至少 640dp（不超过屏幕）。
     * 固定 640dp 在低密度的大屏上只占三分之一，大字模式下标题和右侧的值会挤在一起。
     */
    private void fitWidth() {
        float dp = getResources().getDisplayMetrics().density;
        int screen = getResources().getDisplayMetrics().widthPixels;
        int w = (int) Math.min(screen * 0.72f, 1000 * dp);
        w = Math.max(w, (int) Math.min(640 * dp, screen - 48 * dp));
        list.getLayoutParams().width = w;
        valueMax = (int) (w * 0.45f);
    }

    private int valueMax;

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
        header(R.string.g_startup);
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

        header(R.string.g_look);
        String homeName = prefs.homeName();
        items.add(new Item(getString(R.string.s_home_name),
                homeName != null ? homeName : getString(R.string.home_name_default, getString(R.string.app_name)),
                this::askHomeName));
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

        header(R.string.g_weather);
        items.add(new Item(getString(R.string.s_weather), onOff(prefs.weatherOn()),
                () -> { prefs.setWeatherOn(!prefs.weatherOn()); refresh(); }));
        String city = prefs.city();
        items.add(new Item(getString(R.string.s_city), city != null ? city : getString(R.string.not_set),
                this::askCity));

        header(R.string.g_lan);
        items.add(new Item(getString(R.string.s_lan), onOff(prefs.lanOn()), () -> {
            prefs.setLanOn(!prefs.lanOn());
            LanServer.get(this).sync();
            refresh();
        }));
        if (prefs.lanOn()) {
            LanServer lan = LanServer.get(this);
            String addr = lan.address();
            items.add(new Item(getString(R.string.s_lan_address),
                    lan.port() < 0 ? getString(R.string.lan_not_running)
                            : addr != null ? addr : getString(R.string.lan_no_network),
                    this::refresh));
            if (lan.port() >= 0) items.add(new Item(getString(R.string.s_lan_pair), "", this::showPairCode));
            items.add(new Item(getString(R.string.s_lan_devices),
                    getString(R.string.count, lan.clients().size()), this::showLanDevices));
        }

        header(R.string.g_more);
        items.add(new Item(getString(R.string.s_hidden), getString(R.string.count, prefs.hidden().size()),
                () -> startActivity(new Intent(this, AppsActivity.class)
                        .putExtra(AppsActivity.EXTRA_MODE, AppsActivity.MODE_HIDDEN))));
        items.add(new Item(getString(R.string.s_default_home), "",
                () -> { if (!Launch.openHomeSettings(this)) toast(getString(R.string.no_settings)); }));
        items.add(new Item(getString(R.string.s_other_home), "", this::openOtherHome));
        items.add(new Item(getString(R.string.s_system), "",
                () -> { if (!Launch.systemSettings(this)) toast(getString(R.string.no_settings)); }));
        items.add(new Item(getString(R.string.s_about), version(), this::showAbout));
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

    private void showAbout() {
        String ver = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")";
        String built = BuildConfig.BUILD_TIME_MILLIS > 0
                ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Ui.locale(this))
                        .format(new java.util.Date(BuildConfig.BUILD_TIME_MILLIS))
                : getString(R.string.about_unknown);
        Ui.dialog(this)
                .setTitle(getString(R.string.about_title, getString(R.string.app_name)))
                .setMessage(getString(R.string.about_body, ver, built, getPackageName()))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** 修改首页左上角的名称；留空或点“恢复默认”就用默认名称（随界面语言变化）。 */
    private void askHomeName() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(getString(R.string.home_name_hint, getString(R.string.app_name)));
        if (prefs.homeName() != null) input.setText(prefs.homeName());
        input.setSelectAllOnFocus(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        final AlertDialog dlg = Ui.dialog(this)
                .setTitle(R.string.s_home_name)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    prefs.setHomeName(input.getText().toString());
                    LanServer.get(this).refreshNsd();
                    refresh();
                })
                .setNeutralButton(R.string.home_name_reset, (d, w) -> {
                    prefs.setHomeName(null);
                    LanServer.get(this).refreshNsd();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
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

    /** 显示配对码；配对成功、过期或关闭对话框时，配对码作废。 */
    private void showPairCode() {
        final LanServer lan = LanServer.get(this);
        final AlertDialog[] holder = new AlertDialog[1];
        String code = lan.openPairing(client -> {
            if (holder[0] != null && holder[0].isShowing()) holder[0].dismiss();
            toast(getString(R.string.lan_paired, client));
            if (!isFinishing()) refresh();
        });
        float dp = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (24 * dp);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView big = new TextView(this);
        big.setText(code.substring(0, 3) + " " + code.substring(3));
        big.setTextSize(48);
        big.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        big.setTextColor(0xFFFFB74D);
        big.setGravity(android.view.Gravity.CENTER);
        TextView hint = new TextView(this);
        String addr = lan.address();
        hint.setText(getString(R.string.lan_pair_hint, addr != null ? addr : getString(R.string.lan_no_network)));
        hint.setTextSize(18);
        hint.setPadding(0, pad / 2, 0, 0);
        box.addView(big);
        box.addView(hint);
        final AlertDialog dlg = Ui.dialog(this)
                .setTitle(R.string.s_lan_pair)
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        holder[0] = dlg;
        dlg.setOnDismissListener(d -> lan.closePairing());
        dlg.show();
        list.postDelayed(() -> { if (dlg.isShowing()) dlg.dismiss(); }, LanServer.CODE_TTL);
    }

    private void showLanDevices() {
        final LanServer lan = LanServer.get(this);
        final List<LanServer.Client> clients = lan.clients();
        if (clients.isEmpty()) {
            toast(getString(R.string.lan_no_devices));
            return;
        }
        java.text.DateFormat fmt = java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, Ui.locale(this));
        CharSequence[] names = new CharSequence[clients.size()];
        for (int k = 0; k < clients.size(); k++) {
            LanServer.Client c = clients.get(k);
            names[k] = getString(R.string.lan_last_used, c.name, fmt.format(new java.util.Date(c.lastUsed)));
        }
        Ui.dialog(this)
                .setTitle(R.string.s_lan_devices)
                .setItems(names, (d, which) -> {
                    final LanServer.Client c = clients.get(which);
                    Ui.dialog(this)
                            .setTitle(R.string.s_lan_devices)
                            .setMessage(getString(R.string.lan_remove_msg, c.name))
                            .setPositiveButton(R.string.lan_remove, (d2, w) -> {
                                lan.revoke(c.hash);
                                refresh();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                })
                .show();
    }

    @Override
    protected void reloadContent() {
        refresh();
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
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return items.get(i).isHeader() ? 1 : 0; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return !items.get(i).isHeader(); }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Item it = items.get(i);
            if (it.isHeader()) {
                if (v == null) v = getLayoutInflater().inflate(R.layout.item_setting_header, parent, false);
                ((TextView) v).setText(it.title);
                return v;
            }
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_setting, parent, false);
            ((TextView) v.findViewById(R.id.s_title)).setText(it.title);
            TextView value = v.findViewById(R.id.s_value);
            value.setMaxWidth(valueMax);
            value.setText(it.value);
            return v;
        }
    }
}
