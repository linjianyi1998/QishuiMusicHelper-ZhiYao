package com.zhiyao.qishuihelper;

import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 进程内共享日志（Activity 与 AccessibilityService 同进程），附带「知遥」署名头。
 */
public final class AppLog {
    private static final int MAX = 300;
    private static final List<String> LINES = new ArrayList<String>();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static Listener listener;

    public interface Listener {
        void onChanged(String text);
    }

    private AppLog() {}

    public static synchronized void setListener(Listener l) {
        listener = l;
        if (l != null) l.onChanged(snapshot());
    }

    public static synchronized String snapshot() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 汽水音乐免费听助手 · 署名：知遥（ZhiYao）===\n");
        for (String line : LINES) sb.append(line).append('\n');
        return sb.toString();
    }

    public static void add(final String msg) {
        String line;
        synchronized (AppLog.class) {
            String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
            line = "[" + ts + "] " + msg;
            LINES.add(line);
            while (LINES.size() > MAX) LINES.remove(0);
        }
        final String text = snapshot();
        UI.post(new Runnable() {
            @Override
            public void run() {
                synchronized (AppLog.class) {
                    if (listener != null) listener.onChanged(text);
                }
            }
        });
    }

    public static synchronized void clear() {
        LINES.clear();
        if (listener != null) listener.onChanged(snapshot());
    }
}
