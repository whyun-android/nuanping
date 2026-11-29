package com.whyun.nuanping;

import android.app.Application;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.Date;

/** 记录最后一次崩溃，方便用 adb 查看：files/last_crash.txt */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try (PrintStream ps = new PrintStream(new FileOutputStream(new File(getFilesDir(), "last_crash.txt")))) {
                ps.println(new Date());
                e.printStackTrace(ps);
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
        // 打开了“局域网控制”时，随应用进程启动服务
        LanServer.get(this).sync();
    }
}
