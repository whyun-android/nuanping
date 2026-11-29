package com.whyun.nuanping;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;

/** 所有界面的基类：统一处理大字模式、壁纸，以及遥控器的长按和菜单键。 */
abstract class BaseActivity extends Activity {
    protected Prefs prefs;
    private boolean createdWithBigText;
    /** 为 true 时界面即将重建，子类的 onResume 应直接返回。 */
    protected boolean recreating;

    private boolean swallowCenterUp;
    private long lastLongPress;

    private String createdWithLang;

    @Override
    protected void attachBaseContext(Context base) {
        Prefs p = new Prefs(base);
        createdWithBigText = p.bigText();
        createdWithLang = p.lang();
        super.attachBaseContext(Ui.wrap(base, createdWithBigText, createdWithLang));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
    }

    /** 当前在前台的界面，局域网接口改了设置时通知它刷新。只在主线程读写。 */
    private static BaseActivity resumed;

    @Override
    protected void onResume() {
        super.onResume();
        resumed = this;
        // 在设置里切换了大字模式或语言：回到这个界面时重建
        if (needsRecreate()) {
            recreating = true;
            recreate();
            return;
        }
        Ui.applyWallpaper(this, prefs.wallpaper());
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (resumed == this) resumed = null;
    }

    private boolean needsRecreate() {
        return prefs.bigText() != createdWithBigText || !prefs.lang().equals(createdWithLang);
    }

    /** 局域网接口改了设置（主线程调用）。 */
    static void onExternalChange() {
        BaseActivity a = resumed;
        if (a == null || a.isFinishing() || a.recreating) return;
        if (a.needsRecreate()) {
            a.recreating = true;
            a.recreate();
            return;
        }
        Ui.applyWallpaper(a, a.prefs.wallpaper());
        a.reloadContent();
    }

    /** 设置在别处被改了，重新读取并显示。 */
    protected void reloadContent() {}

    /**
     * 长按确定键、或者按菜单键：对当前焦点执行“长按”。
     * 系统自带的长按依赖按住的时长，不同遥控器表现不一，这里按 KeyEvent 的长按标记再兜底一次。
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean center = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (center && e.getAction() == KeyEvent.ACTION_UP && swallowCenterUp) {
            swallowCenterUp = false;
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN
                && ((center && e.isLongPress()) || (k == KeyEvent.KEYCODE_MENU && e.getRepeatCount() == 0))) {
            if (longPressFocused()) {
                if (center) swallowCenterUp = true;
                return true;
            }
        }
        if (center && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) swallowCenterUp = false;
        return super.dispatchKeyEvent(e);
    }

    private boolean longPressFocused() {
        View f = getCurrentFocus();
        if (f == null) return false;
        if (f instanceof AdapterView) {
            AdapterView<?> av = (AdapterView<?>) f;
            int pos = av.getSelectedItemPosition();
            AdapterView.OnItemLongClickListener l = av.getOnItemLongClickListener();
            if (pos < 0 || l == null) return false;
            return l.onItemLongClick(av, av.getSelectedView(), pos, av.getSelectedItemId());
        }
        return f.isLongClickable() && f.performLongClick();
    }

    /** 系统长按和上面的兜底可能先后触发，长按回调里先调用它去重。 */
    protected boolean acceptLongPress() {
        long now = SystemClock.uptimeMillis();
        if (now - lastLongPress < 1000) return false;
        lastLongPress = now;
        return true;
    }
}
