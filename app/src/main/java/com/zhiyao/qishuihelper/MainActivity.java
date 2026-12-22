package com.zhiyao.qishuihelper;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 主界面。署名：知遥（ZhiYao）
 */
public class MainActivity extends Activity {

    private TextView tvChipA11y, tvChipTarget, tvChipRun, tvLog, tvScreenInfo;
    private ScrollView logScroll;
    private Button btnToggle;
    private Switch swFloat;
    private View llAdvanced;
    private EditText etMaxAds, etWaitSec, etTimeoutSec, etInterval;
    private CheckBox cbAutoLaunch, cbLossless;
    private EditText etReadyX, etReadyY, etRewardX, etRewardY;
    private EditText etExitX, etExitY, etLosslessX, etLosslessY, etPopupX, etPopupY, etFreeX, etFreeY;
    private CheckBox cbExpCapture;
    private Spinner spTestPoint;

    private static final int REQ_CAPTURE = 1001;
    private boolean lastOverlayGranted = false;
    private final Handler handler = new Handler();
    private final Runnable statusRefresh = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppLog.init(this);
        Config.migrate(this);
        // Android 15 对 targetSdk 35 强制 edge-to-edge，显式恢复 Decor 适配系统栏
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(true);
        }
        setContentView(R.layout.activity_main);

        tvChipA11y = findViewById(R.id.tvChipA11y);
        tvChipTarget = findViewById(R.id.tvChipTarget);
        tvChipRun = findViewById(R.id.tvChipRun);
        tvLog = findViewById(R.id.tvLog);
        tvScreenInfo = findViewById(R.id.tvScreenInfo);
        logScroll = findViewById(R.id.logScroll);
        btnToggle = findViewById(R.id.btnToggle);
        swFloat = findViewById(R.id.swFloat);
        llAdvanced = findViewById(R.id.llAdvanced);
        etMaxAds = findViewById(R.id.etMaxAds);
        etWaitSec = findViewById(R.id.etWaitSec);
        etTimeoutSec = findViewById(R.id.etTimeoutSec);
        etInterval = findViewById(R.id.etInterval);
        cbAutoLaunch = findViewById(R.id.cbAutoLaunch);
        cbLossless = findViewById(R.id.cbLossless);
        etReadyX = findViewById(R.id.etReadyX);
        etReadyY = findViewById(R.id.etReadyY);
        etRewardX = findViewById(R.id.etRewardX);
        etRewardY = findViewById(R.id.etRewardY);
        etExitX = findViewById(R.id.etExitX);
        etExitY = findViewById(R.id.etExitY);
        etLosslessX = findViewById(R.id.etLosslessX);
        etLosslessY = findViewById(R.id.etLosslessY);
        etPopupX = findViewById(R.id.etPopupX);
        etPopupY = findViewById(R.id.etPopupY);
        etFreeX = findViewById(R.id.etFreeX);
        etFreeY = findViewById(R.id.etFreeY);
        cbExpCapture = findViewById(R.id.cbExpCapture);
        cbExpCapture.setChecked(Config.getBoolean(this, Config.KEY_EXP_CAPTURE, false));
        spTestPoint = findViewById(R.id.spTestPoint);

        loadConfig();
        AppLog.setListener(new AppLog.Listener() {
            @Override
            public void onChanged(String text) {
                tvLog.setText(text);
                logScroll.post(new Runnable() {
                    @Override
                    public void run() {
                        logScroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });

        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isAccessibilityEnabled()) {
                    Toast.makeText(MainActivity.this, "请先开启无障碍权限", Toast.LENGTH_LONG).show();
                    openAccessibilitySettings();
                    return;
                }
                if (getLaunchIntent(Config.TARGET_PACKAGE) == null) {
                    Toast.makeText(MainActivity.this, "未安装汽水音乐（com.luna.music）", Toast.LENGTH_LONG).show();
                    return;
                }
                boolean on = Config.getBoolean(MainActivity.this, Config.KEY_ENABLED, false);
                if (on) {
                    QishuiAccessibilityService.requestStop(MainActivity.this);
                    AppLog.add("用户点击停止（知遥）");
                } else {
                    saveConfig(false);
                    // 用户点击时在前台直接拉起目标 App，避免 MIUI 后台启动确认弹窗
                    if (cbAutoLaunch.isChecked()) {
                        Intent target = getLaunchIntent(Config.TARGET_PACKAGE);
                        if (target != null) {
                            QishuiAccessibilityService.lastUserLaunchAt = System.currentTimeMillis();
                            target.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            startActivity(target);
                            AppLog.add("用户点击启动，已打开汽水音乐");
                        }
                    }
                    QishuiAccessibilityService.requestStart(MainActivity.this);
                    AppLog.add("用户点击启动（知遥）");
                }
                refreshStatus();
            }
        });

        findViewById(R.id.btnAccessibility).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAccessibilitySettings();
            }
        });

        findViewById(R.id.btnLaunchTarget).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = getLaunchIntent(Config.TARGET_PACKAGE);
                if (i == null) {
                    Toast.makeText(MainActivity.this, "未找到汽水音乐", Toast.LENGTH_SHORT).show();
                    return;
                }
                i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
                AppLog.add("手动打开汽水音乐");
            }
        });

        findViewById(R.id.btnClearLog).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppLog.clear();
            }
        });

        swFloat.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                Config.putBoolean(MainActivity.this, Config.KEY_SHOW_FLOAT, isChecked);
                if (isChecked && !canDrawOverlay()) {
                    Toast.makeText(MainActivity.this, "请先点「授权」开启悬浮窗权限", Toast.LENGTH_LONG).show();
                    openOverlaySettings();
                    return;
                }
                Intent i = new Intent(MainActivity.this, QishuiAccessibilityService.class);
                i.setAction(QishuiAccessibilityService.ACTION_SET_FLOAT);
                i.putExtra("show", isChecked);
                startService(i);
                AppLog.add(isChecked ? "已开启悬浮窗" : "已关闭悬浮窗");
            }
        });

        findViewById(R.id.btnOverlayPerm).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOverlaySettings();
            }
        });

        findViewById(R.id.btnCapture).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ScreenDetector.isRunning()) {
                    CaptureService.stopCapture(MainActivity.this);
                    AppLog.add("已关闭实时检测");
                } else {
                    MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
                    if (mpm == null) {
                        Toast.makeText(MainActivity.this, "当前设备不支持截屏授权", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        new android.app.AlertDialog.Builder(MainActivity.this)
                                .setTitle("实验性实时检测")
                                .setMessage("在 MIUI/HyperOS 上，系统截屏授权可能关闭「无障碍」总开关，导致悬浮窗消失、自动领取停止。若出现该情况，请在「开启无障碍权限」里重新打开总开关。是否继续？")
                                .setNegativeButton("取消", null)
                                .setPositiveButton("继续授权", new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int which) {
                                        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
                                    }
                                })
                                .show();
                    } catch (Throwable t) {
                        Toast.makeText(MainActivity.this, "无法申请截屏：" + t.getMessage(), Toast.LENGTH_LONG).show();
                    }
                }
                refreshStatus();
            }
        });

        findViewById(R.id.btnAdvanced).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean show = llAdvanced.getVisibility() != View.VISIBLE;
                llAdvanced.setVisibility(show ? View.VISIBLE : View.GONE);
                ((Button) v).setText(show ? "收起坐标设置" : "高级坐标设置");
            }
        });

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveConfig(true);
                Toast.makeText(MainActivity.this, "设置已保存 · 知遥", Toast.LENGTH_SHORT).show();
                AppLog.add("配置已保存");
            }
        });

        findViewById(R.id.btnReset).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Config.resetDefaults(MainActivity.this);
                loadConfig();
                Toast.makeText(MainActivity.this, "已恢复默认参数与坐标", Toast.LENGTH_SHORT).show();
                AppLog.add("已恢复默认配置");
            }
        });

        findViewById(R.id.btnTestTap).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveConfig(false);
                final float[] pt = testPointRatio(spTestPoint.getSelectedItemPosition());
                Toast.makeText(MainActivity.this,
                        "3 秒后点击 (" + pt[0] + ", " + pt[1] + ")，请切到汽水音乐界面",
                        Toast.LENGTH_LONG).show();
                AppLog.add("3 秒后测试点击 (" + pt[0] + ", " + pt[1] + ")");
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!isAccessibilityEnabled()) {
                            Toast.makeText(MainActivity.this, "无障碍未开启，无法测试点击", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        Intent i = new Intent(MainActivity.this, QishuiAccessibilityService.class);
                        i.setAction(QishuiAccessibilityService.ACTION_TEST_TAP);
                        i.putExtra("x", pt[0]);
                        i.putExtra("y", pt[1]);
                        startService(i);
                    }
                }, 3000);
            }
        });

        handler.post(statusRefresh);
        AppLog.add("汽水音乐免费听助手 v1.1.0 已就绪 · 署名：知遥");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                CaptureService.submitProjection(this, resultCode, data);
                Toast.makeText(this, "实时检测已授权，出现「领取成功」即点", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "未授权截屏，仍按墙钟计时领取", Toast.LENGTH_SHORT).show();
            }
            refreshStatus();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        boolean granted = canDrawOverlay();
        if (granted && !lastOverlayGranted && swFloat.isChecked()) {
            Intent i = new Intent(this, QishuiAccessibilityService.class);
            i.setAction(QishuiAccessibilityService.ACTION_SET_FLOAT);
            i.putExtra("show", true);
            startService(i);
            AppLog.add("悬浮窗权限已授予，正在显示悬浮窗");
        }
        lastOverlayGranted = granted;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(statusRefresh);
        AppLog.setListener(null);
        super.onDestroy();
    }

    private void loadConfig() {
        etMaxAds.setText(String.valueOf(Config.getInt(this, Config.KEY_MAX_ADS, 20)));
        etWaitSec.setText(String.valueOf(Config.getInt(this, Config.KEY_WAIT_SEC, 24)));
        etTimeoutSec.setText(String.valueOf(Config.getInt(this, Config.KEY_TIMEOUT_SEC, 50)));
        etInterval.setText(String.valueOf(Config.getInt(this, Config.KEY_INTERVAL_MS, 700)));
        cbAutoLaunch.setChecked(Config.getBoolean(this, Config.KEY_AUTO_LAUNCH, true));
        cbLossless.setChecked(Config.getBoolean(this, Config.KEY_CLICK_LOSSLESS, false));
        swFloat.setChecked(Config.getBoolean(this, Config.KEY_SHOW_FLOAT, true));
        DisplayMetrics dm = getResources().getDisplayMetrics();
        tvScreenInfo.setText("当前屏幕 " + dm.widthPixels + "×" + dm.heightPixels
                + "，默认参考 1260×2800 实测比例；能识别控件时不使用坐标。");
        etReadyX.setText(fmt(Config.getFloat(this, Config.KEY_READY_X, Config.DEF_READY_X)));
        etReadyY.setText(fmt(Config.getFloat(this, Config.KEY_READY_Y, Config.DEF_READY_Y)));
        etRewardX.setText(fmt(Config.getFloat(this, Config.KEY_REWARD_X, Config.DEF_REWARD_X)));
        etRewardY.setText(fmt(Config.getFloat(this, Config.KEY_REWARD_Y, Config.DEF_REWARD_Y)));
        etExitX.setText(fmt(Config.getFloat(this, Config.KEY_EXIT_X, Config.DEF_EXIT_X)));
        etExitY.setText(fmt(Config.getFloat(this, Config.KEY_EXIT_Y, Config.DEF_EXIT_Y)));
        etLosslessX.setText(fmt(Config.getFloat(this, Config.KEY_LOSSLESS_X, Config.DEF_LOSSLESS_X)));
        etLosslessY.setText(fmt(Config.getFloat(this, Config.KEY_LOSSLESS_Y, Config.DEF_LOSSLESS_Y)));
        etPopupX.setText(fmt(Config.getFloat(this, Config.KEY_POPUP_X, Config.DEF_POPUP_X)));
        etPopupY.setText(fmt(Config.getFloat(this, Config.KEY_POPUP_Y, Config.DEF_POPUP_Y)));
        etFreeX.setText(fmt(Config.getFloat(this, Config.KEY_FREE_X, Config.DEF_FREE_X)));
        etFreeY.setText(fmt(Config.getFloat(this, Config.KEY_FREE_Y, Config.DEF_FREE_Y)));
    }

    private void saveConfig(boolean toastOnError) {
        Config.putInt(this, Config.KEY_MAX_ADS, parseInt(etMaxAds, 20, 1, 200));
        Config.putInt(this, Config.KEY_WAIT_SEC, parseInt(etWaitSec, 24, 5, 120));
        Config.putInt(this, Config.KEY_TIMEOUT_SEC, parseInt(etTimeoutSec, 50, 10, 180));
        Config.putInt(this, Config.KEY_INTERVAL_MS, parseInt(etInterval, 700, 200, 3000));
        Config.putBoolean(this, Config.KEY_AUTO_LAUNCH, cbAutoLaunch.isChecked());
        Config.putBoolean(this, Config.KEY_CLICK_LOSSLESS, cbLossless.isChecked());
        Config.putBoolean(this, Config.KEY_SHOW_FLOAT, swFloat.isChecked());
        Config.putFloat(this, Config.KEY_READY_X, parseFloat(etReadyX, Config.DEF_READY_X));
        Config.putFloat(this, Config.KEY_READY_Y, parseFloat(etReadyY, Config.DEF_READY_Y));
        Config.putFloat(this, Config.KEY_REWARD_X, parseFloat(etRewardX, Config.DEF_REWARD_X));
        Config.putFloat(this, Config.KEY_REWARD_Y, parseFloat(etRewardY, Config.DEF_REWARD_Y));
        Config.putFloat(this, Config.KEY_EXIT_X, parseFloat(etExitX, Config.DEF_EXIT_X));
        Config.putFloat(this, Config.KEY_EXIT_Y, parseFloat(etExitY, Config.DEF_EXIT_Y));
        Config.putFloat(this, Config.KEY_LOSSLESS_X, parseFloat(etLosslessX, Config.DEF_LOSSLESS_X));
        Config.putFloat(this, Config.KEY_LOSSLESS_Y, parseFloat(etLosslessY, Config.DEF_LOSSLESS_Y));
        Config.putFloat(this, Config.KEY_POPUP_X, parseFloat(etPopupX, Config.DEF_POPUP_X));
        Config.putFloat(this, Config.KEY_POPUP_Y, parseFloat(etPopupY, Config.DEF_POPUP_Y));
        Config.putFloat(this, Config.KEY_FREE_X, parseFloat(etFreeX, Config.DEF_FREE_X));
        Config.putFloat(this, Config.KEY_FREE_Y, parseFloat(etFreeY, Config.DEF_FREE_Y));
        Config.putBoolean(this, Config.KEY_EXP_CAPTURE, cbExpCapture.isChecked());
        if (toastOnError) loadConfig();
    }

    private float[] testPointRatio(int index) {
        switch (index) {
            case 1:
                return new float[]{
                        Config.getFloat(this, Config.KEY_REWARD_X, Config.DEF_REWARD_X),
                        Config.getFloat(this, Config.KEY_REWARD_Y, Config.DEF_REWARD_Y)};
            case 2:
                return new float[]{
                        Config.getFloat(this, Config.KEY_EXIT_X, Config.DEF_EXIT_X),
                        Config.getFloat(this, Config.KEY_EXIT_Y, Config.DEF_EXIT_Y)};
            case 3:
                return new float[]{
                        Config.getFloat(this, Config.KEY_LOSSLESS_X, Config.DEF_LOSSLESS_X),
                        Config.getFloat(this, Config.KEY_LOSSLESS_Y, Config.DEF_LOSSLESS_Y)};
            case 4:
                return new float[]{
                        Config.getFloat(this, Config.KEY_POPUP_X, Config.DEF_POPUP_X),
                        Config.getFloat(this, Config.KEY_POPUP_Y, Config.DEF_POPUP_Y)};
            case 5:
                return new float[]{
                        Config.getFloat(this, Config.KEY_FREE_X, Config.DEF_FREE_X),
                        Config.getFloat(this, Config.KEY_FREE_Y, Config.DEF_FREE_Y)};
            default:
                return new float[]{
                        Config.getFloat(this, Config.KEY_READY_X, Config.DEF_READY_X),
                        Config.getFloat(this, Config.KEY_READY_Y, Config.DEF_READY_Y)};
        }
    }

    private void refreshStatus() {
        boolean a11y = isAccessibilityEnabled();
        boolean target = getLaunchIntent(Config.TARGET_PACKAGE) != null;
        boolean on = Config.getBoolean(this, Config.KEY_ENABLED, false);
        tvChipA11y.setText("无障碍 " + (a11y ? "已开启 ✓" : "未开启 ✗"));
        tvChipTarget.setText("汽水 " + (target ? "已安装 ✓" : "未安装 ✗"));
        tvChipRun.setText("自动领取 " + (on ? "运行中" : "停止"));
        btnToggle.setText(on ? "停止自动领取" : "启动自动领取");
        Button btnA11y = findViewById(R.id.btnAccessibility);
        btnA11y.setVisibility(a11y ? View.GONE : View.VISIBLE);
        if (!a11y) {
            boolean masterOff;
            try {
                masterOff = Settings.Secure.getInt(getContentResolver(),
                        Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1;
            } catch (Throwable t) {
                masterOff = false;
            }
            btnA11y.setText(masterOff ? "无障碍总开关被系统关闭，点此恢复" : "开启无障碍权限");
        }
        boolean overlayOk = canDrawOverlay();
        findViewById(R.id.btnOverlayPerm).setVisibility(overlayOk ? View.GONE : View.VISIBLE);
        Button btnCapture = findViewById(R.id.btnCapture);
        btnCapture.setVisibility(Config.getBoolean(this, Config.KEY_EXP_CAPTURE, false)
                ? View.VISIBLE : View.GONE);
        btnCapture.setText(ScreenDetector.isRunning()
                ? "关闭实时检测（" + ScreenDetector.statusText() + "）"
                : "开启实时检测（实验性）");
    }

    private boolean isAccessibilityEnabled() {
        try {
            int enabled = Settings.Secure.getInt(getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            if (enabled != 1) return false;
            String flat = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(flat)) return false;
            String name = getPackageName() + "/" + QishuiAccessibilityService.class.getName();
            String shortName = QishuiAccessibilityService.class.getName();
            for (String item : flat.split(":")) {
                if (item.equalsIgnoreCase(name) || item.endsWith("/" + shortName)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean canDrawOverlay() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return Settings.canDrawOverlays(this);
    }

    private void openOverlaySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开悬浮窗设置：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openAccessibilitySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开无障碍设置：" + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private Intent getLaunchIntent(String pkg) {
        try {
            return getPackageManager().getLaunchIntentForPackage(pkg);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int parseInt(EditText et, int def, int min, int max) {
        try {
            int v = Integer.parseInt(et.getText().toString().trim());
            return Math.max(min, Math.min(max, v));
        } catch (Exception e) {
            return def;
        }
    }

    private static float parseFloat(EditText et, float def) {
        try {
            return Config.clampRatio(Float.parseFloat(et.getText().toString().trim()));
        } catch (Exception e) {
            return def;
        }
    }

    private static String fmt(float v) {
        return String.format(java.util.Locale.US, "%.3f", v);
    }
}
