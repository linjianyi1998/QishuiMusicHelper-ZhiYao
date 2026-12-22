package com.zhiyao.qishuihelper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;

import java.nio.ByteBuffer;

/**
 * 「领取成功 ✕」实时图像检测（署名：知遥）
 *
 * 参考开源项目 qishui-AutoJs6-assistant 的 NCC + 位移搜索思路：
 * 广告页为 SurfaceView 渲染、无障碍读不到文字，改为对右上角胶囊区域做
 * 归一化互相关匹配，出现「领取成功」后连续命中 2 次即通知状态机立即点击。
 *
 * 模板 tpl_claim.png 由本项目在真机 1080×2400 上自行裁剪，按屏幕比例缩放适配。
 */
public final class ScreenDetector {

    private static final float THRESH = 0.85f;
    private static final int NEED_HITS = 2;
    private static final int STEP = 4;

    // 模板与搜索带（1080×2400 真机标定，按宽高比例适配其他分辨率）
    private static final float TPL_X = 0.7407f;
    private static final float TPL_Y = 0.0467f;
    private static final float TPL_W = 0.2037f;
    private static final float TPL_H = 0.0250f;
    private static final float BAND_X0 = 0.7000f;
    private static final float BAND_Y0 = 0.0420f;
    private static final float BAND_X1 = 0.9700f;
    private static final float BAND_Y1 = 0.0760f;

    private static volatile boolean ready = false;
    private static volatile boolean running = false;
    private static volatile float lastScore = -1f;
    private static volatile String statusText = "未开启实时检测";
    private static volatile int hits = 0;

    private static int[] ptsX, ptsY;
    private static float[] ref;
    private static float refMean = 0f, refDa = 0f;

    private static MediaProjection projection;
    private static ImageReader reader;
    private static HandlerThread thread;
    private static Handler handler;
    private static VirtualDisplay virtualDisplay;

    private ScreenDetector() {}

    public static boolean isRunning() {
        return running;
    }

    public static boolean isReady() {
        return ready;
    }

    public static float lastScore() {
        return lastScore;
    }

    public static String statusText() {
        return statusText;
    }

    public static synchronized void reset() {
        ready = false;
        hits = 0;
        lastScore = -1f;
    }

    /** 载入模板并按当前屏幕分辨率缩放采样 */
    public static synchronized boolean loadTemplate(Context context) {
        try {
            Bitmap src = BitmapFactory.decodeResource(context.getResources(), R.raw.tpl_claim);
            if (src == null) return false;
            DisplayMetrics dm = context.getResources().getDisplayMetrics();
            int w = Math.max(32, Math.round(dm.widthPixels * TPL_W));
            int h = Math.max(16, Math.round(dm.heightPixels * TPL_H));
            Bitmap scaled = Bitmap.createScaledBitmap(src, w, h, true);
            int[] pixels = new int[w * h];
            scaled.getPixels(pixels, 0, w, 0, 0, w, h);
            int count = 0;
            for (int y = 0; y < h; y += STEP) {
                for (int x = 0; x < w; x += STEP) count++;
            }
            ptsX = new int[count];
            ptsY = new int[count];
            ref = new float[count];
            int k = 0;
            float sum = 0f;
            for (int y = 0; y < h; y += STEP) {
                for (int x = 0; x < w; x += STEP) {
                    int c = pixels[y * w + x];
                    float v = (((c >> 16) & 0xFF) + ((c >> 8) & 0xFF) + (c & 0xFF)) / 3f;
                    ptsX[k] = x;
                    ptsY[k] = y;
                    ref[k] = v;
                    sum += v;
                    k++;
                }
            }
            refMean = sum / count;
            float da = 0f;
            for (int i = 0; i < count; i++) {
                float d = ref[i] - refMean;
                da += d * d;
            }
            refDa = da;
            src.recycle();
            if (scaled != src) scaled.recycle();
            statusText = "模板已载入（" + w + "×" + h + "，采样 " + count + " 点）";
            return true;
        } catch (Throwable t) {
            statusText = "模板载入失败：" + t.getMessage();
            return false;
        }
    }

    /** 启动 MediaProjection 帧采集；由前台 CaptureService 调用 */
    public static synchronized boolean start(Context context, MediaProjection mp, int width, int height, int density) {
        stop();
        if (!loadTemplate(context)) return false;
        projection = mp;
        try {
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            thread = new HandlerThread("ZhiYaoScreenDetector");
            thread.start();
            handler = new Handler(thread.getLooper());
            reader.setOnImageAvailableListener(imageListener, handler);
            virtualDisplay = mp.createVirtualDisplay(
                    "ZhiYaoDetection", width, height, density, 0, reader.getSurface(), null, handler);
            running = true;
            statusText = "实时检测中";
            return true;
        } catch (Throwable t) {
            statusText = "启动检测失败：" + t.getMessage();
            stop();
            return false;
        }
    }

    public static synchronized void stop() {
        running = false;
        ready = false;
        hits = 0;
        try {
            if (virtualDisplay != null) virtualDisplay.release();
        } catch (Throwable ignored) {
        }
        virtualDisplay = null;
        try {
            if (reader != null) reader.close();
        } catch (Throwable ignored) {
        }
        reader = null;
        try {
            if (thread != null) thread.quitSafely();
        } catch (Throwable ignored) {
        }
        thread = null;
        handler = null;
        projection = null;
    }

    private static final ImageReader.OnImageAvailableListener imageListener =
            new ImageReader.OnImageAvailableListener() {
                @Override
                public void onImageAvailable(ImageReader r) {
                    Image image = null;
                    try {
                        image = r.acquireLatestImage();
                        if (image == null) return;
                        Image.Plane plane = image.getPlanes()[0];
                        ByteBuffer buf = plane.getBuffer();
                        float sc = score(buf, plane.getRowStride(), image.getWidth(), image.getHeight());
                        lastScore = sc;
                        if (sc >= THRESH) {
                            hits++;
                            if (hits >= NEED_HITS) {
                                ready = true;
                                statusText = "已检测到「领取成功」NCC=" + String.format(java.util.Locale.US, "%.3f", sc);
                            }
                        } else {
                            hits = 0;
                            ready = false;
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (image != null) image.close();
                    }
                }
            };

    /** 位移搜索归一化互相关，返回 [-1, 1] */
    private static float score(ByteBuffer buf, int stride, int screenW, int screenH) {
        if (ref == null || ref.length == 0 || stride <= 0) return -1f;
        int tx = Math.round(screenW * TPL_X);
        int ty = Math.round(screenH * TPL_Y);
        int bx0 = Math.round(screenW * BAND_X0);
        int by0 = Math.round(screenH * BAND_Y0);
        int bx1 = Math.round(screenW * BAND_X1);
        int by1 = Math.round(screenH * BAND_Y1);
        int bw = bx1 - bx0;
        int bh = by1 - by0;
        if (bw * bh > 300000) return -1f;
        int tw = Math.round(screenW * TPL_W);
        int th = Math.round(screenH * TPL_H);
        int dxMin = bx0 - tx, dxMax = bx1 - (tx + tw);
        int dyMin = by0 - ty, dyMax = by1 - (ty + th);
        if (dxMax < dxMin || dyMax < dyMin) return -1f;

        float[] band = new float[bw * bh];
        for (int y = 0; y < bh; y++) {
            int row = (by0 + y) * stride;
            for (int x = 0; x < bw; x++) {
                int p = row + (bx0 + x) * 4;
                if (p + 2 >= buf.limit()) return -1f;
                band[y * bw + x] = ((buf.get(p) & 0xFF) + (buf.get(p + 1) & 0xFF) + (buf.get(p + 2) & 0xFF)) / 3f;
            }
        }

        int n = ref.length;
        float best = -2f;
        for (int dy = dyMin; dy <= dyMax; dy++) {
            int oy = ty + dy - by0;
            for (int dx = dxMin; dx <= dxMax; dx++) {
                int ox = tx + dx - bx0;
                float sum = 0f;
                for (int k = 0; k < n; k++) {
                    sum += band[(oy + ptsY[k]) * bw + ox + ptsX[k]];
                }
                float m = sum / n;
                float num = 0f, db = 0f;
                for (int k = 0; k < n; k++) {
                    float v = band[(oy + ptsY[k]) * bw + ox + ptsX[k]] - m;
                    num += (ref[k] - refMean) * v;
                    db += v * v;
                }
                float sc = num / ((float) Math.sqrt(refDa * db) + 1e-9f);
                if (sc > best) best = sc;
            }
        }
        return best;
    }
}
