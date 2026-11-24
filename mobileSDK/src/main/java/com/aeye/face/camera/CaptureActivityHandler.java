/*
 * Copyright (C) 2008 ZXing authors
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

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Message;
import android.util.Log;

import com.aeye.android.data.AEFaceInfo;
import com.aeye.android.uitls.BitmapUtils;
import com.aeye.android.uitls.ImageUtils;
import com.aeye.android.uitls.VoicePlayer;
import com.aeye.face.AEFacePack;
import com.aeye.face.camera.AccShakeDetect.OnShakeListener;
import com.aeye.face.config.IDConstants;
import com.aeye.face.uitls.MBitmapUtil;
import com.aeye.face.uitls.MLog;
import com.aeye.face.uitls.PictureManagerUtils;
import com.aeye.face.view.RecognizeActivity;
import com.aeye.sdk.AEFaceAlive;
import com.aeye.sdk.AEFaceAliveListener;
import com.aeye.sdk.AEFaceUnhack;
import com.sdk.core.R;

import java.util.ArrayList;
import java.util.Random;

/**
 * This class handles all the messaging which comprises the state machine for
 * capture.<BR/>
 * 自动对焦、解码成功、解码不成功、网络超时
 */
public final class CaptureActivityHandler extends Handler implements AEFaceAliveListener {
    private static final String TAG = "CaptureActivityHandler";
    public static final int MSG_CAPTURE_SIDE = 200;
    private final double POSVALUE_DEFAULT = 1000;

    /**
     * 获取 人脸 和 眼睛成功的次数
     **/
    public int succeedNum = 0;
    /**
     * 成功检测活体次数
     */
    public int succeedAN = 0;
    private int poseIndex = 0;
    private int[] poseArray = null;
    private int[] poseTotal = null;
    private RecognizeActivity activity;
    private AEFaceInfo mBuffer;
    private AccShakeDetect shakeDet;
    private double compare = POSVALUE_DEFAULT;
    private int facing = 1;  // 1 正脸     0 非正脸
    private int mCurPos = 0;
    private boolean mSideSucc = true;
    private int cameraDirection = 0;
    /**
     * 处理繁重任务的线程
     **/
    private final DecodeThread decodeThread;
    private State state;

    private enum State {
        PREVIEW, PAUSE
    }

    private boolean poseChange = false;

    /**
     * 构造
     *
     * @param activity
     */
    public CaptureActivityHandler(RecognizeActivity activity) {
        this.activity = activity;
        shakeDet = new AccShakeDetect();
        shakeDet.registerSensor(activity, new OnShakeListener() {

            @Override
            public void onShake(boolean status) {
                if (decodeThread != null) {
                    Handler decodeHandler = decodeThread.getHandler();
                    if (decodeHandler != null) {
                        decodeHandler.sendMessage(
                                Message.obtain(decodeHandler, IDConstants.id_shake, status));
                    }
                }
            }

        });

        decodeThread = new DecodeThread(activity);
        decodeThread.start();

        mBuffer = new AEFaceInfo();
        AEFaceAlive.getInstance().AEYE_Alive_setAliveListenerVIS(this);
    }

    @Override
    public void handleMessage(Message message) {
        switch (message.what) {
            case IDConstants.id_auto_focus:
                if (state == State.PREVIEW) {
                    CameraManager.get(activity).requestAutoFocus(this,
                            IDConstants.id_auto_focus);
                }
                break;

            case IDConstants.id_success_side:
                Log.e(TAG, "id_success_side");
                mSideSucc = true;
            case IDConstants.id_decode_succeeded: {
                AEFaceInfo bitRect = (AEFaceInfo) message.obj;

                if (succeedNum < AEFacePack.getInstance().getPictureNumber()) {
                    Log.e(TAG, "add picture");
                    final int pos = succeedNum;
                    if (bitRect != null) {
                        // 按动作完成顺序入列，禁止共享 mBuffer 和多线程乱序编码。
                        PictureManagerUtils.getPictureManager().addOnePictureInfo(bitRect, pos);
                    }
                }
                succeedNum++;

                if (getCurSide() == IDConstants.SIDE_MAX &&
                        AEFacePack.getInstance().isModelAllSide() &&
                        AEFacePack.getInstance().isAliveOff()) {
                    break;
                }
                if (bitRect != null && bitRect.isAlive) {
//				if (succeedNum >= AEFacePack.getInstance()
//						.getPictureNumber()) {
                    // 返回数据
                    activity.finishActivityBySuccessful();// onrecog
//				}
                }
                break;
            }

            case IDConstants.id_decode_failed:
                // We're decoding as fast as possible, so when one decode fails,
                // start another.
                // resetData();
                if (state == State.PREVIEW) {
                    Handler decodeHandler = decodeThread.getHandler();
                    if (decodeHandler != null) {
                        CameraManager.get(activity).requestPreviewFrame(decodeHandler,
                                IDConstants.id_decode);
                    }
                }
                break;

            case IDConstants.id_fail_finish:
                MLog.d(TAG, "id_fail_finish");
                activity.showPoseStepFailedBriefly();
                activity.finishActivityByFail();
                break;

            case IDConstants.id_draw_faceRect:
                Rect rect = (Rect) message.obj;
                int width = message.arg1;
                int height = message.arg2;
                activity.showFaceRect(rect, width, height,
                        (cameraDirection == 180) ? false : true);
                Log.e(TAG, "id_draw_faceRect");
                // TODO: 2022/7/7  
            case IDConstants.id_mask:

                boolean hasMask = (boolean) message.obj;
                Log.e(TAG, "id_mask " + hasMask);
                activity.showFaceMaskHint(hasMask);
                break;
            case IDConstants.id_no_mask:
                activity.showFaceMaskHint(false);
                break;
            case IDConstants.id_single_alive:
                MLog.d(TAG, "id_single_alive");
                AEFaceInfo info = (AEFaceInfo) message.obj;
                MBitmapUtil.getFullFaceImageWithAlive(info);
                if (!imageCheck(info.faceBitmap)) {
//					PictureManagerUtils.getPictureManager().setPassTypePose(false);
                    Message message2 = Message.obtain(activity.getHandler(),
                            IDConstants.id_fail_finish, info);
                    message2.sendToTarget();
                } else {
                    if (succeedNum < 2) {
                        addAliveImage(info);
                        PictureManagerUtils.getPictureManager().addOnePictureInfo(
                                info, succeedNum);
                        succeedNum++;
                    } else {
                        activity.finishActivityBySuccessful();
                    }
                    Log.e(TAG, "get alive data");
                }
                break;
        }
    }

    public void resetData() {
        removeCallbacksAndMessages(null);
        // getHandler 有界等待，异常时可能为 null，需判空防 NPE
        Handler decodeHandler = decodeThread.getHandler();
        if (decodeHandler != null) {
            decodeHandler.removeCallbacksAndMessages(null);
        }

        activity.resetData();
        state = State.PAUSE;
        succeedNum = 0;
        mSideSucc = true;
        compare = POSVALUE_DEFAULT;
        facing = 1;
        poseChange = false;
        poseIndex = 0;
        poseArray = null;
        cameraDirection = activity.getOrientation();

        PictureManagerUtils.getPictureManager().resetPictureManager();
        if (decodeHandler != null) {
            decodeHandler.sendEmptyMessage(DecodeHandler.MSG_RESET);
        }
    }

    public void startPreview() {
        resetData();
        CameraManager.get(activity).startPreview();
    }

    /**
     * 退出预览、退出decodehandler的looper
     */
    public void quitSynchronously() {
        CameraManager.get(activity).stopPreview();
        Handler decodeHandler = decodeThread.getHandler();
        if (decodeHandler != null) {
            Message.obtain(decodeHandler, IDConstants.id_quit).sendToTarget();
        }
        decodeThread.end();

        // Be absolutely sure we don't send any queued up messages
        removeMessages(IDConstants.id_decode_succeeded);
        removeMessages(IDConstants.id_decode_failed);

        activity = null;
        mBuffer = null;
        AEFaceAlive.getInstance().AEYE_Alive_setAliveListenerVIS(null);
        shakeDet.unregisterSensor();
    }

    /**
     * 重新预览时请求自动焦点和预览帧
     */
    public void restartPreviewAndDecode() {
        restartPreviewAndDecode(true);
    }

    /**
     * @param resetPose true：重算动作序列并把当前动作置为「正视」；
     *                  false：只重开预览/解码，保留当前动作（后台返回续做）
     */
    public void restartPreviewAndDecode(boolean resetPose) {
        state = State.PREVIEW;
        Handler decodeHandler = decodeThread.getHandler();
        if (decodeHandler != null) {
            CameraManager.get(activity).requestPreviewFrame(decodeHandler,
                    IDConstants.id_decode);
        }
        CameraManager.get(activity).requestAutoFocus(this,
                IDConstants.id_auto_focus);
        activity.setDecodeStatus(true);
        if (!resetPose) {
            return;
        }
        poseTotal = AEFacePack.getInstance().getAlivePose();
        if (poseTotal == null || poseTotal.length == 0) {
            poseTotal = new int[]{
                    AEFaceAlive.POSE_FACE_SHAKE,
                    AEFaceAlive.POSE_FACE_UP,
                    AEFaceAlive.POSE_FACE_DOWN,
                    AEFaceAlive.POSE_MOUTH_OPEN,
                    AEFaceAlive.POSE_EYE_BLINK
            };
        }
        if (!AEFacePack.getInstance().isAliveOff()) {
            int motion = AEFacePack.getInstance().getAliveMotions();
            poseArray = computePoseArray(motion);
            mCurPos = 0;//poseArray[0];//
            if (poseArray != null && poseArray.length > 0) {
                AEFaceAlive.getInstance().AEYE_Alive_setAliveParamVIS(
                        poseArray.length, AEFacePack.getInstance().getAliveLevel());
            }
        } else if (AEFacePack.getInstance().isModelAllSide()) {
            poseIndex = IDConstants.SIDE_MIN;
        }
    }

    public boolean startOneSide() {
        if (mSideSucc) {
            Handler decodeHandler = decodeThread.getHandler();
            if (decodeHandler != null) {
                decodeHandler.sendEmptyMessageDelayed(
                        IDConstants.id_request_side, 800);
            }
            mSideSucc = false;
            return true;
        } else {
            return false;
        }
    }

    public int getCurSide() {
        return poseIndex;
    }

    public int getNextSide() {
        return ++poseIndex;
    }

    public void cancelDecodeTask() {
        removeCallbacksAndMessages(null);
        if (decodeThread != null) {
            Handler handler = decodeThread.getHandler();
            if (handler != null) {
                activity.setDecodeStatus(false);
                handler.removeCallbacksAndMessages(null);
            }
        }
    }

    public void pauseDecode() {
        state = State.PAUSE;
    }

    public void resumeDecode() {
        state = State.PREVIEW;
        Handler decodeHandler = decodeThread.getHandler();
        if (decodeHandler != null) {
            CameraManager.get(activity).requestPreviewFrame(decodeHandler,
                    IDConstants.id_decode);
        }
    }

    /** 固定动作池：按 {@link AEFaceParam#AliveMotion} 数组顺序依次执行；否则在池内随机。 */
    private int[] computePoseArray(int action) {
        if (AEFacePack.getInstance().isFixMotion()) {
            return computeFixedSequenceArray(action);
        }
        return computeRandomArray(action);
    }

    private int[] computeFixedSequenceArray(int action) {
        poseIndex = 0;
        int[] ret = new int[action];
        if (poseTotal == null || poseTotal.length == 0) {
            return ret;
        }
        for (int i = 0; i < action; i++) {
            ret[i] = poseTotal[i % poseTotal.length];
        }
        return ret;
    }

    private int[] computeRandomArray(int action) {
        poseIndex = 0;
        int[] ret = new int[action];
        int first = AEFacePack.getInstance().getAliveFirstMotion();
        first = (first == 1) ? 2 : first; // 摇头
        int item = 0;
        Random rand = new Random();
        if (first >= 2 && first <= 6) {
            ret[0] = first;
            item = 1;
        }

        ArrayList<Integer> list = new ArrayList<Integer>();

        for (int i = 0; i < poseTotal.length; i++) { //总共5个动作
            if (first != poseTotal[i]) {
                list.add(poseTotal[i]);
            }
        }

        for (; item < action; item++) {
            if (list.isEmpty() && action > item) {
                for (int i = 0; i < poseTotal.length; i++) {
                    if (item == 0 || ret[item - 1] != poseTotal[i]) {
                        list.add(poseTotal[i]);
                    }
                }
            }
            if (list.isEmpty()) {
                break;
            }
            int index = rand.nextInt(list.size());
            ret[item] = list.get(index);
            list.remove(index);
        }
        return ret;
    }

    public int getCurPos() {
        return mCurPos;
    }

    public int updateToNextPose() {
        if (poseArray == null || poseArray.length == 0 || poseIndex >= poseArray.length) {
            return getCurPos();
        }
        mCurPos = poseArray[poseIndex++];
        return getCurPos();
    }

    public void flashDisplay(final boolean voicePlay, final boolean anim) {
        if (mCurPos >= AEFaceAlive.POSE_MIN && mCurPos <= AEFaceAlive.POSE_EYE_BLINK) {
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    PictureManagerUtils.getPictureManager().setCurrentPose(mCurPos);
                    activity.showAlivePose(mCurPos, voicePlay, anim);
                }
            });
        }
    }

    public boolean isInPoseChange() {
        return poseChange;
    }

    public void displayPoseChange(final boolean delay) {
        poseChange = true;
        pauseDecode();
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!AEFacePack.getInstance().isUseGlobalTime()) {
                    activity.restartTimer(AEFacePack.getInstance().getMotionTime());
                }
                PictureManagerUtils.getPictureManager().setCurrentPose(mCurPos);
                activity.showAlivePose(mCurPos, true, false);
                poseChange = false;
                resumeDecode();
            }
        });
    }


    boolean isSideFaceing() {
        return facing == 1 ? false : true;
    }

    private Bitmap cutAliveImage(Rect rect, Bitmap image) {
        int rectWidth = rect.width();
        int rectHeight = rect.height();
        int rectCenterX = rect.centerX();
        int rectCenterY = rect.centerY();

        int imageWidth = image.getWidth();
        int imageHeight = image.getHeight();

        int min;

        int minLeft = rectCenterX > rectWidth ? rectWidth : rectCenterX;
        min = minLeft;
        int minRight = (imageWidth - rectCenterX) > rectWidth ? rectWidth : (imageWidth - rectCenterX);
        min = min > minRight ? minRight : min;
        int minTop = rectCenterY > rectHeight ? rectHeight : rectCenterY;
        min = min > minTop ? minTop : min;
        int minBottom = (imageHeight - rectCenterY) > rectHeight ? rectHeight : (imageHeight - rectCenterY);
        min = min > minBottom ? minBottom : min;

        Rect resizeRect = new Rect(rectCenterX - min, rectCenterY - min, rectCenterX + min, rectCenterY + min);
        Bitmap cutBmp = Bitmap.createBitmap(image, resizeRect.left, resizeRect.top,
                resizeRect.width(), resizeRect.height());
        return Bitmap.createScaledBitmap(cutBmp, 240, 240, true);
    }

    private Bitmap cutFaceImageWithAlive(AEFaceInfo face) {
        Bitmap bitmap = BitmapUtils.rawByteArray2RGBABitmap2(face.imgByteA,
                face.imgWidth, face.imgHeight, face.direction);
        boolean[] bSuccess = new boolean[1];

        Rect rect = ImageUtils.resize(face.imgRect, bitmap.getWidth(),
                bitmap.getHeight(), bSuccess);

        Bitmap cutBitmap = Bitmap.createBitmap(bitmap, rect.left, rect.top,
                rect.width(), rect.height());

        face.faceRect = ImageUtils.getFaceRect(face.imgRect, rect);
        face.faceBitmap = ImageUtils.enlarge(cutBitmap);

        return cutAliveImage(face.imgRect, bitmap);
    }

    public void addAliveImage(AEFaceInfo info) {
//        PictureManagerUtils.getPictureManager().addAliveImage(
//                cutFaceImageWithAlive(info));

        PictureManagerUtils.getPictureManager().addAliveImage(
                MBitmapUtil.getFull640(info));
    }

    private AEFaceInfo infoFilter(int pose, double rate, AEFaceInfo info) {
        if ((Math.abs(rate) < compare)) {
            compare = rate;
            mBuffer.imgByteA = null;
            mBuffer.imgByteA = info.imgByteA.clone();
            mBuffer.imgRect = info.imgRect;
            mBuffer.imgWidth = info.imgWidth;
            mBuffer.imgHeight = info.imgHeight;
            mBuffer.direction = info.direction;
        }
        //不做正脸检测
        facing = 1;

        return mBuffer;
    }

    @Override
    public int onAlivePose(int pose, double poseValue, Object reserve) {
//		if (success) {
        int next = updateToNextPose();
        if(poseValue !=0 && activity.isVoiceOpen()){
            new VoicePlayer(activity).playVoice( R.raw.ding);
        }
//			if (poseIndex < 1) {
//				if (!AEFacePack.getInstance().isFaceAppearStartMode()) {
//					flashDisplay(true, false);
//				}
//			} else {
        displayPoseChange(pose != AEFaceAlive.POSE_MOUTH_OPEN);
        // 下一个动作的 10s 由 displayPoseChange 内 restartTimer 负责，这里不要 stopTimer，
        // 否则主线程上「重启」和「隐藏」打架，用户看到的第一下会变成 9s
//			}

//		}
        if (reserve != null) {
            if (!AEFacePack.getInstance().isCaptureStraight()) {
                poseValue = 0;
            }
            AEFaceInfo info = infoFilter(pose, poseValue, (AEFaceInfo) reserve);
            info.isAlive = false;
            //info.cutFaceImage();
            Log.e(TAG,"add pic poseIndex : "+poseIndex);
            if (poseIndex > 1) {
                // 每个动作都使用当前动作帧，避免继续复用第一个动作的 faceBitmap。
                Bitmap currentFullBitmap = MBitmapUtil.getFull640(info);
                PictureManagerUtils.getPictureManager().addAliveImage(currentFullBitmap);
                info.faceBitmap = currentFullBitmap;
            } else {
//                info.cutFaceImage();
                MBitmapUtil.getFullFaceImageWithAlive(info);
                MLog.d(TAG, "onAlivePose");
                if (!imageCheck(info.faceBitmap)) {
//					PictureManagerUtils.getPictureManager().setPassTypePose(false);
                    Message message = Message.obtain(activity.getHandler(),
                            IDConstants.id_fail_finish, info);
                    message.sendToTarget();
                    return next;
                }
            }
            Message message = Message.obtain(activity.getHandler(),
                    IDConstants.id_decode_succeeded, info.clone());
            message.sendToTarget();
            compare = POSVALUE_DEFAULT;
        }
        Log.d("ZDX", "111111onAlivePose POSE : " + pose/* + "  SUCCESS : " + success*/);
        return next;
    }


    private boolean imageCheck(Bitmap image) {
        long time = System.currentTimeMillis();
        float score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(image);
        Log.e("TAG","1111 unhack alive : "+(System.currentTimeMillis() - time));
        MLog.d(TAG, "imageCheck score=" + score);
        return score >= 0.46;
    }

    @Override
    public void onAliveFrame(int pose, double poseValue, Object reserve) {
        // TODO Auto-generated method stub
//		Log.d("ZDX", "pose : " + pose + "  value : " + poseValue);
        if (AEFacePack.getInstance().isCaptureStraight()) {
            infoFilter(pose, poseValue, (AEFaceInfo) reserve);
        }
    }

    @Override
    public int onAliveFinish(int reason, Object reserve) {
        MLog.d(TAG, "onAliveFinish reason : " + reason);
        AEFaceInfo info = mBuffer;
        if (reserve != null) {
            // 最后一个动作从 onAliveFinish 返回，必须更新为本次动作帧。
            info = infoFilter(0, 0, (AEFaceInfo) reserve);
        }
        if (reason == 1 /*|| compare == POSVALUE_DEFAULT && null == AEFaceDetect.getInstance().
				AEYE_FaceDetect(info.faceArr, info.width, info.height)*/) {
            activity.showPoseStepFailedBriefly();
            activity.finishActivityByFail();
        } else if (reason == 0) {
            if(activity.isVoiceOpen()) {
                new VoicePlayer(activity).playVoice(R.raw.ding);
            }
            Bitmap currentFullBitmap = MBitmapUtil.getFull640(info);
            PictureManagerUtils.getPictureManager().addAliveImage(currentFullBitmap);
            info.faceBitmap = currentFullBitmap;
            info.isAlive = true;
            Message message = Message.obtain(activity.getHandler(),
                    IDConstants.id_decode_succeeded, info.clone());
            message.sendToTarget();
        }
        return 0;
    }
}