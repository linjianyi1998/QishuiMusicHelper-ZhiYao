package com.zhiyao.qishuihelper;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 汽水音乐看广告领「免费听」辅助服务。
 *
 * 设计参考（开源）：
 *  - lc168955-stack/qishui-AutoJs6-assistant：目标包名、Activity 名称、两段式领取、比例坐标、墙钟计时
 *  - yangmiemie579/fuckqishuishui-miemie：福利入口与循环任务流拆分
 *  - gkd-kit/gkd、LGH1996/TapClick：控件优先 + 坐标兜底、按包名限定作用范围
 *
 * 策略：控件节点优先；广告页为 SurfaceView 无控件时，用比例坐标手势兜底。
 * 署名：知遥（ZhiYao）
 */
public class QishuiAccessibilityService extends AccessibilityService {

    private static final int S_IDLE = 0;
    private static final int S_LAUNCH = 1;
    private static final int S_ENTRY = 2;
    private static final int S_AD = 3;
    private static final int S_CLAIM = 4;
    private static final int S_DONE = 5;

    private static final String[] KW_SKIP = {"跳过", "skip"};
    private static final String[] KW_READY = {"领取成功", "可领取奖励", "已可领取", "点击领取奖励"};
    private static final String[] KW_REWARD = {"领取奖励", "立即领取", "领取时长", "领取免费听", "免费领取"};
    private static final String[] KW_ENTRY = {"免费听", "看广告", "领时长", "福利中心", "免费领VIP", "免费听VIP", "免费会员", "去看视频", "全天免费听"};
    private static final String[] KW_LOSSLESS = {"明日无损", "无损音质", "享明日无损"};
    private static final String[] KW_EXIT = {"坚持退出", "暂不领取", "下次再说", "残忍拒绝"};

    private static final Pattern COUNTDOWN = Pattern.compile("(\\d+)\\s*秒后可领取");

    /** MainActivity 在前台用户点击时拉起目标 App 的时间，服务据此跳过重复拉起 */
    public static volatile long lastUserLaunchAt = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                onTick();
            } finally {
                handler.postDelayed(this, 500);
            }
        }
    };

    private volatile boolean busy = false;
    private volatile boolean claiming = false;
    private volatile int state = S_IDLE;
    private volatile int adsDone = 0;
    private volatile int failStreak = 0;
    private volatile String lastPackage = "";
    private volatile String lastActivity = "";
    private volatile long adStartAt = 0L;
    private volatile long readyAt = 0L;
    private volatile long lastActionAt = 0L;
    private volatile long lastLaunchAt = 0L;
    private volatile long lastProgressAt = 0L;
    private volatile long lastLogAt = 0L;
    private volatile long lastScanAt = 0L;
    private volatile long lastFloatAt = 0L;
    private volatile int popupTapCount = 0;

    public static final String ACTION_TEST_TAP = "com.zhiyao.qishuihelper.TEST_TAP";
    public static final String ACTION_SET_FLOAT = "com.zhiyao.qishuihelper.SET_FLOAT";

    private FloatingController floating;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            if (ACTION_TEST_TAP.equals(intent.getAction())) {
                float x = intent.getFloatExtra("x", 0.5f);
                float y = intent.getFloatExtra("y", 0.5f);
                tapRatio(x, y, "测试点击");
            } else if (ACTION_SET_FLOAT.equals(intent.getAction())) {
                boolean show = intent.getBooleanExtra("show", true);
                Config.putBoolean(this, Config.KEY_SHOW_FLOAT, show);
                if (floating != null) {
                    if (show) floating.show(); else floating.hide();
                }
            }
        }
        return START_STICKY;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AppLog.init(this);
        AppLog.add("无障碍服务已连接 · 署名：知遥（ZhiYao）");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 600);
        floating = new FloatingController(this, new FloatingController.Callback() {
            @Override
            public void onToggle() {
                if (Config.getBoolean(QishuiAccessibilityService.this, Config.KEY_ENABLED, false)) {
                    stopRun("悬浮窗手动停止");
                } else {
                    // 悬浮窗点击时通常汽水音乐已在前台，避免服务再后台拉起触发确认弹窗
                    lastUserLaunchAt = System.currentTimeMillis();
                    startRun();
                }
            }

            @Override
            public boolean isRunning() {
                return Config.getBoolean(QishuiAccessibilityService.this, Config.KEY_ENABLED, false)
                        && state != S_IDLE;
            }

            @Override
            public int getAdsDone() {
                return adsDone;
            }

            @Override
            public String getStatusText() {
                switch (state) {
                    case S_LAUNCH:
                        return "拉起汽水音乐";
                    case S_ENTRY:
                        return "寻找免费听入口";
                    case S_AD:
                        long sec = adStartAt == 0 ? 0 : (System.currentTimeMillis() - adStartAt) / 1000;
                        return "广告等待 " + sec + "s";
                    case S_CLAIM:
                        return "领取中";
                    case S_DONE:
                        return "已达上限";
                    default:
                        return "待命";
                }
            }
        });
        if (Config.getBoolean(this, Config.KEY_SHOW_FLOAT, true)) floating.show();
        if (Config.getBoolean(this, Config.KEY_ENABLED, false)) {
            startRun();
        } else {
            AppLog.add("待命：点「启动自动领取」或悬浮窗开始");
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacks(tick);
        handler.removeCallbacksAndMessages(null);
        if (floating != null) floating.hide();
        AppLog.add("无障碍服务已断开（系统回收或用户在设置中关闭）");
        return super.onUnbind(intent);
    }

    private void refreshFloat() {
        if (floating != null) floating.refresh();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (event.getPackageName() != null) lastPackage = event.getPackageName().toString();
        if (!Config.TARGET_PACKAGE.equals(lastPackage)) return;
        // 只在窗口状态变化时记录 Activity/窗口类名；内容变化事件的 className 是 View 类，会污染判断
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getClassName() != null) {
            lastActivity = event.getClassName().toString();
        }
        if (!Config.getBoolean(this, Config.KEY_ENABLED, false)) return;

        int type = event.getEventType();
        long now = System.currentTimeMillis();
        boolean important = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        if (!important && now - lastScanAt < 260) return;
        lastScanAt = now;
        process(now);
    }

    @Override
    public void onInterrupt() {
        AppLog.add("无障碍服务被中断");
    }

    /** 由 MainActivity 调用（通过 SharedPreferences 变更 + 事件触发） */
    public static void requestStart(android.content.Context context) {
        Config.putBoolean(context, Config.KEY_ENABLED, true);
    }

    public static void requestStop(android.content.Context context) {
        Config.putBoolean(context, Config.KEY_ENABLED, false);
    }

    private void startRun() {
        adsDone = 0;
        failStreak = 0;
        claiming = false;
        state = S_LAUNCH;
        lastProgressAt = System.currentTimeMillis();
        readyAt = 0L;
        adStartAt = 0L;
        AppLog.add("=== 启动自动领取（最多 "
                + Config.getInt(this, Config.KEY_MAX_ADS, 20) + " 支广告）===");
        ensureTargetForeground(true);
        refreshFloat();
    }

    private void stopRun(String reason) {
        state = S_IDLE;
        claiming = false;
        Config.putBoolean(this, Config.KEY_ENABLED, false);
        AppLog.add("已停止：" + reason + "（本次完成 " + adsDone + " 支）");
        refreshFloat();
    }

    private void ensureTargetForeground(boolean force) {
        long now = System.currentTimeMillis();
        if (now - lastUserLaunchAt < 10000) return;
        if (!force && now - lastLaunchAt < 8000) return;
        if (Config.TARGET_PACKAGE.equals(lastPackage) && !force) return;
        if (!Config.getBoolean(this, Config.KEY_AUTO_LAUNCH, true)) return;
        lastLaunchAt = now;
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(Config.TARGET_PACKAGE);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
                AppLog.add("拉起汽水音乐 " + Config.TARGET_PACKAGE);
            } else {
                AppLog.add("未检测到汽水音乐，请先安装应用");
            }
        } catch (Throwable t) {
            AppLog.add("拉起失败：" + t.getMessage());
        }
    }

    private void onTick() {
        if (!Config.getBoolean(this, Config.KEY_ENABLED, false)) {
            if (state != S_IDLE) stopRun("开关已关闭");
            return;
        }
        if (state == S_IDLE) {
            startRun();
            return;
        }
        long now = System.currentTimeMillis();
        if (state == S_LAUNCH && now - lastLaunchAt > 5000) {
            ensureTargetForeground(false);
        }
        if (now - lastFloatAt > 1200) {
            lastFloatAt = now;
            refreshFloat();
        }
        process(now);
    }

    private static final class Scan {
        AccessibilityNodeInfo skip, ready, reward, entry, lossless, exit;
        AccessibilityNodeInfo freeListen, welfare, claimDuration, live;
        int countdownSec = -1;
        int nodeCount = 0;
    }

    private void process(long now) {
        if (busy) return;
        busy = true;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            Scan s = new Scan();
            if (root != null) collect(root, s, 0);
            // 广告胶囊常渲染在独立悬浮窗口，遍历全部窗口补足检测（无需截屏权限）
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> wins = getWindows();
            if (wins != null) {
                for (android.view.accessibility.AccessibilityWindowInfo w : wins) {
                    if (w == null || w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
                    AccessibilityNodeInfo wr = w.getRoot();
                    if (wr != null) {
                        collect(wr, s, 0);
                        wr.recycle();
                    }
                }
            }
            // 包名安全锁：开源脚本共识——非汽水音乐前台不做任何坐标点击
            if (!Config.TARGET_PACKAGE.equals(lastPackage)) {
                if (state != S_LAUNCH && state != S_IDLE) {
                    AppLog.add("包名安全锁：当前非汽水音乐前台，暂停点击");
                    lastProgressAt = now;
                }
                return;
            }

            // 0) 开源脚本核心：以 Activity 变化判定广告页，进入即开始墙钟/NCC 等待
            boolean inAdFlow = isAdActivity() || isAdLoading();
            if (inAdFlow && state != S_AD && state != S_CLAIM) {
                enterAd(now, "检测到广告页 " + lastActivity);
                return;
            }
            if (!inAdFlow && (state == S_AD || state == S_CLAIM)
                    && now - lastActionAt > 3000) {
                // 已离开广告页：回到入口阶段，等待下一轮
                state = S_ENTRY;
                lastProgressAt = now;
                AppLog.add("已离开广告页，回到入口阶段");
            }

            // 1) 直播间误入：开源脚本用右上角退出 + 返回键兜底
            if (s.live != null && (state == S_AD || state == S_CLAIM)) {
                tapAutoRatio(0.92f, 0.065f, "退出直播间");
                state = S_ENTRY;
                lastProgressAt = now;
                return;
            }

            // 2) 挽留弹窗（退出确认）
            if (s.exit != null && (state == S_CLAIM || state == S_AD)) {
                if (now - lastActionAt > 600) {
                    clickNode(s.exit, "坚持退出");
                    lastActionAt = now;
                    state = S_ENTRY;
                    lastProgressAt = now;
                }
                return;
            }

            // 3) 开屏广告跳过：控件优先，启动后 1.5~2.5s 右上角盲点兜底
            if (s.skip != null && (state == S_LAUNCH || state == S_ENTRY)) {
                if (now - lastActionAt > 600) {
                    clickNode(s.skip, "跳过开屏广告");
                    lastActionAt = now;
                    lastProgressAt = now;
                }
                return;
            }
            long sinceLaunch = now - lastLaunchAt;
            if (state == S_LAUNCH && sinceLaunch >= 1500 && sinceLaunch <= 2500
                    && now - lastActionAt > 1200) {
                tapAutoRatio(0.88f, 0.058f, "开屏右上角跳过（盲点）");
                lastActionAt = now;
                return;
            }

            // 4) 广告等待 / 领取阶段
            if (state == S_AD || state == S_CLAIM) {
                if (!isAdActivity()) {
                    handleAdByClock(now, s);
                    return;
                }
                if (ScreenDetector.isReady()) {
                    doClaim(now, "NCC 实时识别「领取成功」");
                    return;
                }
                if (s.ready != null || s.countdownSec == 0) {
                    doClaim(now, s.ready != null ? "识别到「领取成功」" : "倒计时归零");
                    return;
                }
                if (s.reward != null && state == S_AD && elapsed(now) >= minWait()) {
                    clickNode(s.reward, "领取奖励");
                    state = S_CLAIM;
                    lastActionAt = now;
                    lastProgressAt = now;
                    return;
                }
                handleAdByClock(now, s);
                return;
            }

            // 5) 主界面 / 活动弹窗阶段
            if (adsDone >= maxAds()) {
                stopRun("已达到设定上限 " + maxAds() + " 支");
                return;
            }
            if (s.lossless != null && Config.getBoolean(this, Config.KEY_CLICK_LOSSLESS, false)) {
                if (now - lastActionAt > 700) {
                    clickNode(s.lossless, "看视频享明日无损音质");
                    enterAd(now, "无损音质入口");
                    return;
                }
            }
            if (s.reward != null && now - lastActionAt > 700) {
                clickNode(s.reward, "领取奖励入口");
                enterAd(now, "奖励入口");
                return;
            }
            // 状态确认：优先屏幕内可见的「免费听」按钮
            if (s.freeListen != null && now - lastActionAt > 700) {
                String label = textOf(s.freeListen);
                clickNode(s.freeListen, "免费听入口「" + label + "」");
                enterAd(now, label);
                return;
            }
            if (s.entry != null && now - lastActionAt > 700) {
                String label = textOf(s.entry);
                clickNode(s.entry, "入口「" + label + "」");
                enterAd(now, label);
                return;
            }
            if (isAdActivity()) {
                enterAd(now, "检测到广告页");
                return;
            }
            // 混合渲染的「看视频全天免费听」弹窗：点「去看视频」；未进广告则关闭抽屉再试
            if (isFreeListenDialog() && now - lastActionAt > 1800) {
                tapAutoRatio(Config.getFloat(this, Config.KEY_POPUP_X, Config.DEF_POPUP_X),
                        Config.getFloat(this, Config.KEY_POPUP_Y, Config.DEF_POPUP_Y),
                        "去看视频（弹窗兜底）");
                state = S_ENTRY;
                lastActionAt = now;
                lastProgressAt = now;
                popupTapCount++;
                if (popupTapCount >= 2) {
                    tapAutoRatio(0.93f, 0.604f, "关闭免费听抽屉");
                    popupTapCount = 0;
                }
                return;
            }
            // 连续 2 次找不到可见入口，使用开源脚本标定的固定坐标兜底
            if (now - lastProgressAt > 12000) {
                failStreak++;
                AppLog.add("未找到可见入口，固定坐标兜底 " + failStreak + "/3");
                tapAutoRatio(Config.getFloat(this, Config.KEY_FREE_X, Config.DEF_FREE_X),
                        Config.getFloat(this, Config.KEY_FREE_Y, Config.DEF_FREE_Y),
                        "免费听N天（固定坐标兜底）");
                enterAd(now, "固定坐标兜底");
                lastProgressAt = now;
                if (failStreak >= 3) stopRun("连续 3 次无法进入领取流程，请检查版本/坐标");
            }
        } finally {
            busy = false;
        }
    }

    private void handleAdByClock(long now, Scan s) {
        if (state != S_AD && state != S_CLAIM) return;
        long elapsed = elapsed(now);
        if (ScreenDetector.isReady()) {
            doClaim(now, "NCC 实时识别「领取成功」score="
                    + String.format(java.util.Locale.US, "%.3f", ScreenDetector.lastScore()));
            return;
        }
        if (s != null && s.ready != null) {
            doClaim(now, "识别到「领取成功」");
            return;
        }
        if (s != null && s.countdownSec == 0) {
            doClaim(now, "倒计时归零");
            return;
        }
        if (readyAt > 0 && now >= readyAt && elapsed >= minWait() * 1000L / 2) {
            doClaim(now, "倒计时节点预计就绪");
            return;
        }
        // 只在真正的激励视频页领取；AdActivity 是广告落地页，点中间会误开第三方应用
        if (!isAdActivity()) {
            if (now - lastLogAt > 5000) {
                lastLogAt = now;
                AppLog.add("广告加载页等待中 " + (elapsed / 1000) + "s（" + lastActivity + "）");
            }
            return;
        }
        // 开源项目真机实测单支广告 18~23 秒，墙钟到达即领取，50s 仅作兜底
        if (elapsed >= minWait() * 1000L) {
            doClaim(now, "墙钟到达 " + minWait() + "s（实测广告时长）");
            return;
        }
        if (elapsed >= timeoutSec() * 1000L) {
            doClaim(now, "等待 " + timeoutSec() + "s 兜底点击");
            return;
        }
        if (state == S_CLAIM && now - lastActionAt > 3500) {
            // 领取后仍在激励视频页：等下一支出现「领取成功」，不盲点屏幕中间以免误触广告内容
            if (isAdActivity() || isAdLoading()) {
                // 关键：连播不会重新走 enterAd，必须手动清除 claiming 并重置计时
                claiming = false;
                state = S_AD;
                adStartAt = now;
                readyAt = 0L;
                lastActionAt = now;
                AppLog.add("检测到连播广告，等待下一支领取成功");
            }
        } else if (now - lastLogAt > 5000) {
            lastLogAt = now;
            AppLog.add("广告等待中 " + (elapsed / 1000) + "s / 最短 " + minWait() + "s");
        }
    }

    private void enterAd(long now, String from) {
        ScreenDetector.reset();
        state = S_AD;
        adStartAt = now;
        readyAt = 0L;
        claiming = false;
        lastActionAt = now;
        lastProgressAt = now;
        AppLog.add("进入广告流程（" + from + "）");
        refreshFloat();
    }

    private void doClaim(long now, String reason) {
        if (claiming) return;
        claiming = true;
        lastActionAt = now;
        lastProgressAt = now;
        AppLog.add("尝试领取：" + reason + "（页面 " + lastActivity + "，已等 " + (elapsed(now) / 1000) + "s）");
        tapAutoRatio(Config.getFloat(this, Config.KEY_READY_X, Config.DEF_READY_X),
                Config.getFloat(this, Config.KEY_READY_Y, Config.DEF_READY_Y), "领取成功胶囊");

        final long interval = intervalMs();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!Config.getBoolean(QishuiAccessibilityService.this, Config.KEY_ENABLED, false)) return;
                if (!isAdActivity()) return;
                tapAutoRatio(Config.getFloat(QishuiAccessibilityService.this, Config.KEY_REWARD_X, Config.DEF_REWARD_X),
                        Config.getFloat(QishuiAccessibilityService.this, Config.KEY_REWARD_Y, Config.DEF_REWARD_Y),
                        "领取奖励");
            }
        }, interval);

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!Config.getBoolean(QishuiAccessibilityService.this, Config.KEY_ENABLED, false)) return;
                state = S_CLAIM;
                lastActionAt = System.currentTimeMillis();
                lastProgressAt = System.currentTimeMillis();
                adsDone++;
                AppLog.add("已执行领取动作，累计 " + adsDone + " / " + maxAds());
                refreshFloat();
                if (adsDone >= maxAds()) {
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (state == S_CLAIM || state == S_AD) {
                                stopRun("已达设定上限 " + maxAds() + " 支");
                            }
                        }
                    }, 2000);
                }
            }
        }, interval + 2200);
    }

    private void collect(AccessibilityNodeInfo node, Scan s, int depth) {
        if (node == null || depth > 28 || s.nodeCount > 320) return;
        s.nodeCount++;
        String text = textOf(node);
        if (text.length() > 0) {
            if (containsAny(text, KW_SKIP)) s.skip = pick(s.skip, node);
            if (containsAny(text, KW_READY)) s.ready = pick(s.ready, node);
            if (containsAny(text, KW_REWARD)) s.reward = pick(s.reward, node);
            if (containsAny(text, KW_ENTRY)) s.entry = pick(s.entry, node);
            // 开源脚本经验：只认屏幕内、高度足够的「免费听」，跳过屏幕外重复节点
            if (containsAny(text, new String[]{"免费听", "免费听VIP"})) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (r.top >= 0 && r.top < screenHeight() && r.bottom > 0
                        && r.bottom <= screenHeight() && r.height() >= 30) {
                    s.freeListen = pick(s.freeListen, node);
                }
            }
            if (containsAny(text, new String[]{"福利"})) s.welfare = pick(s.welfare, node);
            if (containsAny(text, new String[]{"领时长", "今日畅听"})) s.claimDuration = pick(s.claimDuration, node);
            if (containsAny(text, new String[]{"更多直播"})) s.live = pick(s.live, node);
            if (containsAny(text, KW_LOSSLESS)) s.lossless = pick(s.lossless, node);
            if (containsAny(text, KW_EXIT)) s.exit = pick(s.exit, node);
            Matcher m = COUNTDOWN.matcher(text);
            if (m.find()) {
                try {
                    int sec = Integer.parseInt(m.group(1));
                    s.countdownSec = sec;
                    if (state == S_AD && sec > 0) {
                        long eta = System.currentTimeMillis() + sec * 1000L + 400L;
                        if (readyAt == 0 || eta < readyAt) {
                            readyAt = eta;
                            AppLog.add("识别到倒计时：" + sec + " 秒后就绪");
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) collect(child, s, depth + 1);
        }
    }

    /** 优先挑短文本且可点击的节点（避免命中包含按钮文案的大容器） */
    private AccessibilityNodeInfo pick(AccessibilityNodeInfo old, AccessibilityNodeInfo candidate) {
        if (old == null) return candidate;
        if (candidate == null) return old;
        int oldLen = textOf(old).length();
        int newLen = textOf(candidate).length();
        if (candidate.isClickable() && !old.isClickable()) return candidate;
        if (old.isClickable() && !candidate.isClickable()) return old;
        return newLen < oldLen ? candidate : old;
    }

    private static String textOf(AccessibilityNodeInfo n) {
        if (n == null) return "";
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        return t == null ? "" : t.toString().trim();
    }

    private static boolean containsAny(String text, String[] keywords) {
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        for (String k : keywords) {
            if (lower.contains(k.toLowerCase(java.util.Locale.ROOT))) return true;
        }
        return false;
    }

    private boolean clickNode(AccessibilityNodeInfo node, String tag) {
        if (node == null) return false;
        AccessibilityNodeInfo cur = node;
        for (int i = 0; i < 6 && cur != null; i++) {
            if (cur.isClickable() && cur.isEnabled()) {
                boolean ok = cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (ok) {
                    AppLog.add("点击控件：" + tag);
                    return true;
                }
            }
            cur = cur.getParent();
        }
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (!r.isEmpty() && r.width() > 4 && r.height() > 4) {
            tapPixel(r.centerX(), r.centerY(), tag + "（坐标兜底）");
            return true;
        }
        AppLog.add("点击失败（不可点击）：" + tag);
        return false;
    }

    /** 自动点击：带包名安全锁，避免误触桌面或其他应用 */
    private void tapAutoRatio(float rx, float ry, String tag) {
        if (!Config.TARGET_PACKAGE.equals(lastPackage)) {
            AppLog.add("安全锁拦截：" + tag + "（非汽水音乐前台）");
            return;
        }
        tapRatio(rx, ry, tag);
    }

    private void tapRatio(float rx, float ry, String tag) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int x = (int) (dm.widthPixels * Config.clampRatio(rx));
        int y = (int) (dm.heightPixels * Config.clampRatio(ry));
        tapPixel(x, y, tag);
    }

    private void tapPixel(final int x, final int y, final String tag) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 60);
        GestureDescription desc = new GestureDescription.Builder().addStroke(stroke).build();
        boolean ok = dispatchGesture(desc, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                AppLog.add("手势点击 " + tag + " (" + x + "," + y + ")");
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                AppLog.add("手势点击被取消：" + tag);
            }
        }, null);
        if (!ok) {
            AppLog.add("手势派发失败：" + tag + "（请检查无障碍「允许模拟点击」）");
        }
    }

    private int screenHeight() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private boolean isAdActivity() {
        String a = lastActivity == null ? "" : lastActivity.toLowerCase(java.util.Locale.ROOT);
        // 只认激励视频广告页；com.luna.biz.ad.view.container.AdActivity 不是领奖页，不能算
        return a.contains("excitingvideo") || a.contains("rewardvideo");
    }

    /** 广告加载容器页（还不是可领取的激励视频页） */
    private boolean isAdLoading() {
        String a = lastActivity == null ? "" : lastActivity.toLowerCase(java.util.Locale.ROOT);
        return a.contains("ad.view.container") || a.contains("adactivity");
    }

    private boolean isFreeListenDialog() {
        String a = lastActivity == null ? "" : lastActivity.toLowerCase(java.util.Locale.ROOT);
        return a.contains("sheetdialog") || a.contains("commercial") || a.contains("hybrid")
                || a.contains("dialog");
    }

    private long elapsed(long now) {
        return adStartAt == 0 ? 0 : now - adStartAt;
    }

    private int minWait() {
        return Math.max(5, Config.getInt(this, Config.KEY_WAIT_SEC, 24));
    }

    private int timeoutSec() {
        int t = Config.getInt(this, Config.KEY_TIMEOUT_SEC, 50);
        return Math.max(minWait() + 3, t);
    }

    private int maxAds() {
        return Math.max(1, Config.getInt(this, Config.KEY_MAX_ADS, 20));
    }

    private long intervalMs() {
        return Math.max(200, Math.min(3000, Config.getInt(this, Config.KEY_INTERVAL_MS, 700)));
    }
}
