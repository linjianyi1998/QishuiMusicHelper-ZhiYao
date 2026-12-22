package com.zhiyao.qishuihelper;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 配置持久化。所有参数仅保存在本机 SharedPreferences，不联网、不上传。
 * 署名：知遥（ZhiYao）
 */
public final class Config {
    public static final String TARGET_PACKAGE = "com.luna.music";
    public static final String AUTHOR = "知遥";

    private static final String PREF = "qishui_zhiyao_config";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_MAX_ADS = "max_ads";
    public static final String KEY_WAIT_SEC = "wait_sec";
    public static final String KEY_TIMEOUT_SEC = "timeout_sec";
    public static final String KEY_INTERVAL_MS = "interval_ms";
    public static final String KEY_AUTO_LAUNCH = "auto_launch";
    public static final String KEY_CLICK_LOSSLESS = "click_lossless";
    public static final String KEY_SHOW_FLOAT = "show_float";
    public static final String KEY_FLOAT_X = "float_x";
    public static final String KEY_FLOAT_Y = "float_y";
    public static final float DEF_FLOAT_X = 0.06f;
    public static final float DEF_FLOAT_Y = 0.52f;

    public static final String KEY_READY_X = "ready_x";
    public static final String KEY_READY_Y = "ready_y";
    public static final String KEY_REWARD_X = "reward_x";
    public static final String KEY_REWARD_Y = "reward_y";
    public static final String KEY_EXIT_X = "exit_x";
    public static final String KEY_EXIT_Y = "exit_y";
    public static final String KEY_LOSSLESS_X = "lossless_x";
    public static final String KEY_LOSSLESS_Y = "lossless_y";
    public static final String KEY_POPUP_X = "popup_x";
    public static final String KEY_POPUP_Y = "popup_y";
    public static final String KEY_FREE_X = "free_x";
    public static final String KEY_FREE_Y = "free_y";
    public static final String KEY_EXP_CAPTURE = "exp_capture";

    // 参考 qishui-AutoJs6-assistant 在 1260x2800 上标定的比例坐标
    public static final float DEF_READY_X = 0.924f;
    public static final float DEF_READY_Y = 0.073f;
    public static final float DEF_REWARD_X = 0.500f;
    public static final float DEF_REWARD_Y = 0.552f;
    public static final float DEF_EXIT_X = 0.500f;
    public static final float DEF_EXIT_Y = 0.613f;
    public static final float DEF_LOSSLESS_X = 0.500f;
    public static final float DEF_LOSSLESS_Y = 0.935f;
    // 「看视频全天免费听」弹窗的「去看视频」按钮（1080×2400 实测 y≈2150）
    public static final float DEF_POPUP_X = 0.500f;
    public static final float DEF_POPUP_Y = 0.896f;
    // 播放页「免费听N天」固定兜底（开源脚本实测 975/1260, 2282/2800）
    public static final float DEF_FREE_X = 0.774f;
    public static final float DEF_FREE_Y = 0.815f;

    private Config() {}

    private static SharedPreferences pref(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean getBoolean(Context c, String key, boolean def) {
        return pref(c).getBoolean(key, def);
    }

    public static void putBoolean(Context c, String key, boolean value) {
        pref(c).edit().putBoolean(key, value).apply();
    }

    public static int getInt(Context c, String key, int def) {
        return pref(c).getInt(key, def);
    }

    public static void putInt(Context c, String key, int value) {
        pref(c).edit().putInt(key, value).apply();
    }

    public static float getFloat(Context c, String key, float def) {
        return pref(c).getFloat(key, def);
    }

    public static void putFloat(Context c, String key, float value) {
        pref(c).edit().putFloat(key, clampRatio(value)).apply();
    }

    public static float clampRatio(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    public static void resetDefaults(Context c) {
        pref(c).edit()
                .putInt(KEY_MAX_ADS, 20)
                .putInt(KEY_WAIT_SEC, 24)
                .putInt(KEY_TIMEOUT_SEC, 50)
                .putInt(KEY_INTERVAL_MS, 700)
                .putBoolean(KEY_AUTO_LAUNCH, true)
                .putBoolean(KEY_CLICK_LOSSLESS, false)
                .putBoolean(KEY_SHOW_FLOAT, true)
                .putFloat(KEY_READY_X, DEF_READY_X)
                .putFloat(KEY_READY_Y, DEF_READY_Y)
                .putFloat(KEY_REWARD_X, DEF_REWARD_X)
                .putFloat(KEY_REWARD_Y, DEF_REWARD_Y)
                .putFloat(KEY_EXIT_X, DEF_EXIT_X)
                .putFloat(KEY_EXIT_Y, DEF_EXIT_Y)
                .putFloat(KEY_LOSSLESS_X, DEF_LOSSLESS_X)
                .putFloat(KEY_LOSSLESS_Y, DEF_LOSSLESS_Y)
                .putFloat(KEY_POPUP_X, DEF_POPUP_X)
                .putFloat(KEY_POPUP_Y, DEF_POPUP_Y)
                .putFloat(KEY_FREE_X, DEF_FREE_X)
                .putFloat(KEY_FREE_Y, DEF_FREE_Y)
                .apply();
    }
}
