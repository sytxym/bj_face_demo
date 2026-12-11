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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;

import com.aeye.aeyelib.AEyeLightAlive;
import com.aeye.aeyelib.RGBUtil;
import com.aeye.android.config.ConfigData;
import com.aeye.android.data.AEFaceInfo;
import com.aeye.android.libutils.ComplexUtil;
import com.aeye.android.uitls.BitmapUtils;
import com.aeye.face.config.FaceSdkHostParamBuilder;
import com.aeye.face.AEFacePack;
import com.aeye.face.AEFaceParam;
import com.aeye.face.config.IDConstants;
import com.aeye.face.lightView.DecodeData;
import com.aeye.face.lightView.LightCacheBean;
import com.aeye.face.view.RecognizeActivity;
import com.aeye.face.uitls.FLogUtil;
import com.aeye.face.uitls.MBitmapUtil;
import com.aeye.face.uitls.PictureManagerUtilsLight;
import com.aeye.face.uitls.LightCaptureRecorder;
import com.aeye.sdk.AEFaceAlive;
import com.aeye.sdk.AEFaceDetect;
import com.aeye.sdk.AEFaceQuality;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 解码、停止<BR/>
 *
 */
public class DecodeHandlerLight extends Handler {
	private static final String TAG = DecodeHandlerLight.class.getSimpleName();

	public static final int MSG_RESET = 100;
	public static final int MSG_DECODE = 111;
	public static final int MSG_QUIT = 122;
	public static final int MSG_SIDE = 133;
	/** 仅重置炫彩色序跟踪，保留解码循环与动作活体结果 */
	public static final int MSG_RESET_COLOR = 144;

	public static final int FACE_MAX = 5;
	/** 记录 摄像头的方向 **/
	private SharedPreferences sp;
	/**  **/
	private final RecognizeActivity activity;
	/** 检测 次数 **/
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
	/** 椭圆滞回：上一帧是否在框内，避免边界来回跳 */
	private boolean mLastInGuideOval = false;
	/** 最近一次入框判定中：中心在椭圆内 / 四边在椭圆内，用于区分「过近」和「未对齐」 */
	private boolean mLastCenterInside = false;
	private boolean mLastEdgesInside = false;
	private boolean mLastFaceFar = false;
	private int mFarFlipCount = 0;
	/** 人脸过近滞回：中心在框内但四边超出（脸太大/贴太近） */
	private boolean mLastFaceNear = false;
	private int mNearFlipCount = 0;
	/** 入框/出框切换后的稳定期：期间不判遮挡、不判过近，避免入框出框再入框时闪一次错误提示 */
	private boolean mPrevInGuideOval = false;
	private long mOvalEnteredAt = 0L;
	/** 过近判定调试日志节流计数（临时，用于采集真实脸宽阈值） */
	private int mNearDbgTick = 0;
	/** 每种闪光色是否已留档整帧照片（每轮采集最多 5 张） */
	private final boolean[] mColorFrameSaved = new boolean[5];
	private long mOvalLeftAt = 0L;
	private static final long OVAL_SETTLE_MS = 1200L;
	/** 过近提示的进入/退出滞回帧数（退出更迟钝，防距离临界来回跳） */
	private static final int NEAR_ENTER_FRAMES = 5;
	private static final int NEAR_LEAVE_FRAMES = 20;
	/** 刚入框后的短暂稳定期：期间不判过近；离框不受限，保证靠近时能及时提示「请离远一点」 */
	private static final long NEAR_SETTLE_MS = 300L;
	/** 过近尺寸双阈值：进入需 rate<1.10（脸宽约占短边 91%，接近占满）；退出需 rate>1.25 */
	private static final float NEAR_ENTER_RATE = 1.10f;
	private static final float NEAR_LEAVE_RATE = 1.25f;
	/** 遮挡判定跳过阈值：脸宽超过画面短边约 74% 时，近距离强闪光会让 mask 分值虚高，
	 *  此时不判遮挡，避免「靠近」被误报成「请勿遮挡面部」。比过近提示阈值更宽松，先一步生效。 */
	private static final float MASK_SKIP_NEAR_RATE = 1.35f;
	private static final int FAR_ENTER_FRAMES = 5;
	private static final int FAR_LEAVE_FRAMES = 3;
	private static final int FRONT_HINT_ENTER_FRAMES = 5;
	private static final int FRONT_HINT_LEAVE_FRAMES = 5;
	private static final int HEAD_HINT_ENTER_FRAMES = 5;
	private static final int SHAKE_HINT_ENTER_FRAMES = 5;
	private static final float FRONT_AXIS_LIMIT = 15.0f;
	/** 正脸提示恢复阈值：小于进入阈值，避免姿态角在 15°附近抖动时与动作提示来回切换。 */
	private static final float FRONT_HINT_LEAVE_AXIS_LIMIT = 12.0f;
	private static final float HEAD_OTHER_AXIS_LIMIT = 15.0f;
	/** 遮挡判断专用正脸角度阈值：任一轴 >= 该角度即跳过遮挡，避免低头/抬头/摇头动作导致 mask 误报。 */
	private static final float MASK_FRONT_AXIS_LIMIT = 20.0f;
	private int mFrontFrames = 0;
	private int mHeadNotFrontFrames = 0;
	private boolean mFrontHintRequested = false;
	private int mLastAliveActionIndex = -1;
	private static final long ACTION_FRONT_CHECK_DELAY_MS = 500L;
	private static final float MOTION_FRONT_BLUR_LIMIT = 5.0f;
	private static final float MOTION_FRONT_EYE_OPEN_MIN = 0.5f;
	private static final int MOTION_FRONT_STABLE_FRAMES = 3;
	private long mFrontCheckDelayUntil = 0L;
	private int mDetectActionIndex = -1;
	private boolean mActionDetectStarted = false;
	/** 正脸/闪光阶段：连续 2 帧命中才锁存，过滤单帧分值尖峰造成的误报。 */
	private static final int MASK_ENTER_FRAMES = 3;
	/** 动作阶段：摇头/抬头会产生单帧 mask 尖峰（最高约 0.85），须连续多帧命中才锁存，避免误报。 */
	private static final int ACTION_MASK_ENTER_FRAMES = 6;
	/** 遮挡锁存后须连续 MASK_LEAVE_FRAMES 帧无遮挡才解锁；过大会让提示长时间不消失，过小会在遮挡与出框提示间来回跳。 */
	private static final int MASK_LEAVE_FRAMES = 3;
	/** 遮挡判定中检测器丢脸属于未知状态；持续无人脸超过该时长才退出遮挡提示。 */
	private static final long MASK_NO_FACE_EXIT_MS = 500L;
	/** 遮眼兜底：正常睁眼约 0.22~0.28，遮眼/闭眼趋近 0，取 0.12 作分界。 */
	private static final float EYE_OPEN_MIN = 0.12F;
	private int lastMaskState = -1;
	/** 当前帧是否处于动作阶段，用于区分锁存进入门槛。 */
	private boolean mLastActionStage = false;
	/** 连续命中帧计数，动作阶段须达到 ACTION_MASK_ENTER_FRAMES 才锁存。 */
	private int maskHitFrames = 0;
	/** 遮挡锁存：一旦锁定即拦截，避免分值抖到低值时放行提交。 */
	private boolean maskLatched = false;
	private int maskLatchedClearFrames = 0;
	private long mMaskNoFaceSince = 0L;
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
	private int currentColorIndex=-1;
	/**
	 * 记录每次闪光第一帧、 整体最后一帧的人脸位置 闪光过程中不再检测人脸，防止某些手机人脸检测耗时
	 */
	private Rect[]  takeRect;

	private Bitmap bitmapFull;

	private int currentColorCount = 0;
	private int lastColor = -1;
	private int bestPos = 0;
	private ArrayList<LightCacheBean> cacheBeanArrayList = new ArrayList<>();

//	private ArrayList<float[]> pointArrayList = new ArrayList<>();
	int[] qua = new int[]{0};
	int mInsertframId = -1;
	boolean isMotionAliveSuc = false;
	private boolean mMotionFrontCaptured = false;
	private int mMotionFrontStableFrames = 0;
	/** 最近一个清晰、睁眼的正脸候选，首动作提前完成时用于补齐 facePic1。 */
	private AEFaceInfo mMotionFrontCandidate;
	/** 上一有效动作阶段帧，避免首动作与正脸回退到同一帧。 */
	private AEFaceInfo mMotionLightPreviousFrame;
	/** 颜色图片按采集顺序编码，避免多线程竞争图片数组。 */
	private final ExecutorService mPictureExecutor = Executors.newSingleThreadExecutor();
	/** 整帧环境光预判：黑暗环境屏幕补光下按人脸判亮度失效的兜底 */
	private final AmbientLightProbe mAmbientProbe = new AmbientLightProbe();

	/** 构造 */
	public DecodeHandlerLight(RecognizeActivity activity) {
		this.activity = activity;
		sp = activity.getSharedPreferences(ConfigData.SP_CAMERA_INFO,
				Context.MODE_PRIVATE);
		faceInfo.cameraId = sp.getInt(ConfigData.SP_CAMERA_DIRECTION, 0);
		faceInfo.direction = activity.getOrientation();
		changeOri = (faceInfo.direction + 360) % 180 == 0 ? false: true;
		resetData();
	}

	private void resetData() {
		takeRect = null;
		loseCount = 0;
		faceCount = 0;
		aliveCount = 1;
		captureNum = 0;
//		delayAlive = false;
		requestSide = false;
		faceInfo.isAlive = false;
		shakeStatus = false;
		isFisrt = true;
		mLastInGuideOval = false;
		mLastCenterInside = false;
		mLastEdgesInside = false;
		mLastFaceFar = false;
		mFarFlipCount = 0;
		mLastFaceNear = false;
		mNearFlipCount = 0;
		mPrevInGuideOval = false;
		mOvalEnteredAt = 0L;
		mOvalLeftAt = 0L;
		mLastAliveActionIndex = -1;
		mDetectActionIndex = -1;
		mActionDetectStarted = false;
		resetMaskState();
		mMaskNoFaceSince = 0L;
		activity.showFaceMaskHint(false);
		clearFrontFaceHint();

		envLast = AEFaceQuality.QUALITY_OK;
		envCount = 0;
		skipFrame = 5;
		mAmbientProbe.reset();

		CfgLoseFace = AEFacePack.getInstance().getLoseFaceNum();
		CfgPicNum = AEFacePack.getInstance().getPictureNumber();
		CfgCapFace = AEFacePack.getInstance().getCaptureFace();
		CfgAliveLevel = AEFacePack.getInstance().getAliveLevel();
		cfgShowRect = AEFacePack.getInstance().isShowFaceRect();
		CfgMotionPicNum = AEFacePack.getInstance().getMotionPicNum();
		currentColorIndex=-1;
		currentColorCount = 0;
		lastColor = -1;
		bitmapFull = null;
//		captured = 0;
//		captured1 = 0;
		cacheBeanArrayList.clear();
		bestPos = 0;
//		pointArrayList.clear();
		mInsertframId = -1;
		mMotionFrontCaptured = false;
		mMotionFrontStableFrames = 0;
		mMotionFrontCandidate = null;
		mMotionLightPreviousFrame = null;
		resetColorFrameSaved();
		if(activity.getAliveMode()== AEFaceParam.ALIVEMODE_MOTION_LIGHT){
			PictureManagerUtilsLight.getPictureManager().resetMotionPictures();
			isMotionAliveSuc  = false;
		}else {
			isMotionAliveSuc = true;
		}
	}

	/**
	 * 只回退色序跟踪状态，不动 state / isMotionAliveSuc：
	 * 走 {@link #resetData()} 会把解码循环置为暂停并清掉动作活体结果，闪光将无法开始。
	 */
	private void resetColorTracking() {
		takeRect = null;
		aliveCount = 1;
		currentColorIndex = -1;
		currentColorCount = 0;
		lastColor = -1;
		cacheBeanArrayList.clear();
		bestPos = 0;
		mInsertframId = -1;
		resetColorFrameSaved();
	}

	@Override
	public void handleMessage(Message message) {
		switch (message.what) {
			case IDConstants.id_decode:
				DecodeData decodeData = (DecodeData) message.obj;
				if (decodeData != null) {
					decode(decodeData, message.arg1, message.arg2);
				}
				break;

			case MSG_RESET:
				resetData();
				break;

			case MSG_RESET_COLOR:
				resetColorTracking();
				break;

			case IDConstants.id_request_side:
				requestSide = true;
				break;

			case IDConstants.id_shake:
				shakeStatus = (Boolean) message.obj;
				Log.d("ZDX", "SHAKE : " + shakeStatus);
				break;

			case IDConstants.id_quit:
				FLogUtil.printLog("============================ quite looper ========================");
				if(bitmapFull !=null){
					bitmapFull.recycle();
				}
				Looper.myLooper().quit();
				break;
			case 1111:
				final long time = System.currentTimeMillis();
				final Bitmap bitmapSave = (Bitmap) message.obj;
				final int pos = message.arg1;
				new Thread(new Runnable() {
					@Override
					public void run() {
//						Bitmap bitmap = scaleBitmap(bitmapSave);
						saveBitmap(bitmapSave, pos + "");
						FLogUtil.printLog("===================== save bitmap cost ====================="+(System.currentTimeMillis()-time));
					}
				}).start();
				break;
			case IDConstants.id_inset_point:
				final int mFramId = message.arg1;
				final Rect rect = (Rect) message.obj;
				new Thread(new Runnable() {
					@Override
					public void run() {
						//插入关键点
						insertPoint(mFramId,rect);

					}
				}).start();

				break;
		}
	}

//	private void insertPoint(int mFramId,Rect rect) {
//		FLogUtil.printLog("===================== get best bitmap ===================== start");
//		FLogUtil.printLog("===================== get best bitmap rect ====================="+rect.toString());
//		Bitmap bitmap = AEyeLightAlive.getInstance().AEYE_CurrentSetImageData(mFramId);
//
//		if(bitmap !=null) {
//			FLogUtil.printLog("===================== get best bitmap size ====================="+bitmap.getWidth()+"*"+bitmap.getHeight());
////			Rect[] rects =  AEFaceDetect.getInstance().AEYE_FaceDetect(bitmap);
////
////			if(rects !=null) {
////				FLogUtil.printLog("===================== get best bitmap rects  ===================" + rects[0]+" , center X,Y : "+rects[0].centerX()+","+rects[0].centerY());
////				float[] mLandMark = getBestBitLocation(rects[0], bitmap);
////				if(mLandMark !=null)
////				AEyeLightAlive.getInstance().insetKeyPoints(mFramId, mLandMark);
////			}
////			else{
//				FLogUtil.printLog("===================== get best bitmap rect null ===================");
//				int x = rect.centerX()*2;
//				int y  = rect.centerY()*2;
//				int width = rect.width();
//				int left = x -width, top = y - width, right = x +width,bottom = y +width;
//				Rect scaleRect = new Rect(left,top,right,bottom);
//				float[] mLandMark = getBestBitLocation(scaleRect, bitmap);
//				AEyeLightAlive.getInstance().insetKeyPoints(mFramId, mLandMark);
////			}
//		}else{
//			activity.finishActivityByOther(-15,"闪光颜色获取最佳图失败！");
//		}
//	}

	private void insertPoint(int mFramId,Rect rect) {
		FLogUtil.printLog("===================== get best bitmap ===================== start");
		Bitmap bitmap = AEyeLightAlive.getInstance().AEYE_CurrentSetImageData(mFramId);

		FLogUtil.printLog("===================== get best bitmap rect  =====================  "+rect.toString());
		if(bitmap !=null) {
			FLogUtil.printLog("===================== get best bitmap end====================="+bitmap.getWidth()+"*"+bitmap.getHeight());
			// 与 demo 一致：五帧统一用预览半分辨率人脸框放大到 1080x1920 最佳图坐标系，
			// 不在最佳图上重做 AEYE_FaceDetect（口径不一致会导致对齐偏移 → 服务端报「颜色序列不对」）
			int x = rect.centerX() * 2;
			int y = rect.centerY() * 2;
			int width = rect.width();
			int left = x - width, top = y - width, right = x + width, bottom = y + width;
			Rect scaleRect = new Rect(left, top, right, bottom);
			FLogUtil.printLog("===================== insertPoint scaleRect ===================: " + scaleRect);
			float[] mLandMark = getBestBitLocation(scaleRect, bitmap);
			if (mLandMark != null) {
				AEyeLightAlive.getInstance().insetKeyPoints(mFramId, mLandMark);
			}
		}else{
			activity.finishActivityByOther(-15,"闪光颜色获取最佳图失败！");
		}
	}

	private void insertPoint2(int mFramId) {
		FLogUtil.printLog("===================== get best bitmap ===================== start");
		int[] data = AEyeLightAlive.getInstance().AEYE_CurrentPix(mFramId);
		FLogUtil.printLog("===================== get best pix ====================="+data);

		if(data !=null) {
			Rect[] rects = AEFaceDetect.getInstance().AEYE_FaceDetect(data, RGBUtil.width, RGBUtil.height);
			if(rects !=null) {
				FLogUtil.printLog("===================== get best bitmap rect1  *==================" + rects[0]);
				float[] mLandMark = getBestBitLocation2(rects, data);
				AEyeLightAlive.getInstance().insetKeyPoints(mFramId, mLandMark);
			}else{
				FLogUtil.printLog("===================== get best bitmap rect null ===================");
				activity.finishActivityByOther(-16,"获取最佳图人脸失败！");
			}
		}else{
			activity.finishActivityByOther(-15,"闪光颜色获取最佳图失败！");
		}
	}

	private float[] getBestBitLocation2(Rect[] rect,int[] data) {
		FLogUtil.printLog("===================== getBestBitLocation =====================rect: "+rect[0]);
		float[] qualit = AEFaceAlive.getInstance().AEYE_Alive_Quality(data, RGBUtil.width, RGBUtil.height,rect[0]);
		FLogUtil.printLog("===================== getBestBitLocation =====================qualit: "+qualit);
		float[] mlandMark = AEFaceAlive.getInstance().AEYE_Alive_Quality_Landmark(qualit);
		return mlandMark;
	}

	private Bitmap scaleBitmap(Bitmap image){
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		image.compress(Bitmap.CompressFormat.JPEG, 65, out);
		int size = 5;
		float zoom = (float)Math.sqrt(size * 1024 / (float)out.toByteArray().length);

		Matrix matrix = new Matrix();
		matrix.setScale(zoom, zoom);

		Bitmap result = Bitmap.createBitmap(image, 0, 0, image.getWidth(), image.getHeight(), matrix, true);

		out.reset();
		result.compress(Bitmap.CompressFormat.JPEG, 65, out);
		while(out.toByteArray().length > size * 1024){
			System.out.println(out.toByteArray().length);
			matrix.setScale(0.8f, 0.8f);
			result = Bitmap.createBitmap(result, 0, 0, result.getWidth(), result.getHeight(), matrix, true);
			out.reset();
			result.compress(Bitmap.CompressFormat.JPEG, 50, out);
		}
		return  result;
	}
	//	static int captured = 0;
//	static int captured1 = 0;
	private boolean checkFaceMask(Rect rect) {
		if (rect == null || faceInfo.faceArr == null) {
			Log.e(TAG, "checkFaceMask skipped: rect or image is null");
			return false;
		}
		try {
			float[] quality = AEFaceAlive.getInstance().AEYE_Alive_QualityLight(
					faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
			if (quality == null) {
				Log.e(TAG, "checkFaceMask skipped: alive quality is null");
				return false;
			}
			float mask = AEFaceAlive.getInstance().AEYE_Alive_Quality_Mask(quality);
			float eyeOpen = AEFaceAlive.getInstance().AEYE_Alive_Quality_EyeOpen(quality);
			boolean actionStage = activity.getAliveMode() == AEFaceParam.ALIVEMODE_MOTION_LIGHT
					&& !isMotionAliveSuc && activity.getLightHandler() != null;
			if (actionStage) {
				int curPose = activity.getLightHandler().getCurPos();
				actionStage = curPose >= AEFaceAlive.POSE_MIN
						&& curPose <= AEFaceAlive.POSE_EYE_BLINK;
			}
			mLastActionStage = actionStage;
			// 已锁存用较低的退出阈值，形成滞回：移开手后 mask 在进入阈值附近抖动不会反复打断解锁计数。
			float threshold;
			if (maskLatched) {
				threshold = actionStage ? AEFaceAlive.ACTION_MASK_LEAVE_THRESHOLD : AEFaceAlive.FACE_MASK_LEAVE_THRESHOLD;
			} else {
				threshold = actionStage ? AEFaceAlive.ACTION_FACE_MASK_THRESHOLD : AEFaceAlive.FACE_MASK_THRESHOLD;
			}
			// 非动作阶段（纯炫彩/闪光）无眨眼动作，eyeOpen 持续偏低即视为遮眼。
			boolean silentEyeClosed = !actionStage && eyeOpen >= 0.0F && eyeOpen < EYE_OPEN_MIN;
			// 角度过大（任一角 >= MASK_FRONT_AXIS_LIMIT）的帧不判遮挡。
			// 复用上面 AEYE_Alive_QualityLight 已算出的当前帧姿态，避免重复跑 FacePreTransform。
			float[] pose = AEFaceAlive.getInstance().AEYE_Alive_GetCachedFacePose();
			boolean frontal = pose != null && pose.length >= 3
					&& Math.abs(pose[0]) < MASK_FRONT_AXIS_LIMIT
					&& Math.abs(pose[1]) < MASK_FRONT_AXIS_LIMIT
					&& Math.abs(pose[2]) < MASK_FRONT_AXIS_LIMIT;
			if (!frontal) {
				return false;
			}
			boolean hasMask = mask > threshold || silentEyeClosed;
			Log.e(TAG, "checkFaceMask mask=" + mask + ", threshold=" + threshold
					+ ", actionStage=" + actionStage + ", eyeOpen=" + eyeOpen
					+ ", silentEyeClosed=" + silentEyeClosed + ", hasMask=" + hasMask);
			return hasMask;
		} catch (Exception e) {
			Log.e(TAG, "checkFaceMask error: " + e.getMessage());
			return false;
		}
	}

	private boolean updateMaskState(boolean detected) {
		int enterFrames = mLastActionStage ? ACTION_MASK_ENTER_FRAMES : MASK_ENTER_FRAMES;
		if (detected) {
			maskHitFrames++;
			maskLatchedClearFrames = 0;
			if (!maskLatched && maskHitFrames >= enterFrames) {
				maskLatched = true;
				if (lastMaskState != 1) {
					sendMaskState(true);
				}
			}
		} else if (maskLatched) {
			maskHitFrames = 0;
			maskLatchedClearFrames++;
			if (maskLatchedClearFrames >= MASK_LEAVE_FRAMES) {
				maskLatched = false;
				sendMaskState(false);
			}
		} else {
			maskHitFrames = 0;
			if (lastMaskState == -1) {
				sendMaskState(false); // 刚被 resetMaskState 重置，须显式同步清除 UI 遮挡文案
			}
		}
		Log.e(TAG, "mask latched=" + maskLatched + ", hitFrames=" + maskHitFrames
				+ ", clearFrames=" + maskLatchedClearFrames + ", detected=" + detected
				+ ", actionStage=" + mLastActionStage + ", state=" + lastMaskState);
		return maskLatched;
	}

	private void resetMaskState() {
		lastMaskState = -1;
		mLastActionStage = false;
		maskHitFrames = 0;
		maskLatched = false;
		maskLatchedClearFrames = 0;
	}

	/** 遮挡锁存期间，出框也走连续帧退出，避免人脸框抖动导致提示来回切换。 */
	private void releaseMaskForOutOfFrame() {
		if (maskLatched) {
			updateMaskState(false);
		} else {
			resetMaskState();
			activity.showFaceMaskHint(false);
		}
	}

	/** 贴太近时放弃遮挡判定：清除锁存与已显示的提示，避免近距离强闪光下的 mask 误报残留。 */
	private void clearMaskForCloseFace() {
		boolean shown = maskLatched || lastMaskState == 1;
		resetMaskState();
		lastMaskState = 0;
		if (shown) {
			activity.showFaceMaskHint(false);
		}
	}

	private void sendMaskState(boolean hasMask) {
		int state = hasMask ? 1 : 0;
		if (lastMaskState == state) {
			return;
		}
		lastMaskState = state;
		activity.showFaceMaskHint(hasMask);
	}

	/** 动作过程中按动作方向容错检查；进入闪光后要求完整正脸。 */
	private boolean checkFrontFace(Rect rect) {
		if (isAmbientDark()) {
			// 环境确认过暗时姿态角不可信（屏幕补光 + 黑白闪光帧），视为正脸，
			// 避免黑暗环境误报「请正对屏幕」；正常光线下仍按真实姿态提示
			clearFrontFaceHint();
			return true;
		}
		CaptureActivityHandlerLight lightHandler = activity.getLightHandler();
		if (lightHandler == null || !isFaceInGuideOval(rect, faceInfo.width, faceInfo.height)) {
			clearFrontFaceHint();
			return true;
		}
		boolean motionStage = activity.getAliveMode() == AEFaceParam.ALIVEMODE_MOTION_LIGHT
				&& !isMotionAliveSuc;
		int curPose = motionStage ? lightHandler.getCurPos() : 0;
		int actionIndex = motionStage ? lightHandler.getCurSide() : 0;
		if (actionIndex != mLastAliveActionIndex) {
			mLastAliveActionIndex = actionIndex;
			mFrontCheckDelayUntil = System.currentTimeMillis() + ACTION_FRONT_CHECK_DELAY_MS;
			clearFrontFaceHint();
		}
		if (System.currentTimeMillis() < mFrontCheckDelayUntil) {
			return true;
		}
		boolean headPose = motionStage && (curPose == AEFaceAlive.POSE_FACE_SHAKE
				|| curPose == AEFaceAlive.POSE_FACE_UP
				|| curPose == AEFaceAlive.POSE_FACE_DOWN);
		float[] pose = AEFaceAlive.getInstance().AEYE_Alive_GetFacePose(
				faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
		if (pose == null) {
			Log.e(TAG, "checkFrontFace skipped: pose is null, motionStage=" + motionStage);
			clearFrontFaceHint();
			return true;
		}
		boolean frontal;
		float frontAxisLimit = mFrontHintRequested ? FRONT_HINT_LEAVE_AXIS_LIMIT : FRONT_AXIS_LIMIT;
		if (headPose) {
			float otherAxisAngle = curPose == AEFaceAlive.POSE_FACE_SHAKE
					? Math.abs(pose[2]) : Math.abs(pose[1]);
			float otherAxisLimit = mFrontHintRequested ? FRONT_HINT_LEAVE_AXIS_LIMIT : HEAD_OTHER_AXIS_LIMIT;
			frontal = otherAxisAngle < otherAxisLimit;
		} else {
			frontal = Math.abs(pose[0]) < frontAxisLimit
					&& Math.abs(pose[1]) < frontAxisLimit
					&& Math.abs(pose[2]) < frontAxisLimit;
		}
		boolean showHint;
		if (!frontal) {
			mFrontFrames = 0;
			if (mFrontHintRequested) {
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

	private void captureMotionLightFrontPicture() {
		if (activity.getAliveMode() != AEFaceParam.ALIVEMODE_MOTION_LIGHT
				|| mMotionFrontCaptured) {
			return;
		}
		AEFaceInfo frontInfo = mMotionFrontCandidate != null ? mMotionFrontCandidate
				: (mMotionLightPreviousFrame != null ? mMotionLightPreviousFrame : faceInfo);
		Log.i(TAG, "capture front picture source=" + (mMotionFrontCandidate != null
				? "candidate" : (mMotionLightPreviousFrame != null ? "previous" : "current")));
		appendMotionLightPicture(frontInfo);
		mMotionFrontCaptured = true;
		mMotionFrontCandidate = null;
	}

	/** 清晰、完整正脸连续稳定 3 帧即采集，避免首帧及后续靠近镜头的帧。 */
	private void tryCaptureMotionLightFrontPicture(Rect rect) {
		if (activity.getAliveMode() != AEFaceParam.ALIVEMODE_MOTION_LIGHT
				|| mMotionFrontCaptured || !isValidNativeRect(faceInfo, rect)) {
			return;
		}
		boolean clearFrontal = false;
		float blur = Float.MAX_VALUE;
		float eyeOpen = -1.0f;
		try {
			float[] quality = AEFaceAlive.getInstance().AEYE_Alive_QualityLight(
					faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
			float[] pose = AEFaceAlive.getInstance().AEYE_Alive_GetFacePose(
					faceInfo.faceArr, faceInfo.width, faceInfo.height, rect);
			if (quality != null) {
				blur = AEFaceAlive.getInstance().AEYE_Alive_Quality_Blur(quality);
				eyeOpen = AEFaceAlive.getInstance().AEYE_Alive_Quality_EyeOpen(quality);
			}
			clearFrontal = quality != null && blur < MOTION_FRONT_BLUR_LIMIT
					&& eyeOpen >= MOTION_FRONT_EYE_OPEN_MIN
					&& pose != null && pose.length >= 3
					&& Math.abs(pose[1]) < FRONT_AXIS_LIMIT
					&& Math.abs(pose[2]) < FRONT_AXIS_LIMIT;
		} catch (Exception e) {
			Log.w(TAG, "front capture quality error: " + e.getMessage());
		}
		if (!clearFrontal) {
			mMotionFrontStableFrames = 0;
			return;
		}
		mMotionFrontCandidate = faceInfo.clone();
		mMotionFrontStableFrames++;
		if (mMotionFrontStableFrames < MOTION_FRONT_STABLE_FRAMES) {
			return;
		}
		captureMotionLightFrontPicture();
		Log.i(TAG, "clear frontal facePic1 captured, blur=" + blur + ", eyeOpen=" + eyeOpen);
	}

	private void captureMotionLightActionPicture() {
		if (activity.getAliveMode() != AEFaceParam.ALIVEMODE_MOTION_LIGHT) {
			return;
		}
		// 首帧尚未取得正脸图时先补齐，保证后续动作图从 facePic2 开始。
		captureMotionLightFrontPicture();
		appendMotionLightPicture();
	}

	private void appendMotionLightPicture() {
		appendMotionLightPicture(faceInfo);
	}

	private void appendMotionLightPicture(AEFaceInfo sourceInfo) {
		Bitmap bitmap = null;
		try {
			AEFaceInfo captureInfo = sourceInfo.clone();
			bitmap = MBitmapUtil.getFullFaceImageWithAlive(captureInfo);
			PictureManagerUtilsLight.getPictureManager().addMotionPicture(bitmap);
		} catch (Exception e) {
			Log.e(TAG, "captureMotionLightPicture error: " + e.getMessage());
		} finally {
			if (bitmap != null && !bitmap.isRecycled()) {
				bitmap.recycle();
			}
		}
	}

	/** native 人脸检测只接受完整位于图像内的人脸框，避免边界帧传入异常坐标。 */
	private boolean isValidNativeRect(AEFaceInfo info, Rect rect) {
		return info != null && info.faceArr != null && rect != null
				&& info.width > 0 && info.height > 0
				&& rect.left >= 0 && rect.top >= 0
				&& rect.right <= info.width && rect.bottom <= info.height
				&& rect.width() >= 10 && rect.height() >= 10;
	}

	private void decode(DecodeData decodeData, int width, int height) {
		byte[] data = decodeData.getData();
		if (faceInfo.isAlive || !activity.getDecodeStatus() || data==null) {
			return;
		}
		FLogUtil.printLog( "TIME  decode  begin  "+ RecognizeActivity.isRecord+" , isGetLastBitmap :"+ RecognizeActivity.isGetLastBitmap);
		if(!RecognizeActivity.isRecord && RecognizeActivity.isGetLastBitmap){
			return;
		}
		long time = System.currentTimeMillis();
		faceInfo.imgByteA = data.clone();
		faceInfo.imgWidth = width;
		faceInfo.imgHeight = height;
		if (changeOri) {
			faceInfo.width = (width > 960 || height > 960) ? (height + 1) / 2
					: height;
			faceInfo.height = (width > 960 || height > 960) ? (width + 1) / 2
					: width;
		} else {
			faceInfo.width = (width > 960 || height > 960) ? (width + 1) / 2
					: width;
			faceInfo.height = (width > 960 || height > 960) ? (height + 1) / 2
					: height;
		}

		faceInfo.grayByteA = BitmapUtils.rawByteArray2Y(faceInfo.imgByteA, width, height,
				faceInfo.direction);
		// 闪光开始前持续更新整帧环境光基线；闪光开始后屏幕亮度持续变化，
		// 不再更新环境暗状态，但仍统计单帧亮度用于豁免黑白闪光帧的遮挡/姿态误报
		mAmbientProbe.feed(faceInfo.grayByteA, !activity.isLightFlashStarted());
		activity.showAmbientDebugInfo(mAmbientProbe.getLastMedian(),
				mAmbientProbe.getLastDarkRatio(), isAmbientDark());
		// 环境过暗不依赖人脸：无人脸、未入框也直接提示并倒计时失败，避免黑暗环境做完整流程后核验不过
		if (!activity.isLightFlashStarted()) {
			if (isAmbientDark()) {
				activity.notifyLightAbnormal(AEFaceQuality.QUALITY_DARK, true, true);
				activity.getLightHandler().restartDecode();
				checkAgain();
				return;
			}
			if (isAmbientBright()) {
				activity.notifyLightAbnormal(AEFaceQuality.QUALITY_BRIGHT, true, true);
				activity.getLightHandler().restartDecode();
				checkAgain();
				return;
			}
			// 光线恢复：无人脸时也能解除过暗/过亮提示
			activity.notifyLightNormal();
		}
		//获取rgba的数据
		faceInfo.faceArr = cvtSpace(faceInfo.imgByteA, faceInfo.imgWidth,
				faceInfo.imgHeight, faceInfo.direction);
		Rect[] rect = null;
		boolean maskChecked = false;
		if(!isMotionAliveSuc) {
			rect = AEFaceDetect.getInstance().AEYE_FaceDetect(faceInfo.faceArr,
					faceInfo.width, faceInfo.height);
			if(rect !=null && rect.length==1 && blockIfLightAbnormal(faceInfo, rect[0])) {
				// 动作阶段过暗/过亮：不做动作判定，也不判遮挡
				activity.getLightHandler().restartDecode();
				checkAgain();
				return;
			} else if(rect !=null && rect.length>0) {
				mMaskNoFaceSince = 0L;
				faceInfo.imgRect = rect[0];
				boolean inOval = isFaceInGuideOval(rect[0], faceInfo.width, faceInfo.height);
				if (!inOval) {
					// 出框优先于遮挡，但遮挡锁存后须连续多帧出框才退出。
					releaseMaskForOutOfFrame();
					maskChecked = true;
				} else if (isAmbientDark()) {
					// 环境确认过暗时遮挡分值不可信，不做遮挡判定，
					// 避免黑暗环境屏幕补光下误报「请勿遮挡面部」
					resetMaskState();
					activity.showFaceMaskHint(false);
					maskChecked = true;
				} else {
					boolean maskDetected = checkFaceMask(rect[0]);
					boolean hasFaceMask = updateMaskState(maskDetected);
					maskChecked = true;
					if (maskDetected || hasFaceMask) {
						faceCount = 0;
						aliveCount = 1;
						activity.getLightHandler().restartDecode();
						checkAgain();
						return;
					}
				}
				int actionIndex = activity.getLightHandler().getCurSide();
				if (mDetectActionIndex != actionIndex) {
					mDetectActionIndex = actionIndex;
					mActionDetectStarted = false;
					clearFrontFaceHint();
				}
				AEFaceAlive.getInstance().AEYE_Alive_SetPose(activity.getPose());
				long ret = -1;
				// 动作算法仅在完整人脸入框后执行，避免半张脸在框外也开始动作。
				if (inOval
						&& (!mActionDetectStarted || checkFrontFace(rect[0]))) {
					ret = AEFaceAlive.getInstance().AEYE_Alive_DetectVIS_Single(
							faceInfo.faceArr,
							faceInfo.width,
							faceInfo.height,
							faceInfo.imgRect,
							faceInfo);
					mActionDetectStarted = true;
				}
				Log.e(TAG, "AEYE_AliveDetect : " + ret);
				if (ret == 0 || ret == 10) {
					captureMotionLightActionPicture();
				}
				if (ret == 0) {
					isMotionAliveSuc = true;
					activity.setMotionAliveSuc();
				} else if (ret == 10) {
					CaptureActivityHandlerLight lightHandler = activity.getLightHandler();
					if (lightHandler != null && lightHandler.advanceMotionLightPose()) {
						activity.onMotionLightPoseChanged(lightHandler.getCurPos(), true);
					} else {
						isMotionAliveSuc = true;
						activity.setMotionAliveSuc();
					}
				}
				// 动作判定后再缓存正脸，当前成功动作帧不会被当成 facePic1 候选。
				tryCaptureMotionLightFrontPicture(rect[0]);
				mMotionLightPreviousFrame = faceInfo.clone();
			}
		}


		if(aliveCount ==1){
			mInsertframId =-1;
		}
		boolean detectFace = false;
		if (lastColor != decodeData.getCurrentColorIndex()) {
			currentColorCount = 0;
			qua[0] = -1;
		}
		if(currentColorCount<=0)
		{
			detectFace = true;
		}
		if(detectFace) {
			rect = AEFaceDetect.getInstance().AEYE_FaceDetect(faceInfo.faceArr,
					faceInfo.width, faceInfo.height);
			takeRect = rect;
		}else{
			rect = takeRect;
		}
			if (rect != null && rect.length > 1) {
				mMaskNoFaceSince = 0L;
				resetMaskState();
				activity.showFaceMaskHint(false);
				clearFrontFaceHint();
				activity.notifyLightNormal();
				activity.notifyMultiFace(true);
				// 多人脸打断：整轮作废并重建 native，避免同一颜色重复插帧。
				activity.abortLightFlashRound();
				aliveCount = 1;
				currentColorIndex = -1;
				mLastInGuideOval = false;
				mLastFaceFar = false;
				mFarFlipCount = 0;
				removeCurrentMessage();
			} else if (rect != null && rect.length > 0) {
				mMaskNoFaceSince = 0L;
				activity.notifyMultiFace(false);
				loseCount = 0;
				faceInfo.faceNumber = rect.length;
				// 闪光阶段正脸提示优先于遮挡：先确认姿态，避免转头被误报为遮挡。
				// 贴太近时优先提示「请离远一点」，不走正脸提示的早退，否则闪光阶段靠近看不到距离提示
				if (isMotionAliveSuc && activity.isLightFlashStarted()
						&& !isAmbientDark()
						&& isFaceInGuideOval(rect[0], faceInfo.width, faceInfo.height)
						&& !isFaceCloseSize(rect[0], faceInfo.width, faceInfo.height)
						&& !checkFrontFace(rect[0])) {
					// 只跳过本帧，不清零插帧计数：清零会让 mInsertframId 回绕，
					// 同一颜色被 native 重复插帧，最终 getImage 返回 1（插入太多图片）。
					faceCount = 0;
					activity.getLightHandler().restartDecode();
					checkAgain();
					return;
				}
				// 闪光开始前的预览阶段（动作已通过）：环境光异常时提示过暗/过亮，
				// 不判遮挡、不进闪光，避免黑暗环境抢跑采集导致核验不过
				if (!activity.isLightFlashStarted()
						&& blockIfLightAbnormal(faceInfo, rect[0])) {
					activity.getLightHandler().restartDecode();
					checkAgain();
					return;
				}
				boolean inOval = isFaceInGuideOval(rect[0], faceInfo.width, faceInfo.height);
				long nowMs = System.currentTimeMillis();
				if (inOval != mPrevInGuideOval) {
					mPrevInGuideOval = inOval;
					if (inOval) {
						mOvalEnteredAt = nowMs;
					} else {
						mOvalLeftAt = nowMs;
					}
				}
				// 入框/出框刚切换的短暂稳定期内不判遮挡、不判过近，避免「入框→出框→再入框」时闪一次错误提示
				boolean ovalSettling = nowMs - Math.max(mOvalEnteredAt, mOvalLeftAt) < OVAL_SETTLE_MS;
				// 脸明显过大（贴镜头）时不要判遮挡，否则近距离暗脸会被误判成「请勿遮挡面部」。
				// 尺寸用双阈值滞回：进入要求更靠近，退出更迟钝，避免脸宽在临界值波动导致提示来回跳。
				boolean closeSize = isFaceCloseSize(rect[0], faceInfo.width, faceInfo.height);
				// 贴太近时强闪光会让 mask 分值虚高，不再判遮挡，并清掉可能已锁存/已显示的遮挡提示
				// 贴太近时强闪光会让 mask 分值虚高，不再判遮挡，并清掉可能已锁存/已显示的遮挡提示。
				// 只在环境确认过暗时豁免：正常光线下闪光期间遮挡判定仍然有效
				boolean maskSkip = closeSize
						|| isFaceTooLargeForMask(rect[0], faceInfo.width, faceInfo.height)
						|| isAmbientDark();
				if (!inOval) {
					// 动作阶段已处理过时不要重复累计退出帧。
					if (!maskChecked) {
						releaseMaskForOutOfFrame();
						maskChecked = true;
					}
				} else if (ovalSettling && !maskChecked) {
					// 刚回框：先清掉上轮遮挡状态，稳定期内不做遮挡判断
					resetMaskState();
					activity.showFaceMaskHint(false);
					maskChecked = true;
				} else if (!maskChecked && maskSkip) {
					// 近距离/强闪光：跳过遮挡判断，同时清除上一轮残留的「请勿遮挡面部」
					clearMaskForCloseFace();
					maskChecked = true;
				} else if (!maskChecked) {
					boolean maskDetected = checkFaceMask(rect[0]);
						boolean hasFaceMask = updateMaskState(maskDetected);
					if (maskDetected || hasFaceMask) {
						faceCount = 0;
						if (hasFaceMask) {
							// 遮挡已锁存：整轮作废并重建 native，避免同一颜色重复插帧。
							aliveCount = 1;
							currentColorCount = 0;
							activity.abortLightFlashRound();
						}
						// 单帧遮挡只跳过本帧，不清零计数，保证 frameId 连续。
						activity.getLightHandler().restartDecode();
						checkAgain();
						return;
					}
				}
				// 贴太近时脸往往先超出引导椭圆（四边出框），若只按「出框」处理会一直提示
				// 「请将脸移入框内」。中心在框内但脸明显过大时，说明是距离太近而非未对齐，
				// 用宽松尺寸阈值兜住该区间，改按「过近」提示「请离远一点」。
				boolean outTooLarge = !inOval && mLastCenterInside
						&& isFaceTooLargeForMask(rect[0], faceInfo.width, faceInfo.height);
				if (!inOval) {
					clearFrontFaceHint();
					mLastFaceFar = false;
					mFarFlipCount = 0;
					// 注意：贴太近时人脸会先出框，这里不能无条件复位过近计数，
					// 否则每帧清零导致「请离远一点」永远攒不满帧（脸大=真出框时才复位）。
					if (!closeSize && !outTooLarge) {
						mLastFaceNear = false;
						mNearFlipCount = 0;
						activity.clearNearHintState();
					}
				}
				boolean faceFar = inOval && isFaceTooFar(rect[0].width());
				// 过近只按「脸相对画面是否明显过大」判断，与纯动作活体一致。
				// 不再要求中心在框内/四边超出：贴太近时人脸往往先出框，用位置条件会导致永远判不到过近。
				// 半张脸但距离正常时脸尺寸不大，仍会正常走「请将脸移入框内」。
				// 脸明显过大时不进入稳定期：闪光阶段靠近时必须马上能提示「请离远一点」
				boolean nearSettling = !closeSize && mOvalEnteredAt > 0
						&& nowMs - mOvalEnteredAt < NEAR_SETTLE_MS;
				// 只按尺寸判断：脸足够大就说明贴太近；不再叠加中心条件，
				// 否则轻微移动导致中心判定翻转时会出现「离远一点/移入框内」来回跳。
				// outTooLarge 不等待 5 帧锁存：贴太近时人脸先撑破引导椭圆，若仍走 isMotionAliveSuc
				// 分支的 showFaceOut(false)，会立刻显示「请将脸移入框内」并覆盖掉距离提示。
				boolean faceNear = outTooLarge || confirmFaceTooNear(!nearSettling && closeSize);
				if ((mNearDbgTick++ % 15) == 0) {
					float minSideDbg = Math.min(faceInfo.width, faceInfo.height);
					Log.d("RecognizeActivity", "nearDbg w=" + rect[0].width()
							+ " img=" + faceInfo.width + "x" + faceInfo.height
							+ " rate=" + (rect[0].width() > 0 ? minSideDbg / rect[0].width() : -1)
							+ " center=" + mLastCenterInside + " edges=" + mLastEdgesInside
							+ " inOval=" + inOval + " closeSize=" + closeSize
							+ " near=" + faceNear + " faces=" + rect.length);
				}
				if (!inOval || faceFar || faceNear) {
					activity.notifyLightNormal();
				}
				if (inOval && !faceFar && blockIfLightAbnormal(faceInfo, rect[0])) {
					clearFrontFaceHint();
					mLastInGuideOval = false;
				} else if (inOval && faceFar) {
					// 仅脸还在圆框内但过小时「请靠近一点」；出框走移入框内
					clearFrontFaceHint();
					activity.showFaceTooFar();
					// 人脸过小打断：整轮作废并重建 native，避免同一颜色重复插帧。
					activity.abortLightFlashRound();
					aliveCount = 1;
					currentColorIndex = -1;
					removeCurrentMessage();
				} else if (faceNear) {
					// 人脸过近：提示「请离远一点」，并整轮作废，避免同色重复插帧。
					clearFrontFaceHint();
					activity.showFaceTooNear();
					activity.abortLightFlashRound();
					aliveCount = 1;
					currentColorIndex = -1;
					removeCurrentMessage();
				} else if (isMotionAliveSuc) {
						activity.notifyLightNormal();
						if (!inOval) {
							if (outTooLarge) {
								// 已明显贴太近、只是过近锁存还在积累：直接按「请离远一点」提示，
								// 不要再闪一下「请将脸移入框内」
								activity.showFaceTooNear();
							} else {
								activity.notifyOutOfFrameHint("aeye_quality_out");
							}
						}
						// 闪光中不完整入框立即暂停并使本轮色序失效，回框后重新开始炫彩。
						activity.showFaceOut(inOval);
						activity.setLightScanArcEnabled(inOval);
						activity.notifyGuideOvalForTimeout(inOval);
						if (!inOval) {
							aliveCount = 1;
							currentColorIndex = -1;
							currentColorCount = 0;
							removeCurrentMessage();
							activity.getLightHandler().restartDecode();
							checkAgain();
							return;
						}
						faceInfo.imgRect = rect[0];

						// 纯炫彩 / 动作+炫彩：未启动色光前只做人脸跟踪，不插帧采集。
						// 动作刚通过时 isMotionAliveSuc 已为 true，若这里不拦截会把未闪光的预览帧
						// 送给炫彩算法，随即失败并跳到结果页（闪光还没开始）。
						if (!activity.isLightFlashStarted()) {
							// 动作+炫彩在闪光中丢脸后，回框只重新开始炫彩，不重新做动作。
							if (activity.getAliveMode() == AEFaceParam.ALIVEMODE_MOTION_LIGHT && inOval) {
								activity.resumeMotionLightFlash();
							}
							activity.getLightHandler().restartDecode();
							checkAgain();
							return;
						}
						// 正脸检查已在遮挡判断前完成，保留连续帧计数，避免提示永远无法触发。

						int quality = AEFaceQuality.QUALITY_OK;
						if (quality == AEFaceQuality.QUALITY_OK || quality == RecognizeActivity.QUALITY_SIDE) {
							loseCount = 0;
							faceCount++;
							lastColor = decodeData.getCurrentColorIndex();
							currentColorCount++;
							// 每色留档：解码色序里 0=白屏首帧、1=白屏后续、2~4=三色、5=黑屏。
							// 白屏首帧不作为独立照片，白色取后续帧(1)，其余映射到 5 个颜色槽位。
							int decodeColorIndex = decodeData.getCurrentColorIndex();
							if (decodeColorIndex >= 1 && decodeColorIndex <= 5) {
								recordColorFrame(decodeColorIndex - 1);
							}
							if (currentColorCount >= 3) {
								int state = getState(decodeData);
								activity.addPicNumber(decodeData.getCurrentColorIndex(), currentColorCount);

								final int pos = aliveCount - 1;
//						Message message = new Message();
//						message.obj = bitmapFull;
//						message.what = 1111;
//						message.arg1 = pos;
//							sendMessage(message);//保存插入的图片，用于分析
								aliveCount++;

								int ret = 0;
								boolean lastFrame = !RecognizeActivity.isRecord
										&& !RecognizeActivity.isGetLastBitmap
										&& activity.isLightFlashStarted()
										&& !cacheBeanArrayList.isEmpty();
								if (lastFrame) {
									activity.isGetLastBitmap = true;
									LightCacheBean insetBean = cacheBeanArrayList.get(0);
									Log.e("LIULU", "insert last two pic : " + insetBean.getCurrentColor() + " , state : " + insetBean.getState() + " ,framId : " + mInsertframId);
									ret = AEyeLightAlive.getInstance().AEYE_SetImageData(insetBean.getRgbImg(), insetBean.getCurrentColor(), insetBean.getState(), true, qua, mInsertframId, faceInfo.direction);
//								ret = AEyeLightAlive.getInstance().AEYE_SetImageData(bgrImg, decodeData.getCurrentColor(), state, true, qua,mInsertframId);
									FLogUtil.printLog(" ******* last Bitmap, currentIndex : " + decodeData.getCurrentColorIndex());
									//判断进入转换下个颜色序列
									activity.getLightHandler().addAliveImage(faceInfo);
									setPicReturn();
									if (ret == 0 || ret == 8) {
										// 图片采集在单线程池异步落地，成功回调会读取人脸框与组包，
										// 必须等已提交任务完成，否则 m_picNum 仍为 0 会越界崩溃。
										waitForPictureTasks();
										activity.finishActivityBySuccessful();
									}
								} else {
									//不是最后一帧
									if (currentColorCount >= 4 && cacheBeanArrayList.size() > 1) {
										//第3帧开始做插入
										LightCacheBean insetBean = cacheBeanArrayList.get(0);
										boolean isNotBoundary = true;
										if( currentColorCount >=5){
											//取中间颜色的图片保存
											if(PictureManagerUtilsLight.getPictureManager().getCurNum()<=currentColorIndex) {
												FLogUtil.printLog(" add pic : "+currentColorIndex);
												activity.getLightHandler().addAliveImage(faceInfo);
												setPicReturn();
											}
										}
										if (isChangeNextColor(decodeData, insetBean)) {
										} else {
											ret = AEyeLightAlive.getInstance().AEYE_SetImageData(insetBean.getRgbImg(), insetBean.getCurrentColor(), insetBean.getState(), true, qua, mInsertframId, faceInfo.direction);
										}
										boolean isBestPic = (qua[0] == 0);
										if (isBestPic) {
											//获取最佳的这张图的关键点位
											bestPos = insetBean.getPos();
										}
										if (isChangeNextColor(decodeData, insetBean)) {
											//判断进入转换下个颜色序列
											int frame = mInsertframId - 1;
											Log.e("LIULU", "转换下一个颜色值" + decodeData.getCurrentColorIndex() + " , 前一个颜色序列frame : " + frame);

											insetPointMessage(frame, rect[0]);
										}

									}
									LightCacheBean mBean = new LightCacheBean(faceInfo.imgByteA, decodeData.getCurrentColor(), state, pos);
									//缓存前面的两帧
									if (cacheBeanArrayList.size() < 2) {
//									Log.e("LIULU", "添加缓存帧  ******************************* currentColorCount :"+currentColorCount);
										cacheBeanArrayList.add(mBean);
									} else {
										cacheBeanArrayList.remove(0);
										cacheBeanArrayList.add(mBean);
									}

								}
								if (ret != 0) {
//									*  0：成功
//											*  1：插入太多图片
//											*  2：插入的图片不够
//											*  3：插入的颜色不对
//											*  4：光照条件太差，屏幕光线没有对照片产生影响
									if (ret == 4) {
										activity.finishActivityByOther(-11, "光照条件太差");
									} else if (ret == 2) {
										activity.finishActivityByOther(-12, "插入的图片不够");
									} else if (ret == 3) {
										activity.finishActivityByOther(-13, "插入的颜色不对");
									} else {
										activity.finishActivityByOther(-14, "算法返回ret" + ret);
									}
								}
							}
						} else {
//						aliveCount = 1;
						}
//			}
				}else{
					// 动作阶段：入圆框才跑 10 秒动作倒计时；出框走 20 秒失败
					if (!inOval) {
						activity.notifyOutOfFrameHint("aeye_quality_out");
					}
					activity.showFaceOut(inOval);
					if (inOval) {
						activity.showTipAfterHasFace();
					}
					activity.setLightScanArcEnabled(inOval);
				}
			} else { // 如果没找到 人脸 的 具体位置 就继续寻找
				if (maskLatched || maskHitFrames > 0) {
					long now = System.currentTimeMillis();
					if (mMaskNoFaceSince == 0L) {
						mMaskNoFaceSince = now;
					}
					long noFaceMs = now - mMaskNoFaceSince;
					if (noFaceMs < MASK_NO_FACE_EXIT_MS) {
						// 检测不到人脸是未知状态，保留遮挡命中与锁存进度，不按“无遮挡”累计退出帧。
						activity.getLightHandler().restartDecode();
						checkAgain();
						return;
					}
				}
				mMaskNoFaceSince = 0L;
				resetMaskState();
				activity.showFaceMaskHint(false);
				clearFrontFaceHint();
				activity.notifyLightNormal();
				activity.notifyMultiFace(false);
				if (RecognizeActivity.getmFaceOK() == 0
						&& (loseCount++) != CfgLoseFace) {
					// 刚进页尚未判定：多等几帧，脸已在框内则不会先播「请将脸移入框内」
				} else {
					aliveCount = 1;
					currentColorIndex = -1;
					// 动作已完成后，闪光阶段丢脸只暂停并重新采集炫彩，保留动作结果及动作图片。
					mLastInGuideOval = false;
					mLastFaceFar = false;
					mFarFlipCount = 0;
					mLastFaceNear = false;
					mNearFlipCount = 0;
					activity.showNoFace();
					activity.clearPicNumber();
					removeCurrentMessage();
				}
			}
//		}
		activity.getLightHandler().restartDecode();
		checkAgain();
	}

	/**
	 * 发送插入关键点的耗时操作
	 * @param sertid
	 */
	private void insetPointMessage(int sertid,Rect rect) {
		Message messagePoint = new Message();
		messagePoint.what = IDConstants.id_inset_point;
		messagePoint.arg1 = sertid;
		messagePoint.obj = rect;
		sendMessage(messagePoint);//插入关键点，因耗时
	}

//	private void insetKeyPoints(int frame, float[] mLandMark) {
//		int[] pointX = new int[83];//所有x坐标
//		int[] pointY = new int[83];//所有Y坐标
//		for (int i = 0; i < mLandMark.length; i=i+2) {
//			pointX[i/2] = (int) mLandMark[i];
//			pointY[i/2] = (int) mLandMark[i+1];
//		}
//		AEyeLightAlive.getInstance().AEYE_InsertKeyPoints(pointX,pointY,frame);
//	}

	private boolean isChangeNextColor(DecodeData decodeData, LightCacheBean insetBean) {
		return insetBean.getCurrentColor() != decodeData.getCurrentColor();
	}

	/**
	 * 获取人脸关键点
	 * @param rect
	 */
	private float[] getFaceLocation(Rect[] rect) {
		float[] qualit = AEFaceAlive.getInstance().AEYE_Alive_Quality(bitmapFull,rect[0]);
		float[] mlandMark = AEFaceAlive.getInstance().AEYE_Alive_Quality_Landmark(qualit);

		//人脸框左上角  人脸框右下角， 左眼 24， 右眼 70， 鼻子 64 ，左嘴角 37 ，右嘴角 46
		int leftEyePos = 24*2,rightEyePos = 70*2,norsePos = 64*2,lefMouthPos = 37*2, rightMouthPos = 46*2, markLength = mlandMark.length;
		if(aliveCount ==1) {
			float[] leftEye = {mlandMark[leftEyePos], mlandMark[leftEyePos +1]};
			float[] rightEye = {mlandMark[rightEyePos ], mlandMark[rightEyePos +1]};

			float[] norse = {mlandMark[norsePos  ], mlandMark[norsePos +1]};

			float[] leftMouth = {mlandMark[lefMouthPos ], mlandMark[lefMouthPos +1]};
			float[] rightMouth = {mlandMark[rightMouthPos ], mlandMark[rightMouthPos +1]};

			float[] faceLeftTop = {rect[0].left,rect[0].top};
			float[] faceRightBottom = {rect[0].right,rect[0].bottom};
//						Bitmap bitmap = createBitmapPoint(bitmapFull, leftEye, rightEye, norse, leftMouth, rightMouth,faceLeftTop,faceRightBottom);
//						Bitmap bitmap = createBitmapMask(bitmapFull,mlandMark);
//						Message message = new Message();
//						message.obj = bitmap;
//						message.what = 1111;
//						message.arg1 = aliveCount;
//							sendMessage(message);//保存 图片，用于分析
		}
		return mlandMark;
	}


	private float[] getBestBitLocation(Rect rect,Bitmap bitmap) {
		FLogUtil.printLog("===================== getBestBitLocation =====================rect: "+rect+" , center X,Y : "+rect .centerX()+","+rect .centerY());
		float[] qualit = AEFaceAlive.getInstance().AEYE_Alive_Quality(bitmap,rect);
		FLogUtil.printLog("===================== getBestBitLocation =====================qualit: "+qualit);
		float[] mlandMark= null;
		if(qualit !=null)
		 mlandMark = AEFaceAlive.getInstance().AEYE_Alive_Quality_Landmark(qualit);

		//人脸框左上角  人脸框右下角， 左眼 24， 右眼 70， 鼻子 64 ，左嘴角 37 ，右嘴角 46
//		int leftEyePos = 24*2,rightEyePos = 70*2,norsePos = 64*2,lefMouthPos = 37*2, rightMouthPos = 46*2, markLength = mlandMark.length;
//			float[] leftEye = {mlandMark[leftEyePos], mlandMark[leftEyePos +1]};
//			float[] rightEye = {mlandMark[rightEyePos ], mlandMark[rightEyePos +1]};
//
//			float[] norse = {mlandMark[norsePos  ], mlandMark[norsePos +1]};
//
//			float[] leftMouth = {mlandMark[lefMouthPos ], mlandMark[lefMouthPos +1]};
//			float[] rightMouth = {mlandMark[rightMouthPos ], mlandMark[rightMouthPos +1]};
//
//			float[] faceLeftTop = {rect[0].left,rect[0].top};
//			float[] faceRightBottom = {rect[0].right,rect[0].bottom};
//						Bitmap bitmap1 = createBitmapPoint(bitmapFull, leftEye, rightEye, norse, leftMouth, rightMouth,faceLeftTop,faceRightBottom);
//						Bitmap bitmap = createBitmapMask(bitmapFull,mlandMark);
//						Bitmap bitmap1 = createBitmapPoint(bitmap,leftEye,rightEye);
//						Message message = new Message();
//						message.obj = bitmap1;
//						message.what = 1111;
//						message.arg1 = aliveCount;
//							sendMessage(message);//保存 图片，用于分析
		return mlandMark;
	}

	private Bitmap createBitmapPoint(Bitmap bitmap, float[] faceleft, float[] faceRight, float[] leftEye, float[] rightEye, float[] norse, float[] leftMouth, float[] rightMouth) {
		Bitmap pointbmp = bitmap;
		final Canvas canvas = new Canvas(pointbmp);
		 Paint paint = new Paint();
		paint.setAntiAlias(true);
		paint.setColor(Color.RED);
		float radius = 3f;
		canvas.drawCircle(leftEye[0],leftEye[1],radius,paint);
		canvas.drawCircle(rightEye[0],rightEye[1],radius,paint);
		canvas.drawCircle(norse[0],norse[1],radius,paint);
		canvas.drawCircle(leftMouth[0],leftMouth[1],radius,paint);
		canvas.drawCircle(rightMouth[0],rightMouth[1],radius,paint);

		canvas.drawCircle(faceleft[0],faceleft[1],radius,paint);
		canvas.drawCircle(faceRight[0],faceRight[1],radius,paint);
		canvas.save();
		canvas.restore();
		return pointbmp;
	}

	private Bitmap createBitmapPoint(Bitmap bitmap, float[] leftEye, float[] rightEye) {
		Bitmap pointbmp = bitmap;
		final Canvas canvas = new Canvas(pointbmp);
		Paint paint = new Paint();
		paint.setAntiAlias(true);
		paint.setColor(Color.RED);
		float radius = 3f;
		canvas.drawCircle(leftEye[0],leftEye[1],radius,paint);
		canvas.drawCircle(rightEye[0],rightEye[1],radius,paint);
		canvas.save();
		canvas.restore();
		return pointbmp;
	}

	/**
	 * 所有关键点画出来
	 * @param bitmap
	 * @param landmark
	 * @return
	 */
	private Bitmap createBitmapMask(Bitmap bitmap, float[] landmark) {
		Bitmap pointbmp = bitmap;
		final Canvas canvas = new Canvas(pointbmp);
		Paint paint = new Paint();
		paint.setAntiAlias(true);
		paint.setColor(Color.RED);

		Paint paintText = new Paint();
		paintText.setAntiAlias(true);
		paintText.setColor(Color.YELLOW);
		float radius = 3f;
		for (int i = 0; i < landmark.length; i=i+2) {
			canvas.drawCircle(landmark[i],landmark[i+1],radius,paint);
			canvas.drawText(i/2+"",landmark[i],landmark[i+1],paintText);
		}

		canvas.save();
		canvas.restore();
		return pointbmp;
	}
	/**
	 * 从第一屏白色开始移除当前颜色值的发送
	 */
	private void removeCurrentMessage() {
		//从第一屏白色开始移除当前颜色值的发送
		removeMessages(IDConstants.id_decode_failed);
	}

	private int getState( DecodeData decodeData) {
		int state = 0;
		if (currentColorIndex == -1) {
			//白屏第一帧
			state = 0;
			FLogUtil.printLog("*************第一个白屏第一帧图片，需要将state设置成0 ," + state);
			decodeData.setCurrentColor(activity.getColorForSoList().get(0));
			mInsertframId =0;
		} else if (currentColorIndex >= 0) {
			if (currentColorIndex == 0) {
				state = 2;
				FLogUtil.printLog("**************第一个白屏时的非第一帧，需要将state设置成2 ," + state);
				decodeData.setCurrentColor(activity.getColorForSoList().get(0));
				mInsertframId =0;
			}
			if (currentColorIndex == 1 && decodeData.getCurrentColorIndex() == 1) {
				//第一个白屏时的非第一帧，需要将state设置成2
				state = 2;
				FLogUtil.printLog("**************第一个白屏时的非第一帧，需要将state设置成2 ," + state);
//				setPicReturn();
				decodeData.setCurrentColor(activity.getColorForSoList().get(0));
				mInsertframId =0;
			}
			if (currentColorIndex == 4 && decodeData.getCurrentColorIndex() == 5) {
				//黑屏第一帧
				state = 0;
				FLogUtil.printLog("**************第五个黑屏时的第一帧图片，需要将state设置成0 ," + state);
				decodeData.setCurrentColor(activity.getColorForSoList().get(4));
				mInsertframId =4;
			}
			if (currentColorIndex >= 5 && decodeData.getCurrentColorIndex() >= 5) {
				//第五个黑屏时的非第一帧，需要将state设置成3
				state = 3;
				FLogUtil.printLog("**************第五个黑屏时的非第一帧，需要将state设置成3 ," + state);
//				setPicReturn();
				decodeData.setCurrentColor(activity.getColorForSoList().get(4));
				mInsertframId =4;
			}
			if (decodeData.getCurrentColorIndex() == 2 || decodeData.getCurrentColorIndex() == 3 || decodeData.getCurrentColorIndex() == 4) {
				//第二、三、四个闪屏时的第一帧图片，需要将state设置成1
				if (currentColorIndex != decodeData.getCurrentColorIndex()) {
					state = 1;
					FLogUtil.printLog("**************二三四第一帧,需要将state设置成1 ," + state);
				} else {
					state = 4;
					FLogUtil.printLog("**************第二、三、四个闪屏时的非第一帧，需要将state设置成4, " + state);
//					setPicReturn();
				}
				if(decodeData.getCurrentColorIndex() ==2){
					decodeData.setCurrentColor(activity.getColorForSoList().get(1));
					mInsertframId =1;
				}
				if(decodeData.getCurrentColorIndex() ==3){
					decodeData.setCurrentColor(activity.getColorForSoList().get(2));
					mInsertframId =2;
				}
				if(decodeData.getCurrentColorIndex() ==4){
					decodeData.setCurrentColor(activity.getColorForSoList().get(3));
					mInsertframId =3;
				}
			}
		}
		currentColorIndex = decodeData.getCurrentColorIndex();
		return state;
	}

	/**
	 * 添加返回的图片
	 */
	private void setPicReturn() {
		final AEFaceInfo fullFrameInfo = faceInfo.clone();
		final AEFaceInfo algorithmInfo = faceInfo.clone();
		final int picIndex = currentColorIndex - 1;
		float frameBlur = Float.MAX_VALUE;
		float frameEyeOpen = -1.0f;
		boolean currentFrameHasFace = true;
		try {
			if (activity.getAliveMode() == AEFaceParam.ALIVEMODE_LIGHT) {
				// takeRect 可能来自前几帧；提交用正脸照必须基于当前原始帧重新检测，避免保存无人脸画面。
				Rect[] currentRects = AEFaceDetect.getInstance().AEYE_FaceDetect(
						fullFrameInfo.faceArr, fullFrameInfo.width, fullFrameInfo.height);
				currentFrameHasFace = currentRects != null && currentRects.length == 1
						&& isValidNativeRect(fullFrameInfo, currentRects[0]);
				if (currentFrameHasFace) {
					fullFrameInfo.imgRect = new Rect(currentRects[0]);
				}
			}
			if (currentFrameHasFace && isValidNativeRect(fullFrameInfo, fullFrameInfo.imgRect)) {
				float[] quality = AEFaceAlive.getInstance().AEYE_Alive_QualityLight(
						fullFrameInfo.faceArr, fullFrameInfo.width, fullFrameInfo.height,
						fullFrameInfo.imgRect);
				if (quality != null) {
					frameBlur = AEFaceAlive.getInstance().AEYE_Alive_Quality_Blur(quality);
					frameEyeOpen = AEFaceAlive.getInstance().AEYE_Alive_Quality_EyeOpen(quality);
				}
			}
		} catch (Exception e) {
			currentFrameHasFace = false;
			Log.w(TAG, "color full-frame quality error: " + e.getMessage());
		}
		final boolean captureFullFrame = currentFrameHasFace;
		final float fullFrameBlur = frameBlur;
		final float fullFrameEyeOpen = frameEyeOpen;
		mPictureExecutor.execute(new Runnable() {
			@Override
			public void run() {
				if (activity.getAliveMode() == AEFaceParam.ALIVEMODE_LIGHT && captureFullFrame) {
					Bitmap fullBitmap = null;
					try {
						fullBitmap = MBitmapUtil.getFull640(fullFrameInfo);
						PictureManagerUtilsLight.getPictureManager().addColorFullPicture(
								fullBitmap, fullFrameBlur, fullFrameEyeOpen);
					} catch (Exception e) {
						Log.e(TAG, "captureColorFullPicture error: " + e.getMessage());
					} finally {
						if (fullBitmap != null && !fullBitmap.isRecycled()) {
							fullBitmap.recycle();
						}
					}
				} else if (activity.getAliveMode() == AEFaceParam.ALIVEMODE_LIGHT) {
					Log.w(TAG, "skip color full-frame: no single face in current frame");
				}
				FLogUtil.printLog("add pic curNum : " + PictureManagerUtilsLight.getPictureManager().getCurNum());
				PictureManagerUtilsLight.getPictureManager().addOnePictureInfo(algorithmInfo, picIndex);
			}
		});
	}

	/**
	 * 阻塞当前（解码）线程，直到 mPictureExecutor 中已提交的图片采集任务全部完成。
	 * setPicReturn 把人脸框写入与 JPEG/SM4 压缩放到单线程池异步执行，而成功回调
	 * finishLightAliveSuccessful 会立刻读取 getFaceRect / getJsonString；若不等待，
	 * m_picNum 可能仍为 0（尤其反复过近作废后快速重采），导致越界崩溃或组包不完整。
	 * 解码线程是后台线程，短暂阻塞不会引发 ANR。
	 */
	private void waitForPictureTasks() {
		try {
			mPictureExecutor.submit(() -> {
			}).get(5, TimeUnit.SECONDS);
		} catch (Exception e) {
			Log.w(TAG, "waitForPictureTasks interrupted: " + e.getMessage());
		}
	}

	void destroy() {
		mPictureExecutor.shutdownNow();
	}

	public static Bitmap rawByteArray2RGBABitmap2(byte[] data, int width, int height, int direction) {
		int imageSize = 1;
		int frameSize = width * height;
		int[] rgba = null;
//		if (width <= 960 && height <= 960) {
			rgba = new int[frameSize];
			imageSize = 0;
//		} else {
//			rgba = new int[frameSize / 4];
//			imageSize = 1;
//		}

		ComplexUtil.getInstance().YUVToBitmapR(data, rgba, width, height, imageSize, direction);
		Bitmap bmp = null;
		if (imageSize == 0) {
			if (direction != 90 && direction != -90) {
				bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
				bmp.setPixels(rgba, 0, width, 0, 0, width, height);
			} else {
				bmp = Bitmap.createBitmap(height, width, Bitmap.Config.ARGB_8888);
				bmp.setPixels(rgba, 0, height, 0, 0, height, width);
			}
		} else if (imageSize == 1) {
			if (direction != 90 && direction != -90) {
				bmp = Bitmap.createBitmap(width / 2, height / 2, Bitmap.Config.ARGB_8888);
				bmp.setPixels(rgba, 0, width / 2, 0, 0, width / 2, height / 2);
			} else {
				bmp = Bitmap.createBitmap(height / 2, width / 2, Bitmap.Config.ARGB_8888);
				bmp.setPixels(rgba, 0, height / 2, 0, 0, height / 2, width / 2);
			}
		}

		return bmp;
	}

	/** 环境是否过暗：优先系统光照传感器，无传感器时用整帧图像亮度判定兜底 */
	private boolean isAmbientDark() {
		Boolean sensorDark = activity.getSensorDarkState();
		return sensorDark != null ? sensorDark : mAmbientProbe.isDark();
	}

	/** 环境是否过亮：优先系统光照传感器（强阳光等），无传感器时由人脸亮度质量判定兜底 */
	private boolean isAmbientBright() {
		Boolean sensorBright = activity.getSensorBrightState();
		return sensorBright != null && sensorBright;
	}

	/**
	 * 闪光开始前做环境光判定（纯炫彩与动作+炫彩通用）。
	 * 闪光开始后屏幕亮度持续变化，无法判定环境光，不再检测。
	 */
	private boolean blockIfLightAbnormal(AEFaceInfo info, Rect face) {
		if (activity.isLightFlashStarted()
				|| AEFacePack.getInstance().isQualityOff()) {
			return false;
		}
		if (info.grayByteA == null || face == null) {
			return false;
		}
		boolean inOval = isFaceInGuideOval(face, info.width, info.height);
		// 整帧背景确认过暗时优先按过暗处理：屏幕补光会把脸照亮，
		// 此时人脸区域判出的 OK/BRIGHT 都不可信
		if (isAmbientDark()) {
			if (inOval) {
				// 整帧环境光独立于预览曝光，不走 2s 宽限，立即提示
				activity.notifyLightAbnormal(AEFaceQuality.QUALITY_DARK, true, true);
				return true;
			}
			// 未入框时保持现状，避免提示来回跳
			return false;
		}
		int q = AEFaceQuality.getInstance().AEYE_FaceQuality(
				info.grayByteA, info.width, info.height, face);
		if (q == AEFaceQuality.QUALITY_DARK || q == AEFaceQuality.QUALITY_BRIGHT) {
			// 人脸几何位置在椭圆内时直接放行提示，否则暗光下无法入框，提示死锁
			activity.notifyLightAbnormal(q, inOval, true);
			return true;
		}
		activity.notifyLightNormal();
		return false;
	}

	private void elseProcess(AEFaceInfo faceInfo, boolean haveFace) {
		faceCount = 0;
		faceInfo.imgRect = null;
		mLastFaceFar = false;
		mFarFlipCount = 0;
		if (cfgShowRect) {
			activity.getLightHandler().sendMessage(activity.getLightHandler().
					obtainMessage(IDConstants.id_draw_faceRect, faceInfo.width, faceInfo.height, null));
		}
		if (haveFace) {
			activity.notifyOutOfFrameHint("aeye_quality_out");
			activity.showFaceOut(false);
		} else if ((loseCount++) == CfgLoseFace && activity.getDecodeStatus()
				&& (!AEFacePack.getInstance().isAliveOff() || activity.isSilentAliveMode())) {
			activity.notifyOutOfFrameHint("aeye_quality_out");
			activity.showNoFace();
		}
	}

	/**
	 * 人脸过小滞回：进入「请靠近一点」用较严阈值，离开用较宽阈值，并连续多帧确认。
	 */
	private boolean isFaceTooFar(int faceWidth) {
		int enter = 260;
		int leave = 270;
		boolean wantFar = faceWidth < (mLastFaceFar ? leave : enter);
		if (wantFar == mLastFaceFar) {
			mFarFlipCount = 0;
			return mLastFaceFar;
		}
		mFarFlipCount++;
		int need = wantFar ? FAR_ENTER_FRAMES : FAR_LEAVE_FRAMES;
		if (mFarFlipCount >= need) {
			mLastFaceFar = wantFar;
			mFarFlipCount = 0;
		}
		return mLastFaceFar;
	}

	/**
	 * 完整人脸是否位于引导区域（滞回）：
	 * 中心点与边缘范围联合判断，避免圆形四角包含过严，也避免仅凭中心点放行半张脸。
	 */
	private boolean isFaceInGuideOval(Rect face, int imgW, int imgH) {
		if (face == null || imgW <= 0 || imgH <= 0 || face.width() <= 0 || face.height() <= 0) {
			mLastInGuideOval = false;
			return false;
		}
		float cx = imgW / 2f;
		float cy = imgH / 2f;
		float dx = face.centerX() - cx;
		float dy = face.centerY() - cy;
		float minSide = Math.min(imgW, imgH);
		float centerR = minSide * (mLastInGuideOval ? 0.54f : 0.42f);
		float edgeR = minSide * (mLastInGuideOval ? 0.58f : 0.50f);
		float tolerance = minSide * 0.06f;
		boolean motionLight = activity.getAliveMode() == AEFaceParam.ALIVEMODE_MOTION_LIGHT;
		// 动作+炫彩参考纯动作：直接按人脸矩形边界判断，不额外上延额头，也不再叠加中心圆限制。
		// 纯炫彩保留完整入框的严格判定。
		float top = motionLight ? face.top : face.top - face.height() / 6f;
		boolean centerInside = motionLight || dx * dx + dy * dy <= centerR * centerR;
		boolean edgesInside = face.left >= cx - edgeR - tolerance
				&& face.right <= cx + edgeR + tolerance
				&& top >= cy - edgeR - tolerance
				&& face.bottom <= cy + edgeR + tolerance;
		mLastCenterInside = centerInside;
		mLastEdgesInside = edgesInside;
		mLastInGuideOval = centerInside && edgesInside;
		return mLastInGuideOval;
	}

	/**
	 * 人脸过近滞回：中心在框内但四边超出，说明脸太大（贴太近），提示「请离远一点」。
	 * 与「未对齐/出框」区分开，后者仍提示「请将脸移入框内」。
	 */
	/** 人脸是否贴太近：双阈值滞回（进入更靠近，退出更迟钝），避免临界抖动。 */
	private boolean isFaceCloseSize(Rect face, int imgW, int imgH) {
		if (face == null || face.width() <= 0 || imgW <= 0 || imgH <= 0) {
			return false;
		}
		float minSide = Math.min(imgW, imgH);
		float rate = minSide / (float) face.width();
		return mLastFaceNear ? rate < NEAR_LEAVE_RATE : rate < NEAR_ENTER_RATE;
	}

	/** 脸相对画面是否已大到影响 mask 判定（近距离强闪光下 mask 会虚高）。 */
	/** 每个闪光色留一张整帧照片用于比对，名字 flash_1~5.jpg，每轮每色只存一次。 */
	private void recordColorFrame(int colorIndex) {
		if (colorIndex < 0 || colorIndex >= mColorFrameSaved.length) {
			return;
		}
		if (mColorFrameSaved[colorIndex]) {
			return;
		}
		mColorFrameSaved[colorIndex] = true;
		try {
			LightCaptureRecorder.saveColorFrame(activity.getApplicationContext(),
					faceInfo.faceArr, faceInfo.width, faceInfo.height, colorIndex);
		} catch (Throwable t) {
			Log.e(TAG, "recordColorFrame failed: " + t);
		}
	}

	private void resetColorFrameSaved() {
		for (int i = 0; i < mColorFrameSaved.length; i++) {
			mColorFrameSaved[i] = false;
		}
	}

	private boolean isFaceTooLargeForMask(Rect face, int imgW, int imgH) {		if (face == null || face.width() <= 0 || imgW <= 0 || imgH <= 0) {
			return false;
		}
		float minSide = Math.min(imgW, imgH);
		return minSide / (float) face.width() < MASK_SKIP_NEAR_RATE;
	}

	private boolean confirmFaceTooNear(boolean wantNear) {
		if (wantNear == mLastFaceNear) {
			mNearFlipCount = 0;
			return mLastFaceNear;
		}
		mNearFlipCount++;
		// 退出比进入更迟钝：距离临界时避免「过近↔出框」快速来回切
		int need = wantNear ? NEAR_ENTER_FRAMES : NEAR_LEAVE_FRAMES;
		if (mNearFlipCount >= need) {
			mLastFaceNear = wantNear;
			mNearFlipCount = 0;
		}
		return mLastFaceNear;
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

	private int facePosition(Rect rect, int width, int height) {
		ENV_COUNT_MAX = 4;
		int result = envLast;
		Rect face = new Rect(rect);
		face.top = rect.top - rect.height()/6;
		float minX = width/20;
		float maxX = width - minX;
		float minY = height/5;
		float maxY = height - minY;

		int min = (height > width)? width: height;
		float rate = (float)min / (float)rect.width();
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
		} else */if (face.left < minX || face.right > maxX ||
				face.top < minY || face.bottom > maxY || rate < 1.1) {
			if (activity.getLightHandler().getCurPos() == AEFaceAlive.POSE_MOUTH_OPEN ||
					face.top < (minY / 2) || face.bottom > maxY + (minY / 2) || rate < 1.1) {
				ENV_COUNT_MAX = 2;
			} else {
				ENV_COUNT_MAX = 6;
			}
			if (envDelay(RecognizeActivity.QUALITY_OUT)) {
				result = RecognizeActivity.QUALITY_OUT;
				envLast = RecognizeActivity.QUALITY_OUT;
			}
		} else {
			if (activity.getLightHandler().isSideFaceing()) {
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
		return result;
	}

//	private void startDelay(long time) {
//		delayAlive = true;
//		if (activity.getLightHandler().getCurSide() > 1) {
//			activity.showPoseSuccessMsg(true);
//		}
//		postDelayed(new Runnable() {
//
//			@Override
//			public void run() {
//				delayAlive = false;
//				if (activity.getLightHandler().getCurSide() > 1) {
//					activity.showPoseSuccessMsg(false);
//				}
//			}
//		}, time);
//	}

	private void checkAgain() {
		Message message = Message.obtain(activity.getLightHandler(),
				IDConstants.id_decode_failed);
		message.arg1 = RecognizeActivity.getCurrentIndex();
		message.arg2 = RecognizeActivity.getColorForSo();
//		FLogUtil.printLog(" start check again ************" + RecognizeActivity.getColorForSo());
		message.sendToTarget();
//		FLogUtil.printLog(" start check send to target  ************" + RecognizeActivity.getColorForSo());
	}


	public static void saveBitmap(Bitmap bitmap,String name) {
		FileOutputStream fileOutput = null;
		BufferedOutputStream bOutputStream = null;

		try {
			String dir = Environment.getExternalStorageDirectory().getPath() + "/FaceCollect";
			File dirFile = new File(dir);
			if (!dirFile.exists()) {
				dirFile.mkdir();
			}

			if (bitmap != null) {
				File file = new File(dir + "/" + name + ".jpg");
				if (!file.exists()) {
					file.createNewFile();
				}

				fileOutput = new FileOutputStream(file);
				bOutputStream = new BufferedOutputStream(fileOutput);
				bitmap.compress(Bitmap.CompressFormat.PNG, 30, bOutputStream);
				bOutputStream.flush();
			}
		} catch (Exception var15) {
		} finally {
			try {
				if (bOutputStream != null) {
					bOutputStream.close();
					if (fileOutput != null) {
						fileOutput.close();
					}
				}
			} catch (Exception var14) {
			}

		}

	}
}
