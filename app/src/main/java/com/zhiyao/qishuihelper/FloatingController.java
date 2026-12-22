package com.zhiyao.qishuihelper;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

/**
 * 悬浮窗控制台（署名：知遥）
 *
 * 使用 TYPE_APPLICATION_OVERLAY（Android 8+）显示在其他应用之上，
 * 需授予「显示在其他应用上层」权限；支持拖动、位置记忆与点击展开控制面板。
 */
public class FloatingController {

    public interface Callback {
        void onToggle();
        boolean isRunning();
        int getAdsDone();
        String getStatusText();
    }

    private final AccessibilityService service;
    private final Callback callback;
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private View root, ball, panel, handle;
    private TextView tvBadge, tvStatus, tvCount;
    private Button btnToggle;
    private boolean added = false;
    private boolean expanded = false;

    public FloatingController(AccessibilityService service, Callback callback) {
        this.service = service;
        this.callback = callback;
        this.wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
    }

    public void show() {
        if (added) {
            refresh();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !Settings.canDrawOverlays(service)) {
            AppLog.add("悬浮窗未授权：请在应用内点「授权」开启「显示在其他应用上层」");
            return;
        }
        try {
            root = LayoutInflater.from(service).inflate(R.layout.layout_floating, null);
            ball = root.findViewById(R.id.floatBall);
            panel = root.findViewById(R.id.floatPanel);
            handle = root.findViewById(R.id.floatHandle);
            tvBadge = root.findViewById(R.id.tvFloatBadge);
            tvStatus = root.findViewById(R.id.tvFloatStatus);
            tvCount = root.findViewById(R.id.tvFloatCount);
            btnToggle = root.findViewById(R.id.btnFloatToggle);

            ball.setOnTouchListener(ballTouch);
            handle.setOnTouchListener(handleTouch);
            root.findViewById(R.id.btnFloatCollapse).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setExpanded(false);
                }
            });
            btnToggle.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    callback.onToggle();
                    refresh();
                }
            });
            root.findViewById(R.id.btnFloatLaunch).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = service.getPackageManager().getLaunchIntentForPackage(Config.TARGET_PACKAGE);
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        service.startActivity(i);
                        AppLog.add("悬浮窗：打开汽水音乐");
                    } else {
                        AppLog.add("悬浮窗：未找到汽水音乐");
                    }
                }
            });
            root.findViewById(R.id.btnFloatSettings).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent i = new Intent(service, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    service.startActivity(i);
                }
            });

            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            DisplayMetrics dm = service.getResources().getDisplayMetrics();
            lp.x = (int) (dm.widthPixels * Config.getFloat(service, Config.KEY_FLOAT_X, Config.DEF_FLOAT_X));
            lp.y = (int) (dm.heightPixels * Config.getFloat(service, Config.KEY_FLOAT_Y, Config.DEF_FLOAT_Y));
            clampPosition(lp.x, lp.y);

            wm.addView(root, lp);
            added = true;
            setExpanded(false);
            refresh();
            AppLog.add("悬浮窗已显示（知遥 · 可拖动/点击展开）");
        } catch (Throwable t) {
            AppLog.add("悬浮窗显示失败：" + t.getMessage());
            added = false;
        }
    }

    public void hide() {
        if (!added) return;
        try {
            wm.removeView(root);
        } catch (Throwable ignored) {
        }
        root = null;
        added = false;
        AppLog.add("悬浮窗已隐藏");
    }

    public void refresh() {
        if (!added || tvStatus == null) return;
        int done = callback.getAdsDone();
        tvBadge.setText(String.valueOf(done));
        tvCount.setText("已领取 " + done + " 支");
        tvStatus.setText("状态：" + callback.getStatusText());
        btnToggle.setText(callback.isRunning() ? "停止自动领取" : "启动自动领取");
    }

    private void setExpanded(boolean wantExpanded) {
        expanded = wantExpanded;
        if (!added) return;
        ball.setVisibility(expanded ? View.GONE : View.VISIBLE);
        panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        panel.post(new Runnable() {
            @Override
            public void run() {
                if (!added) return;
                clampPosition(lp.x, lp.y);
                wm.updateViewLayout(root, lp);
            }
        });
    }

    private void clampPosition(int x, int y) {
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        int w = (expanded && panel != null && panel.getWidth() > 0)
                ? panel.getWidth() : (int) (62 * dm.density) + 8;
        int h = (expanded && panel != null && panel.getHeight() > 0)
                ? panel.getHeight() : (int) (62 * dm.density) + 8;
        int statusBar = 0;
        try {
            int id = service.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) statusBar = service.getResources().getDimensionPixelSize(id);
        } catch (Throwable ignored) {
        }
        if (statusBar <= 0) statusBar = (int) (28 * dm.density);
        lp.x = Math.max(4, Math.min(x, dm.widthPixels - w - 4));
        lp.y = Math.max(statusBar + 8, Math.min(y, dm.heightPixels - h - (int) (16 * dm.density)));
    }

    private void savePosition() {
        DisplayMetrics dm = service.getResources().getDisplayMetrics();
        Config.putFloat(service, Config.KEY_FLOAT_X, lp.x / (float) dm.widthPixels);
        Config.putFloat(service, Config.KEY_FLOAT_Y, lp.y / (float) dm.heightPixels);
    }

    private final View.OnTouchListener ballTouch = new DragTouch(true);
    private final View.OnTouchListener handleTouch = new DragTouch(false);

    private final class DragTouch implements View.OnTouchListener {
        private final boolean tapToExpand;
        private float startX, startY;
        private int baseX, baseY;
        private boolean moved;

        DragTouch(boolean tapToExpand) {
            this.tapToExpand = tapToExpand;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (lp == null) return false;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = e.getRawX();
                    startY = e.getRawY();
                    baseX = lp.x;
                    baseY = lp.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - startX;
                    float dy = e.getRawY() - startY;
                    if (Math.abs(dx) > 5 || Math.abs(dy) > 5) moved = true;
                    clampPosition((int) (baseX + dx), (int) (baseY + dy));
                    wm.updateViewLayout(root, lp);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved && tapToExpand) {
                        setExpanded(true);
                    } else if (moved) {
                        savePosition();
                    }
                    return true;
                default:
                    return false;
            }
        }
    }
}
