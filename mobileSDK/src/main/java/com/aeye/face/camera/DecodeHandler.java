/*
 * Copyright (C) 2010 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.aeye.face.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;

//import com.aeye.aeyelib.AEyeAlive;
//import com.aeye.aeyelib.RGBUtil;
import com.aeye.android.config.ConfigData;
import com.aeye.android.data.AEFaceInfo;
import com.aeye.android.libutils.ComplexUtil;
import com.aeye.android.uitls.BitmapUtils;
import com.aeye.face.AEFacePack;
import com.aeye.face.camera.PreviewFrameCache;
import com.aeye.face.config.FaceSdkHostParamBuilder;
import com.aeye.face.config.IDConstants;
import com.aeye.face.uitls.MBitmapUtil;
import com.aeye.face.view.RecognizeActivity;
import com.aeye.sdk.AEFaceAlive;
import com.aeye.sdk.AEFaceDetect;
import com.aeye.sdk.AEFaceQuality;

import java.io.File;

/**
 * 解码、停止<BR/>
 */
public class DecodeHandler extends Handler {
    private String TAG = DecodeHandler.class.getSimpleName();
    public static final int MSG_RESET = 100;
    public static final int MSG_DECODE = 111;
    public static final int MSG_QUIT = 122;
    public static final int MSG_SIDE = 133;

    public static final int FACE_MAX = 5;
    /**
     * 记录 摄像头的方向
     **/
    private SharedPreferences sp;
    /**
     *
     **/
    private final RecognizeActivity activity;
    /**
     * 检测 次数
     **/
    private int loseCount = 0;
    private int faceCount = 0;
    private int aliveCount = 1;
    private int captureNum = 0;
    private boolean isFisrt = true;
    private boolean requestSide = false;
    //	private static boolean delayAlive = false;
//	private int[] location = new int[36 * FACE_MAX];
    private boolean changeOri = true;
    private boolean shakeStatus = false;

    private boolean cfgShowRect = false;
    private int CfgLoseFace = 2;
    private int CfgPicNum = 1;
    private int CfgCapFace = 2;
    private int CfgAliveLevel = FaceSdkHostParamBuilder.DEFAULT_ALIVE_LEVEL;
    private int CfgMotionPicNum = 1;

    AEFaceInfo faceInfo = new AEFaceInfo();

    private int skipFrame = 5;

    //	int[] envCount = new int[]{0,0,0,0,0};
    private int envPreFrm;
    private int envCount;
    int ENV_COUNT_MAX = 4;
    private int envLast = AEFaceQuality.QUALITY_OK;
    private boolean mFaceFarSticky = false;
    private int mFarFlipCount = 0;
    private static final int FAR_ENTER_FRAMES = 4;
    private static final int FAR_LEAVE_FRAMES = 3;
    private static final int FRONT_HINT_ENTER_FRAMES = 3;
    private static final int FRONT_HINT_LEAVE_FRAMES = 5;
    private static final int HEAD_HINT_ENTER_FRAMES = 3;
    private static final int SHAKE_HINT_ENTER_FRAMES = 3;
    private static final float FRONT_AXIS_LIMIT = 15.0f;
    private static final float HEAD_OTHER_AXIS_LIMIT = 15.0f;
    private int mFrontFrames = 0;
    private int mHeadNotFrontFrames = 0;
    private boolean mFrontHintRequested = false;
    private int mLastAliveActionIndex = -1;
    private static final long ACTION_FRONT_CHECK_DELAY_MS = 500L;
    private long mFrontCheckDelayUntil = 0L;
    /** 每个动作先执行一次算法，后续帧才进行正脸检查。 */
    private int mDetectActionIndex = -1;
    private boolean mActionDetectStarted = false;
    private static final int MASK_ENTER_FRAMES = 5;
    private static final int MASK_LEAVE_FRAMES = 5;
    /** -1 未上报，0 无遮挡，1 有遮挡 */
    private int lastMaskState = -1;
    private int maskHitFrames = 0;
    private int maskClearFrames = 0;

    /**
     * 构造
     */
    public DecodeHandler(RecognizeActivity activity) {
        this.activity = activity;
        sp = activity.getSharedPreferences(ConfigData.SP_CAMERA_INFO,
                Context.MODE_PRIVATE);
        faceInfo.cameraId = sp.getInt(ConfigData.SP_CAMERA_DIRECTION, 0);
        faceInfo.direction = activity.getOrientation();
        changeOri = (faceInfo.direction + 360) % 180 == 0 ? false : true;
        resetData();
    }

    private void resetData() {
        loseCount = 0;
        faceCount = 0;
        aliveCount = 1;
        captureNum = 0;
//		delayAlive = false;
        requestSide = false;
        faceInfo.isAlive = false;
        shakeStatus = false;
        isFisrt = true;

        envLast = AEFaceQuality.QUALITY_OK;
        envCount = 0;
        mFaceFarSticky = false;
        mFarFlipCount = 0;
        mLastAliveActionIndex = -1;
        mDetectActionIndex = -1;
        mActionDetectStarted = false;
        lastMaskState = -1;
        maskHitFrames = 0;
        maskClearFrames = 0;
        activity.showFaceMaskHint(false);
        clearFrontFaceHint();
        skipFrame = 5;

        CfgLoseFace = AEFacePack.getInstance().getLoseFaceNum();
        CfgPicNum = AEFacePack.getInstance().getPictureNumber();
        CfgCapFace = AEFacePack.getInstance().getCaptureFace();
        CfgAliveLevel = AEFacePack.getInstance().getAliveLevel();
        cfgShowRect = AEFacePack.getInstance().isShowFaceRect();
        CfgMotionPicNum = AEFacePack.getInstance().getMotionPicNum();

//		captured = 0;
//		captured1 = 0;
    }

    @Override
    public void handleMessage(Message message) {
        switch (message.what) {
            case IDConstants.id_decode:
                decode((byte[]) message.obj, message.arg1, message.arg2);
                break;

            case MSG_RESET:
                resetData();
                break;

            case IDConstants.id_request_side:
                requestSide = true;
                break;

            case IDConstants.id_shake:
                shakeStatus = (Boolean) message.obj;
                Log.d("ZDX", "SHAKE : " + shakeStatus);
                break;

            case IDConstants.id_quit:
                Looper.myLooper().quit();
                break;
        }
    }

    //	static int captured = 0;
//	static int captured1 = 0;
    private void decode(byte[] data, int width, int height) {
//		Log.d("TIME", "decode  begin  "+System.currentTimeMillis());
        if (faceInfo.isAlive || !activity.getDecodeStatus()) {
            return;
        }
        faceInfo.imgByteA = data.clone();
        faceInfo.imgWidth = width;
        faceInfo.imgHeight = height;
        PreviewFrameCache.update(data, width, height, faceInfo.direction);
        // TODO: 2022/8/19
//        if (changeOri) {
//            faceInfo.width = (width > 960 || height > 960) ? (height + 1) / 2
//                    : height;
//            faceInfo.height = (width > 960 || height > 960) ? (width + 1) / 2
//                    : width;
//        } else {
//            faceInfo.width = (width > 960 || height > 960) ? (width + 1) / 2
//                    : width;
//            faceInfo.height = (width > 960 || height > 960) ? (height + 1) / 2
//                    : height;
//        }
        if (changeOri) {
            faceInfo.width = height;
            faceInfo.height = width;
        } else {
            faceInfo.width = width;
            faceInfo.height = height;
        }
//        faceInfo.grayByteA = BitmapUtils.rawByteArray2Y(faceInfo.imgByteA, width, height,
//                faceInfo.direction);
//
//        faceInfo.faceArr = cvtSpace(faceInfo.imgByteA, faceInfo.imgWidth,
//                faceInfo.imgHeight, faceInfo.direction);
        // TODO: 2022/8/19
        faceInfo.grayByteA = MBitmapUtil.rawByteArray2Y(faceInfo.imgByteA, width, height,
                faceInfo.direction);

        faceInfo.faceArr = MBitmapUtil.cvtSpace(faceInfo.imgByteA, faceInfo.imgWidth,
                faceInfo.imgHeight, faceInfo.direction);
        if (isFisrt) {
            if (--skipFrame <= 0) {
//				activity.showHint("aeye_camera_notice", Color.WHITE);
                if (!AEFacePack.getInstance().isAliveOff()) {
                    int motion = AEFacePack.getInstance().getAliveMotions();
                    AEFaceAlive.getInstance().AEYE_Alive_setAliveParamVIS(motion, CfgAliveLevel);
                }
                isFisrt = false;
            }
        } else {
            long time = System.currentTimeMillis();
            Rect[] rect = AEFaceDetect.getInstance().AEYE_FaceDetect(faceInfo.faceArr,
                    faceInfo.width, faceInfo.height);
            Log.i("TIME", "Detect cost " + (System.currentTimeMillis() - time));
            if (rect != null) {
                faceInfo.faceNumber = rect.length;
                if(faceInfo.faceNumber==1) {
                    activity.notifyMultiFace(false);

                    int faceWidth = rect[0].width();
//                    boolean faceFar = (faceWidth < 340);
                    boolean faceFar = false;
                    faceInfo.imgRect = rect[0];
                    // 遮挡检测先于质量和动作判断，遮挡帧不得继续活体或采集
                    if (AEFacePack.getInstance().isAliveMask()) {
                        boolean hasFaceMask = updateMaskState(checkFace(rect[0]));
                        if (hasFaceMask) {
                            faceCount = 0;
                            aliveCount = 1;
                            checkAgain();
                            return;
                        }
                    }
                    if (cfgShowRect) {
                        activity.getHandler().sendMessage(activity.getHandler().
                                obtainMessage(IDConstants.id_draw_faceRect, faceInfo.width, faceInfo.height, rect[0]));
                    }

                    int quality = AEFaceQuality.QUALITY_OK;
                    boolean qualityOff = AEFacePack.getInstance().isQualityOff();
//                    qualityOff = false;
                    if (!qualityOff) {
                        time = System.currentTimeMillis();
                        quality = AEFaceQuality.getInstance().AEYE_FaceQuality(
                                faceInfo.grayByteA, faceInfo.width, faceInfo.height, rect[0]);
                        Log.e(TAG, "  quality=" + quality);
                        if (quality == AEFaceQuality.QUALITY_OK
                                || quality == AEFaceQuality.QUALITY_FAR
                                || quality == AEFaceQuality.QUALITY_NEAR) {

                            quality = facePosition(rect[0], faceInfo.width, faceInfo.height);
                            if (quality == AEFaceQuality.QUALITY_OK || quality == RecognizeActivity.QUALITY_SIDE) {
                                if (faceFar && quality == AEFaceQuality.QUALITY_OK) {
                                    quality = AEFaceQuality.QUALITY_FAR;
                                }
                            } else {
                                Log.e(TAG, "facePosition quality=" + quality);
                            }
                        } else if (quality == AEFaceQuality.QUALITY_DARK
                                || quality == AEFaceQuality.QUALITY_BRIGHT) {
                            // 出框/过远时人脸偏暗是常态，不当成环境光问题
                            int pos = facePosition(rect[0], faceInfo.width, faceInfo.height);
                            if (pos == RecognizeActivity.QUALITY_OUT
                                    || pos == AEFaceQuality.QUALITY_FAR) {
                                quality = pos;
                            }
                        }
                        Log.i("TIME", "Quality cost " + (System.currentTimeMillis() - time)+" quality result : "+quality);
                    }
                    if (quality == RecognizeActivity.QUALITY_OUT
                            || quality == AEFaceQuality.QUALITY_FAR
                            || quality == AEFaceQuality.QUALITY_NEAR) {
                        clearFrontFaceHint();
                    }
                    if (!activity.getHandler().isInPoseChange()
                            && quality != AEFaceQuality.QUALITY_DARK
                            && quality != AEFaceQuality.QUALITY_BRIGHT) {
                        activity.showQualityHint(quality, true);
                    }

                    if (quality == AEFaceQuality.QUALITY_DARK
                            || quality == AEFaceQuality.QUALITY_BRIGHT) {
                        activity.notifyLightAbnormal(quality);
                    } else {
                        activity.notifyLightNormal();
                    if (quality == AEFaceQuality.QUALITY_OK || quality == RecognizeActivity.QUALITY_SIDE) {
                        loseCount = 0;
                        activity.showFaceOut(true);
                        faceCount++;
                        if (!AEFacePack.getInstance().isAliveOff()) { // 活体优先
                            {
                                if (!activity.getHandler().isInPoseChange() && !shakeStatus) {
                                    if (aliveCount < CfgMotionPicNum) {
                                        activity.getHandler().addAliveImage(faceInfo);
                                        aliveCount++;
                                    } else {
                                        if (AEFacePack.getInstance().isAlivePose()) {
                                            int actionIndex = activity.getHandler().getCurSide();
                                            if (mDetectActionIndex != actionIndex) {
                                                mDetectActionIndex = actionIndex;
                                                mActionDetectStarted = false;
                                                clearFrontFaceHint();
                                            }
                                            // 首帧用于启动动作，不在动作开始前要求正脸。
                                            if (mActionDetectStarted && !checkFrontFace(rect[0])) {
                                                activity.notifyLightNormal();
                                                activity.showFaceOut(true);
                                                faceCount = 0;
                                                checkAgain();
                                                return;
                                            }
                                            long ret = AEFaceAlive.getInstance().AEYE_Alive_DetectVIS(
                                                    faceInfo.faceArr,
                                                    faceInfo.width,
                                                    faceInfo.height,
                                                    faceInfo.imgRect,
                                                    faceInfo);
                                            mActionDetectStarted = true;
                                            Log.i("TIME", "Alive cost " + (System.currentTimeMillis() - time));
                                            Log.e(TAG, "AEYE_AliveDetect : " + ret);
                                        } else {
                                            Log.e(TAG, "other alive check ");
                                            faceInfo.cutFaceImage();
                                            Message message2 = Message.obtain(activity.getHandler(),
                                                    IDConstants.id_single_alive, faceInfo);
                                            message2.sendToTarget();
                                        }

                                    }
                                } else {
                                    aliveCount = 1;
                                    Log.e(TAG, "aliveCount rest");
                                }
                            }
                        } else if (AEFacePack.getInstance().isModelAllSide()) { //多角度
//						Log.d("ZDX", "faceCount: " + faceCount + "  requestSide: " + requestSide );
                            if (requestSide) {
                                if (faceCount >= CfgCapFace) {
                                    faceInfo.cutFaceImage();
                                    Message message = Message.obtain(activity.getHandler(),
                                            IDConstants.id_success_side, faceInfo);
                                    message.sendToTarget();

                                    captureNum++;
                                    faceCount = 0;
                                    requestSide = false;
                                }
                            }
                        } else {  //普通采集
                            if (captureNum < CfgPicNum) {
                                if (faceCount >= CfgCapFace) {
                                    if (captureNum == CfgPicNum - 1) {
                                        faceInfo.isAlive = true;
                                    } else {
                                        faceInfo.isAlive = false;
                                    }
                                    Log.e(TAG, "aliveCount add pic ");
                                    if (activity.isSilentAliveMode()) {
                                        // 静默活体与动作活体一致，提交完整预览帧，不再裁剪并缩放到 240x240。
                                        MBitmapUtil.getFullFaceImageWithAlive(faceInfo);
                                    } else {
                                        faceInfo.cutFaceImage();
                                    }
                                    Message message = Message.obtain(activity.getHandler(),
                                            IDConstants.id_decode_succeeded, faceInfo);
                                    message.sendToTarget();

                                    captureNum++;
                                    faceCount = 0;
                                }
                            }
                        }
                    } else {
                        clearFrontFaceHint();
                        if (faceFar && quality == AEFaceQuality.QUALITY_OK) {
                            quality = AEFaceQuality.QUALITY_FAR;
                        }
                        Log.w(TAG, "AEYE_QualityDetect : " + quality);
                        if (quality == AEFaceQuality.QUALITY_FAR) {
                            elseProcess(faceInfo, true, AEFaceQuality.QUALITY_FAR);
                        } else
                            elseProcess(faceInfo, true, -1);
                    }
                    }
                }else {
                    //有多个人脸：连续 20s 仍多人再失败，期间提示调整
                    updateMaskState(false);
                    clearFrontFaceHint();
                    activity.notifyLightNormal();
                    activity.notifyMultiFace(true);
                }
            } else { // 如果没找到 人脸 的 具体位置 就继续寻找
                updateMaskState(false);
                clearFrontFaceHint();
                activity.notifyLightNormal();
                activity.notifyMultiFace(false);
                elseProcess(faceInfo, false,-1);
            }
        }
        checkAgain();
//		Log.d("TIME", "decode  end  "+System.currentTimeMillis());
    }

    volatile int count;

    /** 动作过程中检查：放行当前头部动作方向，仅对无关方向的持续明显偏转提示。 */
    private boolean checkFrontFace(Rect rect) {
        int curPose = activity.getHandler().getCurPos();
        int actionIndex = activity.getHandler().getCurSide();
        if (actionIndex != mLastAliveActionIndex) {
            mLastAliveActionIndex = actionIndex;
            mFrontCheckDelayUntil = System.currentTimeMillis() + ACTION_FRONT_CHECK_DELAY_MS;
            clearFrontFaceHint();
        }
        if (System.currentTimeMillis() < mFrontCheckDelayUntil) {
            return true;
        }
        boolean headPose = curPose == AEFaceAlive.POSE_FACE_SHAKE
                || curPose == AEFaceAlive.POSE_FACE_UP
                || curPose == AEFaceAlive.POSE_FACE_DOWN;
        float[] pose = AEFaceAlive.getInstance().AEYE_Alive_GetFacePose(
                faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
        if (pose == null) {
            clearFrontFaceHint();
            return true;
        }
        boolean frontal;
        if (headPose) {
            // 目标动作方向不参与判断；非动作方向直接按当前角度判断，避免起始姿态影响触发和恢复。
            float otherAxisAngle = curPose == AEFaceAlive.POSE_FACE_SHAKE
                    ? Math.abs(pose[2]) : Math.abs(pose[1]);
            frontal = otherAxisAngle < HEAD_OTHER_AXIS_LIMIT;
        } else {
            frontal = Math.abs(pose[0]) < FRONT_AXIS_LIMIT
                    && Math.abs(pose[1]) < FRONT_AXIS_LIMIT
                    && Math.abs(pose[2]) < FRONT_AXIS_LIMIT;
        }
        boolean showHint;
        if (!frontal) {
            mFrontFrames = 0;
            if (mFrontHintRequested) {
                // 已显示期间保持状态，不能因重新累计进入帧数而立即恢复动作文案。
                showHint = true;
            } else {
                int enterFrames = headPose
                        ? (curPose == AEFaceAlive.POSE_FACE_SHAKE
                        ? SHAKE_HINT_ENTER_FRAMES : HEAD_HINT_ENTER_FRAMES)
                        : FRONT_HINT_ENTER_FRAMES;
                mHeadNotFrontFrames = Math.min(mHeadNotFrontFrames + 1, enterFrames);
                showHint = mHeadNotFrontFrames >= enterFrames;
            }
        } else if (mFrontHintRequested && ++mFrontFrames < FRONT_HINT_LEAVE_FRAMES) {
            mHeadNotFrontFrames = 0;
            showHint = true;
        } else {
            mFrontFrames = 0;
            mHeadNotFrontFrames = 0;
            showHint = false;
        }
        if (showHint != mFrontHintRequested) {
            Log.e(TAG, "checkFrontFace roll=" + pose[0] + ", yaw=" + pose[1]
                    + ", pitch=" + pose[2] + ", frontal=" + frontal
                    + ", showHint=" + showHint);
        }
        mFrontHintRequested = showHint;
        activity.showFrontFaceHint(showHint);
        return !showHint;
    }

    private void clearFrontFaceHint() {
        mFrontFrames = 0;
        mHeadNotFrontFrames = 0;
        if (mFrontHintRequested) {
            mFrontHintRequested = false;
            activity.showFrontFaceHint(false);
        }
    }

    private boolean checkFace(Rect rect) {
        if (rect == null || faceInfo.faceArr == null) {
            Log.e(TAG, "checkFace skipped: rect or image is null");
            return false;
        }
        try {
            float[] quality = AEFaceAlive.getInstance().AEYE_Alive_Quality(
                    faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
            if (quality == null) {
                Log.e(TAG, "checkFace skipped: alive quality is null");
                return false;
            }
            float mask = AEFaceAlive.getInstance().AEYE_Alive_Quality_Mask(quality);
            int curPose = activity.getHandler().getCurPos();
            boolean actionStage = curPose >= AEFaceAlive.POSE_MIN
                    && curPose <= AEFaceAlive.POSE_EYE_BLINK;
            float threshold = actionStage ? AEFaceAlive.ACTION_FACE_MASK_THRESHOLD : AEFaceAlive.FACE_MASK_THRESHOLD;
            boolean hasMask = mask > threshold;
            Log.e(TAG, "checkFace mask=" + mask + ", threshold=" + threshold
                    + ", actionStage=" + actionStage + ", hasMask=" + hasMask);
            return hasMask;
        } catch (Exception e) {
            Log.e(TAG, "checkFace error: " + e.getMessage());
            return false;
        }
    }

    /** 连续多帧确认后才切换遮挡状态，避免阈值附近抖动导致提示闪烁。 */
    private boolean updateMaskState(boolean detected) {
        if (detected) {
            maskClearFrames = 0;
            maskHitFrames = Math.min(maskHitFrames + 1, MASK_ENTER_FRAMES);
            if (lastMaskState != 1 && maskHitFrames >= MASK_ENTER_FRAMES) {
                sendMaskState(true);
            }
        } else {
            maskHitFrames = 0;
            maskClearFrames = Math.min(maskClearFrames + 1, MASK_LEAVE_FRAMES);
            if (lastMaskState == 1 && maskClearFrames >= MASK_LEAVE_FRAMES) {
                sendMaskState(false);
            } else if (lastMaskState == -1) {
                lastMaskState = 0;
            }
        }
        return lastMaskState == 1;
    }

    private void sendMaskState(boolean hasMask) {
        int state = hasMask ? 1 : 0;
        if (lastMaskState == state) {
            return;
        }
        lastMaskState = state;
        Message.obtain(activity.getHandler(), IDConstants.id_mask, hasMask).sendToTarget();
    }

    private void elseProcess(AEFaceInfo faceInfo, boolean haveFace,int quality) {
        faceCount = 0;
        faceInfo.imgRect = null;
        if (cfgShowRect) {
            activity.getHandler().sendMessage(activity.getHandler().
                    obtainMessage(IDConstants.id_draw_faceRect, faceInfo.width, faceInfo.height, null));
        }
        if (haveFace) {
            if(quality == AEFaceQuality.QUALITY_FAR){
                activity.notifyMultiFace(false);
                activity.showFaceTooFar();
            }else if(quality ==-2){
                activity.notifyMultiFace(true);
            }else {
                activity.notifyMultiFace(false);
                activity.notifyOutOfFrameHint("aeye_quality_out");
                activity.showFaceOut(false);
            }
        } else if ((loseCount++) == CfgLoseFace && activity.getDecodeStatus()
                && (!AEFacePack.getInstance().isAliveOff() || activity.isSilentAliveMode())) {
            activity.notifyMultiFace(false);
            activity.notifyOutOfFrameHint("aeye_quality_out");
            activity.showNoFace();
        }
    }

    private int[] cvtSpace(byte[] data, int width, int height,
                           int direction) {
        int imageSize = -1;

        int frameSize = width * height;
        int[] rgba = null;

        if (width > 960 || height > 960) {
            rgba = new int[frameSize / 4];
            imageSize = 1;
        } else {
            rgba = new int[frameSize];
            imageSize = 0;
        }

        ComplexUtil.getInstance().YUVToBitmapR(data, rgba, width, height,
                imageSize, direction);
        return rgba;
    }

    boolean envDelay(int quality) {
        if (quality != envPreFrm) {
            envCount = 0;
            envPreFrm = quality;
        }

        if (++envCount >= ENV_COUNT_MAX) {
            envCount = ENV_COUNT_MAX;
            return true;
        }
        return false;
    }

    /**
     * 人脸位置判断
     *
     * @param rect
     * @param width
     * @param height
     * @return
     */
    private int facePosition(Rect rect, int width, int height) {

        int limitXrigntdiff = 32;
        int xChushu = 20;
        int nearFaceWidth = 200;
        if(AEFacePack.getInstance().ismRoiCenterSwitch()){
            //增加人脸区域为中间位置检测
            limitXrigntdiff = 24;
            xChushu = 10;
        }
        if(AEFacePack.getInstance().isLand()){
              limitXrigntdiff = 32;
              xChushu = 20;
            nearFaceWidth=140;
        }
        Log.e(TAG, "facePosition  limitXrigntdiff=" + limitXrigntdiff
                + ",xChushu=" + xChushu
                + ",left=" + rect.left
                + ",right=" + rect.right
                + ",rectW=" + rect.width()
                + ",rectH=" + rect.height()
                + ",width=" + width
                + ",height=" + height);
        ENV_COUNT_MAX = 4;
        int result = envLast;
        Rect face = new Rect(rect);
        float minX = width / xChushu;
        float maxX = width - minX;
        float minY = height / 8;
        float maxY = height - minY;

        int min = (height > width) ? width : height;
        float rate = (float) min / (float) rect.width();


		/*if (rate > 2.5) {
			if (envDelay(AEFaceQuality.QUALITY_FAR)) {
				result[0] = AEFaceQuality.QUALITY_FAR;
				envLast = AEFaceQuality.QUALITY_FAR;
			} else {
				result[0] = envLast;
			}
			return true;
		} else if (rate < 1.6) {
			if (envDelay(AEFaceQuality.QUALITY_NEAR)) {
				result = AEFaceQuality.QUALITY_NEAR;
				envLast = AEFaceQuality.QUALITY_NEAR;
			}
		} else */
        float topLimit = face.top - minY;
        float leftLimit = face.left - minX;
        float rightLimit = face.right - maxX;
        float bottomLimit = face.bottom - maxY;
        Log.e(TAG, "facePosition0 topLimit=" + topLimit
                + ",leftLimit=" + leftLimit
                + ",rightLimit=" + rightLimit
                + ",bottomLimit=" + bottomLimit
                + ",rate=" + rate
        );

        int limitXDiff = -limitXrigntdiff;
        if (leftLimit < limitXDiff || rightLimit >= limitXrigntdiff ||
                topLimit < limitXDiff || bottomLimit >= limitXrigntdiff || rate < 1.1) {
            Log.e(TAG, "facePosition1 minX=" + minX
                    + ",maxX=" + maxX
                    + ",minY=" + minY
                    + ",maxY=" + maxY
                    + ",rate=" + rate
            );
            Log.e(TAG, "facePosition  face out" + face
                    + "," + (leftLimit < -20 ? "minX=" + minX : "")
                    + "," + (rightLimit >= 20 ? "maxX=" + maxX : "")
                    + "," + (topLimit < -20 ? "minY=" + minY : "")
                    + "," + (bottomLimit >= 20 ? "maxY=" + maxY : "")
                    + "," + (rate < 1.1 ? "rate=" + rate : "")
            );
            if (activity.getHandler().getCurPos() == AEFaceAlive.POSE_MOUTH_OPEN ||
                    face.top < (minY / 2) || face.bottom > maxY + (minY / 2) || rate < 1.1) {
                ENV_COUNT_MAX = 2;
                Log.e(TAG, "mouth ");
            } else {
                ENV_COUNT_MAX = 6;
            }
            if (envDelay(RecognizeActivity.QUALITY_OUT)) {
                result = RecognizeActivity.QUALITY_OUT;
                envLast = RecognizeActivity.QUALITY_OUT;
            }
        } else {
            if (activity.getHandler().isSideFaceing()) {
                if (envDelay(RecognizeActivity.QUALITY_SIDE)) {
                    result = RecognizeActivity.QUALITY_SIDE;
                    envLast = RecognizeActivity.QUALITY_SIDE;
                }
            } else {
                if (envDelay(AEFaceQuality.QUALITY_OK)) {
                    result = AEFaceQuality.QUALITY_OK;
                    envLast = AEFaceQuality.QUALITY_OK;
                }
            }
        }
        // 框内过小才「请靠近一点」。出框立刻清过远，靠近后较快退出过远，避免文案钉死。
        boolean wasFar = mFaceFarSticky;
        int farEnter = nearFaceWidth;
        int farLeave = nearFaceWidth + 25;
        boolean tooSmall = rect.width() < (wasFar ? farLeave : farEnter);
        boolean outNow = leftLimit < limitXDiff || rightLimit >= limitXrigntdiff
                || topLimit < limitXDiff || bottomLimit >= limitXrigntdiff || rate < 1.1;
        if (outNow || result == RecognizeActivity.QUALITY_OUT) {
            mFaceFarSticky = false;
            mFarFlipCount = 0;
        } else {
            boolean wantFar = tooSmall && result != RecognizeActivity.QUALITY_OUT;
            if (wantFar == mFaceFarSticky) {
                mFarFlipCount = 0;
            } else {
                mFarFlipCount++;
                int need = wantFar ? FAR_ENTER_FRAMES : FAR_LEAVE_FRAMES;
                if (mFarFlipCount >= need) {
                    mFaceFarSticky = wantFar;
                    mFarFlipCount = 0;
                }
            }
        }
        if (mFaceFarSticky && !outNow && result != RecognizeActivity.QUALITY_OUT) {
            result = AEFaceQuality.QUALITY_FAR;
            envLast = AEFaceQuality.QUALITY_FAR;
        } else if (outNow && result == AEFaceQuality.QUALITY_FAR) {
            // 已出框时不要继续报过远，否则「请靠近一点」会钉死
            result = RecognizeActivity.QUALITY_OUT;
            envLast = RecognizeActivity.QUALITY_OUT;
        } else if (!tooSmall && result == AEFaceQuality.QUALITY_FAR) {
            // 已靠近时立刻退出过远，不要等 envLast 从 FAR 刷到 OK
            result = AEFaceQuality.QUALITY_OK;
            envLast = AEFaceQuality.QUALITY_OK;
        }
        return result;
    }
//    private int facePosition(Rect rect, int width, int height) {
//        ENV_COUNT_MAX = 3;
//        int result = envLast;
//        Rect face = new Rect(rect);
//        face.top = rect.top - rect.height() / 6;
//        float minX = width / 20;
//        float maxX = width - minX;
//        float minY = height / 5;
//        float maxY = height - minY;
//
//        int min = (height > width) ? width : height;
//        float rate = (float) min / (float) rect.width();
//		/*if (rate > 2.5) {
//			if (envDelay(AEFaceQuality.QUALITY_FAR)) {
//				result[0] = AEFaceQuality.QUALITY_FAR;
//				envLast = AEFaceQuality.QUALITY_FAR;
//			} else {
//				result[0] = envLast;
//			}
//			return true;
//		} else if (rate < 1.6) {
//			if (envDelay(AEFaceQuality.QUALITY_NEAR)) {
//				result = AEFaceQuality.QUALITY_NEAR;
//				envLast = AEFaceQuality.QUALITY_NEAR;
//			}
//		} else */
//        if (face.left < minX || face.right > maxX ||
//                face.top < minY || face.bottom > maxY || rate < 1.1) {
//            if (activity.getHandler().getCurPos() == AEFaceAlive.POSE_MOUTH_OPEN ||
//                    face.top < (minY / 2) || face.bottom > maxY + (minY / 2) || rate < 1.1) {
//                ENV_COUNT_MAX = 1;
//            } else {
//                ENV_COUNT_MAX = 5;
//            }
//            if (envDelay(RecognizeActivity.QUALITY_OUT)) {
//                result = RecognizeActivity.QUALITY_OUT;
//                envLast = RecognizeActivity.QUALITY_OUT;
//            }
//        } else {
//            if (activity.getHandler().isSideFaceing()) {
//                if (envDelay(RecognizeActivity.QUALITY_SIDE)) {
//                    result = RecognizeActivity.QUALITY_SIDE;
//                    envLast = RecognizeActivity.QUALITY_SIDE;
//                }
//            } else {
//                if (envDelay(AEFaceQuality.QUALITY_OK)) {
//                    result = AEFaceQuality.QUALITY_OK;
//                    envLast = AEFaceQuality.QUALITY_OK;
//                }
//            }
//        }
//        return result;
//    }
//	private void startDelay(long time) {
//		delayAlive = true;
//		if (activity.getHandler().getCurSide() > 1) {
//			activity.showPoseSuccessMsg(true);
//		}
//		postDelayed(new Runnable() {
//			
//			@Override
//			public void run() {
//				delayAlive = false;
//				if (activity.getHandler().getCurSide() > 1) {
//					activity.showPoseSuccessMsg(false);
//				}
//			}
//		}, time);
//	}

    private void checkAgain() {
        Log.e(TAG, "checkAgain");
        Message message = Message.obtain(activity.getHandler(),
                IDConstants.id_decode_failed);
        message.sendToTarget();
    }
}
