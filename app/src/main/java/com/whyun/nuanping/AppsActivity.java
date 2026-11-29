package com.whyun.nuanping;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 应用宫格。几种模式：
 * 普通（打开应用，长按弹操作）、选常用、选开机应用、管理已隐藏的应用。
 */
public class AppsActivity extends BaseActivity {

    static final String EXTRA_MODE = "mode";
    static final int MODE_OPEN = 0;
    static final int MODE_PICK_FAVORITE = 1;
    static final int MODE_TARGET = 2;
    static final int MODE_HIDDEN = 3;

    private int mode;
    private final List<AppRepo.Entry> apps = new ArrayList<>();
    private GridView grid;
    private TextView title, empty;
    private BaseAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_apps);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_OPEN);
        grid = findViewById(R.id.grid);
        title = findViewById(R.id.title);
        empty = findViewById(R.id.empty);
        grid.setEmptyView(empty);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> onPick(apps.get(pos)));
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (mode != MODE_OPEN) return false;
            if (!acceptLongPress()) return true;
            appMenu(apps.get(pos));
            return true;
        });

        switch (mode) {
            case MODE_PICK_FAVORITE: title.setText(R.string.title_pick_favorite); break;
            case MODE_TARGET: title.setText(R.string.title_pick_target); break;
            case MODE_HIDDEN: title.setText(R.string.title_hidden); break;
            default: title.setText(R.string.title_apps); break;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (recreating) return;
        reload();
    }

    @Override
    protected void reloadContent() {
        reload();
    }

    private void reload() {
        int keep = grid.getSelectedItemPosition();
        apps.clear();
        if (mode == MODE_HIDDEN) {
            Set<String> hidden = prefs.hidden();
            for (AppRepo.Entry e : AppRepo.all(this)) if (hidden.contains(e.pkg)) apps.add(e);
            empty.setText(R.string.empty_hidden);
        } else {
            List<String> favs = prefs.favorites();
            for (AppRepo.Entry e : AppRepo.visible(this, prefs)) {
                if (mode == MODE_PICK_FAVORITE && favs.contains(e.pkg)) continue;
                apps.add(e);
            }
            empty.setText(R.string.empty_apps);
        }
        adapter.notifyDataSetChanged();
        if (!apps.isEmpty()) {
            grid.setSelection(Math.max(0, Math.min(keep, apps.size() - 1)));
            grid.requestFocus();
        }
    }

    private void onPick(AppRepo.Entry a) {
        switch (mode) {
            case MODE_PICK_FAVORITE:
                if (prefs.addFavorite(a.pkg)) toast(getString(R.string.favorite_added, a.label));
                else toast(getString(R.string.favorite_full, Prefs.MAX_FAVORITES));
                finish();
                break;
            case MODE_TARGET:
                prefs.setTarget(a.pkg);
                toast(getString(R.string.target_set, a.label));
                finish();
                break;
            case MODE_HIDDEN:
                Ui.dialog(this)
                        .setTitle(a.label)
                        .setMessage(R.string.unhide_msg)
                        .setPositiveButton(R.string.unhide, (d, w) -> {
                            prefs.unhide(a.pkg);
                            reload();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                break;
            default:
                if (!Launch.open(this, a.pkg)) toast(getString(R.string.launch_failed));
        }
    }

    private void appMenu(final AppRepo.Entry a) {
        final boolean fav = prefs.isFavorite(a.pkg);
        final boolean isTarget = a.pkg.equals(prefs.target());
        List<CharSequence> names = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        names.add(getString(fav ? R.string.remove_favorite : R.string.add_to_favorite));
        actions.add(() -> {
            if (fav) prefs.removeFavorite(a.pkg);
            else if (prefs.addFavorite(a.pkg)) toast(getString(R.string.favorite_added, a.label));
            else toast(getString(R.string.favorite_full, Prefs.MAX_FAVORITES));
            adapter.notifyDataSetChanged();
        });
        if (!isTarget) {
            names.add(getString(R.string.set_target));
            actions.add(() -> {
                prefs.setTarget(a.pkg);
                toast(getString(R.string.target_set, a.label));
                adapter.notifyDataSetChanged();
            });
        }
        names.add(getString(R.string.hide));
        actions.add(() -> {
            prefs.hide(a.pkg);
            toast(getString(R.string.hidden_done, a.label));
            reload();
        });
        names.add(getString(R.string.app_info));
        actions.add(() -> Launch.appInfo(this, a.pkg));

        Ui.dialog(this)
                .setTitle(a.label)
                .setItems(names.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.item_app, parent, false);
            AppRepo.Entry a = apps.get(i);
            ((ImageView) v.findViewById(R.id.icon)).setImageDrawable(AppRepo.icon(AppsActivity.this, a.pkg));
            String mark = "";
            if (a.pkg.equals(prefs.target())) mark = "▶ ";
            else if (mode == MODE_OPEN && prefs.isFavorite(a.pkg)) mark = "★ ";
            ((TextView) v.findViewById(R.id.label)).setText(mark + a.label);
            return v;
        }
    }
}
