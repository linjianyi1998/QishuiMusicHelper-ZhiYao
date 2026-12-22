package com.zhiyao.qishuihelper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;

/**
 * MediaProjection 前台服务（API 34+ 要求截屏必须绑定 mediaProjection 前台服务）。
 * 负责将用户授权的屏幕画面交给 ScreenDetector 做 NCC 实时检测。
 * 署名：知遥（ZhiYao）
 */
public class CaptureService extends Service {

    public static final String ACTION_START = "com.zhiyao.qishuihelper.CAPTURE_START";
    public static final String ACTION_STOP = "com.zhiyao.qishuihelper.CAPTURE_STOP";

    private static MediaProjection pendingProjection;

    public static void submitProjection(Context context, int resultCode, Intent data) {
        MediaProjectionManager mpm = (MediaProjectionManager) context.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        pendingProjection = mpm != null ? mpm.getMediaProjection(resultCode, data) : null;
        if (pendingProjection != null) {
            Intent i = new Intent(context, CaptureService.class);
            i.setAction(ACTION_START);
            context.startForegroundService(i);
        }
    }

    public static void stopCapture(Context context) {
        Intent i = new Intent(context, CaptureService.class);
        i.setAction(ACTION_STOP);
        context.startService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            ScreenDetector.stop();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(1, buildNotification());
        MediaProjection mp = pendingProjection;
        pendingProjection = null;
        if (mp == null) {
            AppLog.add("实时检测：未取得截屏授权");
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        mp.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                ScreenDetector.stop();
                AppLog.add("实时检测：用户撤销了截屏授权");
                stopSelf();
            }
        }, null);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean ok = ScreenDetector.start(this, mp, dm.widthPixels, dm.heightPixels, dm.densityDpi);
        AppLog.add(ok ? "实时检测已开启（领取成功出现即点）"
                : "实时检测启动失败：" + ScreenDetector.statusText());
        return START_STICKY;
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        String channel = "zhiyao_capture";
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(channel, "汽水助手实时检测",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("用于实时识别「领取成功」胶囊，出现即点");
            nm.createNotificationChannel(ch);
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, channel);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("汽水音乐助手 · 知遥")
                .setContentText("实时检测「领取成功」中")
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        ScreenDetector.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
