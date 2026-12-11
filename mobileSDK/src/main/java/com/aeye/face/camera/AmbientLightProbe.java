package com.aeye.face.camera;

import android.util.Log;

import java.util.Arrays;

/**
 * 整帧环境光预判：对 Y 平面抽样做直方图，用「中位数 + 暗像素占比」判断环境是否过暗。
 *
 * 黑暗环境下手机屏幕是画面中最亮的光源，会把框内人脸照亮，
 * 此时按「人脸区域」判亮度的质量接口恒返回正常（甚至判过亮），提示不出「光线过暗」。
 * 人脸只占整帧一小部分，背景像元不受屏幕补光影响，能真实反映环境光，
 * 用于黑暗环境提前提示「光线过暗」并豁免遮挡/正脸判定。
 */
public class AmbientLightProbe {

    private static final String TAG = "AmbientLight";
    /** Y 平面每 N 字节取一个抽样像元 */
    private static final int SAMPLE_STEP = 8;
    /** Y 不超过该值视为暗像素 */
    private static final int DARK_PIXEL_LEVEL = 60;
    /** 中位数低于该值视为暗环境候选（收紧后避免正常室内光被误判，导致遮挡判定被整体关闭） */
    private static final int DARK_MEDIAN = 60;
    /** 暗像素占比不低于该值才确认暗环境，避免深色背景误报 */
    private static final float DARK_RATIO_LIMIT = 0.6f;
    /** 单帧中位数低于该值：画面过暗（含炫彩黑屏闪光帧），遮挡/姿态判定不可信 */
    private static final int FRAME_DARK_MEDIAN = 60;
    /** 单帧中位数高于该值：画面过亮（含炫彩白屏闪光帧），遮挡判定不可信 */
    private static final int FRAME_BRIGHT_MEDIAN = 175;
    /** 连续多少帧判暗才确认；黑暗环境下尽快出提示，故只做 2 帧防抖 */
    private static final int CONFIRM_FRAMES = 2;
    /** 确认暗光后，连续多少帧正常才解除，避免临界抖动导致提示闪烁 */
    private static final int RELEASE_FRAMES = 8;
    /** 采样日志间隔帧数，便于真机调整阈值 */
    private static final int LOG_INTERVAL_FRAMES = 30;

    private final int[] mHist = new int[256];
    private int mDarkFrames;
    private int mOkFrames;
    private boolean mDark;
    private int mLastMedian;
    private float mLastDarkRatio;
    private int mFrameCount;
    private boolean mHasSample;

    /**
     * 喂入一帧整帧灰度（Y 平面），更新暗光状态。
     *
     * @return 当前是否处于已确认的暗光状态
     */
    public boolean feed(byte[] gray) {
        return feed(gray, true);
    }

    /**
     * @param updateState 是否用本帧更新「环境暗」状态。炫彩闪光期间屏幕亮度不断变化，
     *                    不能用于环境光判定，但仍需统计单帧亮度，用于豁免黑白闪光帧的
     *                    遮挡/姿态判定
     */
    public boolean feed(byte[] gray, boolean updateState) {
        if (gray == null || gray.length < 512) {
            return mDark;
        }
        Arrays.fill(mHist, 0);
        int total = 0;
        int darkCount = 0;
        for (int i = 0; i < gray.length; i += SAMPLE_STEP) {
            int y = gray[i] & 0xFF;
            mHist[y]++;
            if (y <= DARK_PIXEL_LEVEL) {
                darkCount++;
            }
            total++;
        }
        int median = 0;
        int acc = 0;
        for (int v = 0; v < 256; v++) {
            acc += mHist[v];
            if (acc * 2 >= total) {
                median = v;
                break;
            }
        }
        float darkRatio = total > 0 ? (float) darkCount / total : 0f;
        boolean frameDark = median < DARK_MEDIAN && darkRatio >= DARK_RATIO_LIMIT;
        mLastMedian = median;
        mLastDarkRatio = darkRatio;
        mHasSample = true;
        if ((mFrameCount++ % LOG_INTERVAL_FRAMES) == 0) {
            Log.d(TAG, "median=" + median + " darkRatio=" + darkRatio
                    + " dark=" + mDark + " frameDark=" + frameDark
                    + " stateUpdate=" + updateState);
        }
        if (!updateState) {
            return mDark;
        }
        if (frameDark) {
            mDarkFrames++;
            mOkFrames = 0;
            if (!mDark && mDarkFrames >= CONFIRM_FRAMES) {
                mDark = true;
            }
        } else {
            mOkFrames++;
            mDarkFrames = 0;
            if (mDark && mOkFrames >= RELEASE_FRAMES) {
                mDark = false;
            }
        }
        return mDark;
    }

    /** 是否已确认处于暗光状态（供遮挡/正脸判定豁免使用）。 */
    public boolean isDark() {
        return mDark;
    }

    /**
     * 当前帧亮度过暗或过亮（含炫彩黑白闪光帧）：遮挡分值与姿态角不可信。
     * 用于闪光期间逐帧豁免「请勿遮挡面部」「请正对屏幕」误报。
     */
    public boolean isFrameUnreliable() {
        return mHasSample
                && (mLastMedian < FRAME_DARK_MEDIAN || mLastMedian > FRAME_BRIGHT_MEDIAN);
    }

    public int getLastMedian() {
        return mLastMedian;
    }

    public float getLastDarkRatio() {
        return mLastDarkRatio;
    }

    public void reset() {
        mDarkFrames = 0;
        mOkFrames = 0;
        mDark = false;
        mLastMedian = 0;
        mLastDarkRatio = 0f;
        mFrameCount = 0;
        mHasSample = false;
    }
}
