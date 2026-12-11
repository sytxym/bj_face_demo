package com.aeye.face.view;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.AnimationDrawable;
import android.graphics.drawable.Drawable;
import android.hardware.Camera;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.provider.Settings;
import android.os.PowerManager;
import android.os.PowerManager.WakeLock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.TranslateAnimation;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.aeye.android.config.ConfigData;
import com.aeye.android.uitls.BitmapUtils;
import com.aeye.android.uitls.VoicePlayer;
import com.aeye.aeyelib.AEyeLightAlive;
import com.aeye.face.AEFaceInterface;
import com.aeye.face.AEFacePack;
import com.aeye.face.AEFaceParam;
import com.aeye.face.callback.AEFaceCallbackHelper;
import com.aeye.face.callback.FaceUniResultCodes;
import com.aeye.face.ui.FaceImmersiveStatusBar;
import com.aeye.face.config.FaceActionConfig;
import com.aeye.face.config.FaceActionConfigManager;
import com.aeye.face.config.IDConstants;
import com.aeye.face.camera.PreviewFrameCache;
import com.aeye.face.camera.CameraConfig;
import com.aeye.face.camera.CameraManager;
import com.aeye.face.camera.CameraManagerLight;
import com.aeye.face.camera.CaptureActivityHandler;
import com.aeye.face.camera.CaptureActivityHandlerLight;
import com.aeye.face.lightView.BitmapView;
import com.aeye.face.lightView.CheckFaceView;
import com.aeye.face.uitls.AmbientLightSensor;
import com.aeye.face.uitls.AudioUtils;
import com.aeye.face.uitls.ColorInfo;
import com.aeye.face.uitls.DataUtil;
import com.aeye.face.uitls.DeviceRiskGuard;
import com.aeye.face.uitls.DeviceRootGuard;
import com.aeye.face.uitls.DeviceSafeCheckUtils;
import com.aeye.face.uitls.FaceNoticeDialog;
import com.aeye.face.uitls.UsbDeveloperModeGuard;
import com.aeye.face.uitls.FLogUtil;
import com.aeye.face.uitls.FileUtil;
import com.aeye.face.uitls.MLog;
import com.aeye.face.uitls.PictureManagerUtils;
import com.aeye.face.uitls.PictureManagerUtilsLight;
import com.aeye.face.uitls.LightCaptureRecorder;
import com.aeye.face.uitls.SMUtil;
import com.aeye.face.verify.FaceUserInfo;
import com.aeye.face.api.model.FaceIdentResult;
import com.aeye.face.verify.FaceVerifyLogManager;
import com.aeye.face.verify.FaceVerifyManager;
import com.aeye.face.verify.FaceVerifySession;
import com.aeye.face.verify.QrRecordStatus;
import com.aeye.face.verify.QrRecordStatusManager;
import com.aeye.sdk.AEFaceAlive;
import com.aeye.sdk.AEFaceDetect;
import com.aeye.sdk.AEFaceQuality;
import com.aeye.sdk.AEFaceUnhack;
import com.aeye.sm.SMCipherCaculater;
import com.sdk.core.BuildConfig;
import com.sdk.core.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class RecognizeActivity extends Activity implements
        SurfaceHolder.Callback {
    public static final String TAG = RecognizeActivity.class.getSimpleName();
    /** 超时标志 **/
    public static final int TIME_OUT = 0;
    /** 摄像头方向参数 Key **/
    public static final String CAMERA_DIRECTION = "Camera_Direction";
    /** 侧脸质量不合格标志 **/
    public static final int QUALITY_SIDE = 10;
    /** 人脸出框质量不合格标志 **/
    public static final int QUALITY_OUT = 20;

    /** 无人脸默认 20 秒并优先使用配置；多人脸和炫彩异常仍固定使用 20 秒 */
    private static final long NO_FACE_FAIL_DELAY_MS = 20000L;
    private static final int NO_FACE_FAIL_SEC = 20;

    /** 底部提示着色（与 {@link #showHint(String, int)} 的第二个参数对应） */
    public static final int HINT_COLOR_THEME = 0;
    public static final int HINT_COLOR_SUCCESS = 1;
    public static final int HINT_COLOR_ERROR = 2;
    /**
     * 顶部标题栏
     **/
    private TextView tvTop;
    /**
     * 验证提示、环境提示、遮挡提示
     **/
    private TextView tvCheckHint, tvEnvHint, tvMaskHint;
    //	private ImageView ivMovie;
    /** 人脸状态布局 **/
    private RelativeLayout faceStatus;
    /** 引导页面布局 **/
    private FrameLayout introduceView;
    /** 开始引导按钮 **/
    private TextView introduceBegin;
    /** 人脸检测框视图 **/
    private FaceView faceRect;
    /** 动作 10s / 出框 20s 倒计时 */
    private FaceCountdownController mCountdown;
    /** 返回按钮、倒计时数字图片、语音开关图片 **/
    private ImageView ivReturn, ivNumber, ivVoice;
    /**
     * 获取Activity 的 Handler, 用于处理相机与解码消息
     **/
    public CaptureActivityHandler handler;
    /** SurfaceView 是否已经准备好 **/
    private boolean hasSurface;
    /** 避免失败页重试与 surfaceCreated 并发 Camera.open */
    private volatile boolean mCameraOpenInFlight;
    /** 摄像头方向 (前置/后置) **/
    private int cameraDirection = -1;
    /** 保存摄像头信息的 SharedPreferences **/
    private SharedPreferences spCameraInfo;
    /**
     * 记录当前是否正在解码人脸
     **/
    private boolean isDecode = true;
    /** 是否已经返回结果 **/
    private boolean m_hasFinishReturn = false;
    /** Activity 是否已经结束 **/
    private boolean mFinish = false;
    /** USB 调试拦截：跳过相机初始化，确认后结束流程 */
    private boolean mUsbDebugBlocked;
    /** 保持屏幕唤醒的锁 **/
    WakeLock m_WakeLock = null;
    /** 人脸状态标志：-1无人脸，0不确定，1有人脸；解码线程写、主线程读 **/
    private volatile int mFaceOK = 0;
    /** 当前提示文本ID（质量/环境提示状态，与 {@link #mDisplayedCheckHintResId} 分离） **/
    int textId = -1;
    /** 已播过口令的动作 ID；出框再回框不重播，与纯动作一致。换动作时更新。 */
    private int mPlayedPoseVoiceId = Integer.MIN_VALUE;
    /** 出框/过远语音延迟播放，避免检测抖动时和动作口令打架 */
    private Runnable mQualityVoiceRunnable;
    /** 距离提示语音（过近/过远）独立延迟播放，避免被出框语音的取消逻辑吞掉 */
    private Runnable mDistanceVoiceRunnable;
    /** 距离语音去重：同一方向短时间内只播一次，避免逐帧重复回调叠音 */
    private boolean mDistanceVoicePlayed = false;
    private boolean mDistanceVoicePlayedNear = false;
    private long mDistanceVoicePlayedAt = 0L;
    /** 最近一次展示「请离远一点」的时间，用于极近距离人脸丢失时短暂保持该提示 */
    private long mLastFaceNearAt = 0L;
    /** 当前是否处于「请离远一点」状态（回框或切到过远时清除） */
    private volatile boolean mNearHintActive = false;
    /** 最近一次检测到过近（脸过大）的时间：用于刚贴近就丢失人脸时仍保持「请离远一点」 */
    private long mNearDetectedAt = 0L;
    /** 最近一次「有人脸→无人脸」的时间，用于极近距离丢脸时保持提示并防抖 */
    private long mFaceLostAt = 0L;
    private static final long NEAR_HINT_HOLD_ON_NO_FACE_MS = 5000L;
    /** {@link #tvCheckHint} 当前展示的 string 资源 id，用于避免重复 setText 闪烁 */
    private int mDisplayedCheckHintResId = 0;
    /** {@link #showHint(String, int)} 当前展示的文案 key，无人脸/太远是逐帧触发的，需要去重 */
    private String mDisplayedCheckHintKey = null;
    /** 非正脸提示展示期间，屏蔽出框和动作文案，避免互相覆盖 */
    private volatile boolean mFrontFaceHintShowing = false;
    /** 面部遮挡提示优先于其他检测提示 */
    private volatile boolean mFaceMaskHintShowing = false;
    /** 当前已播报的特殊提示文字，避免多人脸/遮挡提示逐帧重复播音 */
    private int mSpecialVoiceHintResId = 0;
    /** 当前语音ID **/
    int curVoice = 0;

    /** 语音是否开启 **/
    private boolean voiceTriggle = false;
    /** 人脸是否已经显示 **/
    private boolean faceDisplayed = false;
    /** 计数器 **/
    int count = 1;

    /** 是否显示引导页 **/
    private boolean introduceTriggle = false;
    /** 是否需要采集 **/
    private boolean collect = true;
    /** 是否是 Android 6.0 及以上系统 **/
    boolean isUpAndroid6 = true;

    /** 扫描环动画（蓝弧旋转 / 成功填充），绘制在 {@link ScanRingOverlayView} */
    private ScanRingAnimator mScanRing;
    /** 是否启用扫描环圆外白底遮罩（竖屏白底模式） */
    private boolean mRingHoleUiEnabled;
    /** 定格最后一帧预览 **/
    private ImageView ivPreviewFreeze;
    /** 提交核验：冻帧圆形遮罩 + loading */
    private View faceSubmitOverlay;
    private ProgressBar pbSubmitLoading;
    private boolean mPreviewFrozen;
    private Bitmap mFrozenPreviewBitmap;
    /** 失败详情 / 成功跳转倒计时提示 **/
    private TextView tvFailDetail;
    /** 结果态人物图标（ic_person_defalut + 角标） */
    private View faceResultIconWrap;
    private ImageView ivResultBadge;
    /** 预览下方 tip 列（标题、详情、动作倒计时） */
    private View faceTipColumn;
    /** 顶栏下方把取景整块下移的占位（取景层 / 文案层各一块，需同步显隐） */
    private View faceBlockTopGap;
    private View faceChromeBlockTopGap;
    /** 出结果后把标题/详情整体下移的占位 */
    private View faceResultTopGap;
    /** 失败/超时底部按钮区 */
    private View faceFailActions;
    /** 失败重试按钮 **/
    private Button btnFailRetry;
    /** 失败其他方式按钮 **/
    private Button btnFailOther;
    /** 提示文本 **/
    private TextView tvHint;

    /** 成功页倒计时结束后回调关闭：在 onDestroy 中移除 */
    private Runnable mSuccessFinishRunnable;
    private int mSuccessRemainSec;
    /** 取景页内联成功态（人物图标 + 验证通过） */
    private boolean mInPlaceSuccessUi;
    /** 活体动作已完成，正在提交 / 轮询核验结果；此期间禁止返回 */
    private boolean mFaceVerifying;
    /** 核验成功后倒计时秒数，到 0 关闭页面 */
    private static final int SUCCESS_AUTO_FINISH_SEC = 3;
    private Runnable mVerifyTimeoutRunnable;
    /** 取景页内联失败/超时态（粉环 + 红色提示 + 底部按钮） */
    private boolean mInPlaceFailUi;
    private boolean mInPlaceFailIsTimeout;
    /** true=faceIdent 提交阶段失败；false=活体检测失败 */
    private boolean mInPlaceFailIsSubmit;
    /** 从后台回到取景：倒计时需从头开始，跳过 3-2-1 准备动画 */
    private boolean mResumeFromBackground;
    /** 进后台时正处于动作阶段（脸在框内），回来后继续当前动作而不是回到「正视摄像头」 */
    private boolean mPausedWhileInAction;
    /** 预览刚打开时曝光未稳，这段时间内不提示过暗/过亮 */
    private static final long LIGHT_CHECK_GRACE_MS = 2000L;
    /** 未开始预览前不允许环境光提示；startRecog 后为 now+grace */
    private long mLightCheckAfterElapsedMs = Long.MAX_VALUE;
    private long mNoFaceSinceElapsedMs = -1L;
    private Runnable mNoFaceFailRunnable;
    /** 多人脸等待起始时间；解码线程会读，需可见跨线程 */
    private volatile long mMultiFaceSinceElapsedMs = -1L;
    private volatile boolean mWaitingMultiFace;
    /** 环境光过暗/过亮等待中 */
    private volatile boolean mWaitingLightAbnormal;
    /** {@link AEFaceQuality#QUALITY_DARK} / {@link AEFaceQuality#QUALITY_BRIGHT}，0 表示无 */
    private volatile int mLightAbnormalQuality;
    private volatile long mLightAbnormalSinceElapsedMs = -1L;
    /** 是否已上报二维码终态（4 未通过 / 2 异常退出）；提交成功只置位、不上报 status=5 */
    private boolean mQrRecordFinalized;
    /** 本会话动作活体未通过次数；满 3 次上报 status=4 + failedType=1 */
    private int mLivenessFailCount;
    /** 「重新核验」点击次数；超过 3 次弹出温馨提示，不再重试 */
    private static final int MAX_FAIL_RETRY_CLICKS = 3;
    private int mFailRetryClickCount;

    // ========== 炫彩活体（LIGHT / MOTION_LIGHT）运行时状态 ==========
    /** 用于界面颜色变换成功后颜色值设置，此颜色值用于传入 so */
    public static final int MSG_CODE_COLOR_INDEX_UPDATE = 1021;
    public static final int MSG_CODE_AUDIO_DELAY = 1022;
    public static final int MSG_CODE_PREPARE_DELAY = 1023;
    private static final int MSG_CODE_START = 1001;
    private static final int MSG_CODE_UPDATE = 1005;
    private static final int MSG_CODE_SAVE = 1007;
    private static final int MSG_CODE_END = 1010;
    private static final int MSG_CODE_FINISH = 1020;

    public CaptureActivityHandlerLight lightHandler;
    private CheckFaceView faceBgView;
    private List<ColorInfo> colorInfoList = new ArrayList<>();
    private ArrayList<Integer> colorForSoList = new ArrayList<>();
    private volatile int currentR, currentG, currentB;
    private volatile boolean isSave = false;
    private volatile boolean isAeyeLightInit = false;
    /** 炫彩 AliveInit 正在子线程执行，避免 surface 回调重复触发 */
    private volatile boolean mLightInitInFlight = false;
    private long startRecogTime = 0;
    private String lastShowMessage = "";
    private String mPendingLightJson;
    /** 当前「丢脸/人脸过小」事件是否已重置过色序，配合解码线程的逐帧回调做去重 */
    private volatile boolean mLightSeqResetDone = false;
    /**
     * 闪光被出框/遮挡打断后，native 内残留已插入的帧，需要 Destroy + 重新 Init 才能从头采集。
     * 仅「闪光已启动」时 pause 才置位，回框后 begin 消费并重建 native，避免 getImage 因插入太多图片失败。
     */
    private volatile boolean mLightNativeDirty = false;
    /** 0 未知 / 1 在圆框内 / -1 出圆框，避免每帧重置 10 秒/20 秒 */
    private int mGuideOvalState = 0;
    /** 页面已展示的入/出框态，滞后于 {@link #mGuideOvalState}，用于防抖 */
    private int mDisplayedGuideState = 0;
    private Runnable mGuideUiRunnable;
    /** 已排队的防抖方向：true 入框 / false 出框 */
    private Boolean mPendingGuideUiIn;
    private String mPendingOutHintKey;
    /** 出框文案实际展示时间，避免「靠近」与「移入框内」每帧对打 */
    private long mOutHintAppliedAt;
    private static final long OUT_HINT_SWITCH_MS = 900L;
    private static final long GUIDE_LEAVE_UI_DELAY_MS = 700L;
    private static final long GUIDE_ENTER_UI_DELAY_MS = 500L;
    /** 过远需稳定后再切，避免与动作 10s 来回跳 */
    private static final long FAR_UI_HOLD_MS = 350L;
    private Runnable mPendingFarUiRunnable;
    /** 待应用的距离提示方向：true=过近（请离远一点），false=过远（请靠近一点） */
    private volatile boolean mPendingFaceNear = false;
    /** 炫彩色光序列是否已启动（纯炫彩需检测到人脸后再启动，避免帧与色序错位） */
    private volatile boolean mLightFlashStarted = false;
    /** 纯炫彩：人脸稳定后再延迟启动色光，避免入框瞬间就开始闪光 */
    private static final long LIGHT_FLASH_SETTLE_MS = 600L;
    /** 延迟启动色光是否已排队；解码线程逐帧调用，必须幂等，否则每帧重排会导致永远等不到 */
    private volatile boolean mBeginFlashScheduled = false;

    public static volatile int currentIndex;
    public static volatile int colorForSo;
    public static volatile boolean isRecord = false, isGetLastBitmap = false;
    public static boolean isFinish = false;
    public static int isChangeColor = 0;
    public static int screenWidth = 0;
    public static int screenHeight = 0;
    public final static int mPreviewWidth = 1080;
    public final static int mPreviewHeight = 1920;
    /**
     * 单个炫彩色光持续时间（毫秒）。原 1000ms 观感偏长，缩短一半。
     * 白/彩1/彩2/彩3/黑共 5 屏，闪光总时长随之减半。
     */
    private static int splitTime = 500;
    /**
     * 切换下一颜色前，当前颜色至少累计的解码帧数。
     * 原 15 帧按 1000ms/30fps 估算；时长减半后同步减半，
     * 否则这个门槛会把每色实际停留时间又拉长到 800ms 左右。
     */
    private static final int MIN_FRAMES_PER_COLOR = 8;
    private static int[] picNumber = new int[6];
    private static boolean isFirstHasFace = false;
    private static int aliveMode = AEFaceParam.ALIVEMODE_MOTION;
    private static int pose = AEFaceAlive.POSE_EYE_BLINK;
    /** CheckFaceView 读取的人脸状态镜像 */
    private static int sFaceOK = 0;

    public static int getSplitTime() {
        return splitTime;
    }

    public static int getCurrentIndex() {
        return currentIndex;
    }

    public static int getColorForSo() {
        return colorForSo;
    }

    public ArrayList<Integer> getColorForSoList() {
        return colorForSoList;
    }

    public static int getPicNumber(int key) {
        if (key < picNumber.length) {
            return picNumber[key];
        }
        return 0;
    }

    public static void addPicNumber(int currentColor, int mPicCount) {
        Log.e(TAG, "addPicNumber****************count : " + mPicCount + " index : " + currentColor);
        if (currentColor >= 0 && currentColor < picNumber.length) {
            picNumber[currentColor] = mPicCount;
        }
    }

    public static void clearPicNumber() {
        for (int i = 0; i < 6; i++) {
            picNumber[i] = 0;
        }
    }

    public static boolean isIsFirstHasFace() {
        return isFirstHasFace;
    }

    public static void setIsFirstHasFace(boolean isFirstHasFace) {
        RecognizeActivity.isFirstHasFace = isFirstHasFace;
    }

    public static int getAliveMode() {
        return aliveMode;
    }

    public static void setAliveMode(int aliveMode) {
        RecognizeActivity.aliveMode = aliveMode;
    }

    public static int getPose() {
        return pose;
    }

    public static void setPose(int pose) {
        RecognizeActivity.pose = pose;
    }

    public static int getmFaceOK() {
        return sFaceOK;
    }

    public long getStartRecogTime() {
        return startRecogTime;
    }

    public CaptureActivityHandlerLight getLightHandler() {
        return lightHandler;
    }

    /** 炫彩色光序列是否正在进行（供解码线程判断是否可采集） */
    public boolean isLightFlashStarted() {
        return mLightFlashStarted;
    }

    public boolean isLightAliveMode() {
        return aliveMode == AEFaceParam.ALIVEMODE_LIGHT
                || aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT;
    }

    public boolean isSilentAliveMode() {
        return aliveMode == AEFaceParam.ALIVEMODE_SILENT;
    }

    /**
     * Activity 生命周期 onCreate
     * 初始化视图、绑定控件、获取配置参数并初始化摄像头管理
     */
    @Override
    public void onCreate(Bundle savedInstanceState) {
        FaceImmersiveStatusBar.install(this);
        super.onCreate(savedInstanceState);
        // 不使用 FLAG_SECURE：华为 SurfaceView + Choreographer 会泄漏/重复拆除
        // sync barrier，表现为检测页卡死无法返回，或
        // IllegalStateException: synchronization barrier token has already been removed。
        if(AEFacePack.getInstance().isLand()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }else{
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        setContentView(R.layout.aeye_recognize);
        FaceImmersiveStatusBar.bindToolbar(this,
                findViewById(R.id.face_toolbar),
                findViewById(R.id.face_toolbar_gap),
                findViewById(R.id.face_chrome_toolbar_gap));

//        if (UsbDeveloperModeGuard.shouldBlock(this)) {
//            mUsbDebugBlocked = true;
//            mFinish = true;
//            UsbDeveloperModeGuard.showBlockDialogAndExit(this, () ->
//                    finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE,
//                            getString(R.string.aeye_usb_debug_block_message)));
//            return;
//        }
//        if (DeviceRootGuard.shouldBlock(this)) {
//            mUsbDebugBlocked = true;
//            mFinish = true;
//            DeviceRootGuard.showBlockDialogAndExit(this, () ->
//                    finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE,
//                            getString(R.string.face_fail_device_unsafe_detail)));
//            return;
//        }
//        String riskReason = DeviceRiskGuard.findBlockReason(this);
//        if (!TextUtils.isEmpty(riskReason)) {
//            mUsbDebugBlocked = true;
//            mFinish = true;
//            DeviceRiskGuard.showBlockDialogAndExit(this, riskReason, () ->
//                    finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE,
//                            getString(R.string.aeye_risk_block_message, riskReason)));
//            return;
//        }

        if (getIntent().hasExtra(AEFaceParam.ALIVEMODE)) {
            aliveMode = getIntent().getIntExtra(AEFaceParam.ALIVEMODE, AEFaceParam.ALIVEMODE_MOTION);
        }
        isGetLastBitmap = false;
        setIsFirstHasFace(false);
        faceBgView = findViewById(R.id.facebgview);
        if (isLightAliveMode()) {
            initColorFromServer();
            clearPicNumber();
        }

        introduceView = (FrameLayout) findViewById(R.id.introduceView);
        introduceBegin = (TextView) findViewById(R.id.introduceBegin);
        introduceBegin.setOnClickListener(new View.OnClickListener() {

            @Override
            public void onClick(View v) {
                prepareRecog();
                introduceView.setVisibility(View.GONE);
            }
        });
        /* 新版实名核身 UI：不再展示介绍页，直接进入取景 */
        introduceTriggle = false;
        introduceView.setVisibility(View.GONE);

        tvTop = (TextView) findViewById(R.id.tvTop);
        /** 认证期间的 提示 **/
        tvCheckHint = (TextView) findViewById(R.id.tvCheckHint);
        tvEnvHint = (TextView) findViewById(R.id.tvEnvHint);
        /** 3秒倒计时 **/
        ivNumber = (ImageView) findViewById(R.id.ivNumber);
//		ivMovie = (ImageView) findViewById(MResource.getIdByName(R.id.movies);
        ivVoice = (ImageView) findViewById(R.id.ivVoice);

//        ImageView ivPreviewMask = findViewById(R.id.ivPreviewMask);
//        if (ivPreviewMask != null) {
//            ivPreviewMask.setVisibility(View.GONE);
//        }

        faceStatus = (RelativeLayout) findViewById(R.id.faceStatus);
        if (AEFacePack.getInstance().isWhiteBackgroud() && !AEFacePack.getInstance().isLand()) {
//            faceStatus.setBackgroundResource(R.drawable.aeye_selector_bg_white);
        }
//        if(DeviceSafeCheckUtils.isDeviceUnSafe()){
//            String unSafeStr = getString(R.string.aeye_safetip);
//            showToast(unSafeStr);
//            /**start 临时注释20230717，在活体接口中上传风险标签*****/
//            finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE, "");
//            return;
//            /**end 临时注释20230717，在活体接口中上传风险标签*****/
//        }
//        boolean isSystemDebug =  DeviceSafeCheckUtils.checkSystemUser() || DeviceSafeCheckUtils.checkDeviceDebuggable();
//        if(  isSystemDebug) {
//            String str = "高危ROM";
//            finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE, "");
//            return;
//        }
        ivReturn = (ImageView) findViewById(R.id.ivReturn);

        faceRect = (FaceView) findViewById(R.id.faceRect);
        faceRect.setSuppressFaceRect(true);
        /** 认证倒计时 **/
        mCountdown = new FaceCountdownController(
                findViewById(R.id.tvRecogTimeCountdown),
                findViewById(R.id.tvActionCountdown),
                new CountdownHost());
        mCountdown.hide();

        mScanRing = new ScanRingAnimator(findViewById(R.id.scan_ring_overlay), this::isScanRingBlocked);
        ivPreviewFreeze = findViewById(R.id.iv_preview_freeze);
        faceSubmitOverlay = findViewById(R.id.face_submit_overlay);
        pbSubmitLoading = findViewById(R.id.pb_submit_loading);
        applySubmitOverlayCircleClip();
        mRingHoleUiEnabled = AEFacePack.getInstance().isWhiteBackgroud()
                && !AEFacePack.getInstance().isLand();
        mScanRing.setHoleMaskEnabled(mRingHoleUiEnabled);
        tvFailDetail = findViewById(R.id.tvFailDetail);
        faceResultIconWrap = findViewById(R.id.face_result_icon_wrap);
        ivResultBadge = findViewById(R.id.iv_result_badge);
        faceTipColumn = findViewById(R.id.face_tip_column);
        faceBlockTopGap = findViewById(R.id.face_block_top_gap);
        faceChromeBlockTopGap = findViewById(R.id.face_chrome_block_top_gap);
        faceResultTopGap = findViewById(R.id.face_result_top_gap);
        faceFailActions = findViewById(R.id.face_fail_actions);
        btnFailRetry = findViewById(R.id.btn_fail_retry);
        btnFailOther = findViewById(R.id.btn_fail_other);
        tvHint = findViewById(R.id.tvHint);
        if (btnFailRetry != null) {
            btnFailRetry.setOnClickListener(v -> onInPlaceFailRetry());
        }
        if (btnFailOther != null) {
            btnFailOther.setOnClickListener(v -> handleUserExit());
        }

        spCameraInfo = getSharedPreferences(ConfigData.SP_CAMERA_INFO,
                Context.MODE_PRIVATE);

        int topColor = AEFacePack.getInstance().getTopColor();
        if (topColor == 0) {
            topColor = ContextCompat.getColor(this, R.color.face_theme_primary);
        }
        tvTop.setBackgroundColor(topColor);

        String title = AEFacePack.getInstance().getTitle();
        if (!TextUtils.isEmpty(title)) {
            tvTop.setText(title);
        } else {
            tvTop.setText(R.string.face_title);
        }
        tvCheckHint.setVisibility(View.GONE);
//        try {只用于测试速度
//            AssetManager assetManager = this.getAssets();
//            InputStream stearm =  assetManager.open("0000.jpg");
//            Bitmap bitmap = BitmapFactory.decodeStream(stearm);
//            long start = System.currentTimeMillis();
//            Log.e(TAG,"start "+start);
//            Rect[] rect = AEFaceDetect.getInstance().AEYE_FaceDetect(bitmap);
//            Log.e(TAG,"end detect "+System.currentTimeMillis());
//            AEFaceAlive.getInstance().AEYE_Alive_DetectVIS(BitmapUtils.getBitmapData(bitmap),bitmap.getWidth(),bitmap.getHeight(),rect[0],null);
//            Log.e(TAG,"end transfor "+System.currentTimeMillis());
//        } catch (IOException e) {
//            e.printStackTrace();
//        }
        CameraManager.init(getApplication());
        if (isLightAliveMode()) {
            CameraManagerLight.init(getApplication());
        }

        hasSurface = false;
        initData();
        m_hasFinishReturn = false;
        AEFacePack.getInstance().registerFaceFlowActivity(this);

        ivReturn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleUserExit();
            }
        });

        ivVoice.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (voiceTriggle) {
                    voiceTriggle = false;
                } else {
                    voiceTriggle = true;
                }
                updateVoice();
            }
        });

        if (!AEFacePack.getInstance().isOpenReturnButton()) {
            ivReturn.setVisibility(View.GONE);
        } else {
            ivReturn.setVisibility(View.VISIBLE);
        }

        mCountdown.setLegacyVisible(false);
        initVoice();
        tvMaskHint = findViewById(R.id.tvMaskHint);
        // 窗口亮度统一在 onStart 的 handleEntryBrightness 里按“默认最亮/手动优先”处理
        int versionCode = Build.VERSION.SDK_INT;
        // Android 6.0 同样使用倒计时上方的内联提示，仅更老的系统保留 Toast 兼容分支。
        if (versionCode < Build.VERSION_CODES.M) {
            isUpAndroid6 = false;
        }

        AEFacePack.getInstance().AEYE_Init(this);
        String sign = "E3A03D4A1586F6952F0E699344D0F4E2";
//        String data = "5468697320697320612074657374";
        String data = "b7ff10f411dee12488479e36f7912ed4";//8904231165912ba2eb84495043dc7452
//        byte[] sm4_encrypt = Base64.decode(data, 2);
//        String encrydata = "123456";
//        byte[] key = hexToBytes(sign);
//        byte[] sm4_encrypt = SMCipherCaculater.SM4_encrypt(key, encrydata.getBytes());
//        String sm4encrypt = SMUtil.bytesToHexString(sm4_encrypt);
//        Log.e(TAG,"sm4encrypt : "+sm4encrypt);
//
//
//        data = sm4encrypt;
//        byte[] imgData = SMCipherCaculater.SM4_decrypt(key, SMUtil.hexToBytes(data));
//        String sm4Decrypt = new String(imgData);
//        Log.e(TAG,"decrypt : "+sm4Decrypt);
//       String sm4Bitmap = FileUtil.readTxt("/sdcard/sm4.txt");
//        SMUtil.DataSM4Decode(sign,sm4Bitmap);
//        Bitmap bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test);
//        float score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score test =" + score);
//        bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test1);
//         score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score 1=" + score);
//        bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test2);
//        score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score 2=" + score);
//        bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test3);
//        score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score 3=" + score);
//        bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test4);
//        score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score 4=" + score);
//        bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.test5);
//        score = AEFaceUnhack.getInstance().AEYE_AliveUnhack_Detect(bitmap);
//        Log.d(TAG, "imageCheck score 5=" + score);



    Log.e(TAG,"version :  "+BuildConfig.versionName+", " );
        QrRecordStatusManager.update(QrRecordStatus.VERIFYING);
    }
    public static byte[] hexToBytes(String hexString) {
        if (hexString != null && hexString.length() != 0) {
            char[] hex = hexString.toCharArray();
            int length = hex.length / 2;
            byte[] rawData = new byte[length];

            for (int i = 0; i < length; ++i) {
                int high = Character.digit(hex[i * 2], 16);
                int low = Character.digit(hex[i * 2 + 1], 16);
                int value = high << 4 | low;
                if (value > 127) {
                    value -= 256;
                }
                rawData[i] = (byte) value;
            }
            return rawData;
        } else {
            return null;
        }
    }

    private static final int UI_MSG_HINT_SHOW = 1;
    private static final int UI_MSG_HINT_HIDE = UI_MSG_HINT_SHOW+1;
    private static final int UI_MSG_MESSAGE_BOX = UI_MSG_HINT_HIDE+1;
    private static final int UI_MSG_TIMEOUT_BOX = UI_MSG_MESSAGE_BOX+1;
    private static final int UI_MSG_TVENVHINT_SHOW = UI_MSG_TIMEOUT_BOX +1;
    private static final int UI_MSG_HINT_TEXT_SHOW = UI_MSG_TVENVHINT_SHOW +1;
    private static final int UI_MSG_TVENVHINT_HIDE = UI_MSG_HINT_TEXT_SHOW+1;
    private static final int UI_MSG_TIMEOUTCOUNT_SHOW = UI_MSG_TVENVHINT_HIDE+1;
    private static final int UI_MSG_FACESTATUS = UI_MSG_TIMEOUTCOUNT_SHOW+1;

    private Handler mUIHandler = new Handler() {
        @Override
        public void handleMessage(Message msg) {
            super.handleMessage(msg);
            switch (msg.what){
                case UI_MSG_HINT_SHOW:
                    if (mInPlaceFailUi || mInPlaceSuccessUi) {
                        break;
                    }
                    applyCheckHintText((int) msg.obj, msg.arg1);
                    break;
                case UI_MSG_HINT_TEXT_SHOW:
                    if (mInPlaceFailUi || mInPlaceSuccessUi) {
                        break;
                    }
                    String text = (String) msg.obj;
                    int hintColorKind = msg.arg1;
                    // 遮挡/正脸状态由解码线程按连续帧清理，不能因单帧出框消息强制清标志。
                    if ((mFaceMaskHintShowing && !"face_mask".equals(text))
                            || (!mFaceMaskHintShowing && "face_mask".equals(text))) {
                        break;
                    }
                    if ((mFrontFaceHintShowing && !"face_front".equals(text))
                            || (!mFrontFaceHintShowing && "face_front".equals(text))) {
                        break;
                    }
                    if ("aeye_camera_notice".equals(text)) {
                        break;
                    }
                    if ("aeye_quality_out".equals(text) || "quality_out".equals(text)
                            || "face_far".equals(text) || "face_near".equals(text)) {
                        hintColorKind = HINT_COLOR_THEME;
                        if (mWaitingMultiFace || mWaitingLightAbnormal) {
                            break;
                        }
                        if (shouldHoldOutOfFrameHint()) {
                            mPendingOutHintKey = text;
                            break;
                        }
                        if (shouldHoldOutHintSwitch(text)) {
                            mPendingOutHintKey = text;
                            break;
                        }
                    }
                    if (text != null && text.equals(mDisplayedCheckHintKey)
                            && tvCheckHint.getVisibility() == View.VISIBLE) {
                        int color = ContextCompat.getColor(RecognizeActivity.this,
                                hintColorResId(hintColorKind));
                        if (tvCheckHint.getCurrentTextColor() != color) {
                            tvCheckHint.setTextColor(color);
                        }
                        break;
                    }
                    mDisplayedCheckHintKey = text;
                    if (tvCheckHint.getVisibility() != View.VISIBLE) {
                        tvCheckHint.setVisibility(View.VISIBLE);
                    }
                    clearCheckHintLeadingIcon();
                    tvCheckHint.setTextColor(ContextCompat.getColor(RecognizeActivity.this,
                            hintColorResId(hintColorKind)));
                    int shownResId = 0;
                    switch (text) {
                        case "aeye_quality_out":
                        case "quality_out":
                            shownResId = R.string.aeye_quality_out;
                            tvCheckHint.setText(shownResId);
                            mOutHintAppliedAt = SystemClock.elapsedRealtime();
                            break;
                        case "face_far":
                            shownResId = R.string.aeye_face_far;
                            tvCheckHint.setText(shownResId);
                            mOutHintAppliedAt = SystemClock.elapsedRealtime();
                            break;
                        case "face_near":
                            shownResId = R.string.aeye_face_near;
                            tvCheckHint.setText(shownResId);
                            mOutHintAppliedAt = SystemClock.elapsedRealtime();
                            break;
                        case "face_mask":
                            shownResId = R.string.aeye_face_mask;
                            tvCheckHint.setText(shownResId);
                            textId = 0;
                            break;
                        case "face_front":
                            shownResId = R.string.aeye_face_front;
                            tvCheckHint.setText(shownResId);
                            break;
                        case "aeye_eye_blink":
                            shownResId = R.string.aeye_face_blick;
                            tvCheckHint.setText(shownResId);
                            break;
                        case "aeye_mouth":
                            shownResId = R.string.aeye_face_mouth;
                            tvCheckHint.setText(shownResId);
                            break;
                        case "keep":
                            tvCheckHint.setText("屏幕即将闪烁，请保持姿势不动");
                            shownResId = 0;
                            textId = 0;
                            break;
                        case "keep_face":
                            tvCheckHint.setText("请保持姿势不动");
                            shownResId = 0;
                            textId = 0;
                            break;
                        case "more_people":
                            shownResId = R.string.aeye_notice_morepeople;
                            tvCheckHint.setText(shownResId);
                            break;
                        case "light_dark":
                            shownResId = R.string.aeye_quality_dim;
                            tvCheckHint.setText(shownResId);
                            break;
                        case "light_bright":
                            shownResId = R.string.aeye_quality_bright;
                            tvCheckHint.setText(shownResId);
                            break;
                    }
                    if (shownResId == R.string.aeye_notice_morepeople
                            || shownResId == R.string.aeye_face_mask
                            || shownResId == R.string.aeye_face_front) {
                        if (mSpecialVoiceHintResId != shownResId) {
                            mSpecialVoiceHintResId = shownResId;
                            if (voiceTriggle) {
                                int voiceResId;
                                if (shownResId == R.string.aeye_notice_morepeople) {
                                    voiceResId = R.raw.aeye_multi;
                                } else if (shownResId == R.string.aeye_face_mask) {
                                    voiceResId = R.raw.aeye_occlusion;
                                } else {
                                    voiceResId = R.raw.aeye_face;
                                }
                                AudioUtils.playVoice(getApplication(), voiceResId);
                            }
                        }
                    } else {
                        mSpecialVoiceHintResId = 0;
                    }
                    mDisplayedCheckHintResId = shownResId;
                    if (shownResId != 0) {
                        textId = shownResId;
                    }
                    break;
                case UI_MSG_HINT_HIDE:
                    if (mFaceMaskHintShowing || mFrontFaceHintShowing) {
                        break;
                    }
                    mSpecialVoiceHintResId = 0;
                    tvCheckHint.setVisibility(View.GONE);
                    mDisplayedCheckHintResId = 0;
                    mDisplayedCheckHintKey = null;
                    break;
                case UI_MSG_MESSAGE_BOX:
                    noteLivenessFailForQrRecord();
                    showInPlaceFailUi(false, resolveLoseFaceFailDetail(), resolveLoseFaceFailCode());
                    break;
                case UI_MSG_TIMEOUT_BOX:
                    noteLivenessFailForQrRecord();
                    showInPlaceFailUi(false, getString(R.string.face_fail_action_no_face_detail),
                            FaceUniResultCodes.RESULT_ACTION_TIMEOUT);
                    break;
                case UI_MSG_TVENVHINT_SHOW:
                    break;
                case UI_MSG_TVENVHINT_HIDE:
                    if (tvEnvHint.getVisibility() == View.VISIBLE)
                        tvEnvHint.setVisibility(View.INVISIBLE);
                    break;
                case UI_MSG_TIMEOUTCOUNT_SHOW:
                    if(mUIHandler.hasMessages(UI_MSG_TIMEOUTCOUNT_SHOW)){
                        mUIHandler.removeMessages(UI_MSG_TIMEOUTCOUNT_SHOW);
                    }
//                    if(tvRecogTimeCountdown.getVisibility() !=View.VISIBLE && isUpAndroid6) {
//                        tvRecogTimeCountdown.setVisibility(View.VISIBLE);
//                    }

                    break;
                case UI_MSG_FACESTATUS:
                    boolean face = (boolean) msg.obj;
                    faceStatus.setEnabled(face);
                    if (face) {
                        cancelNoFaceFailTimer();
                    }
                    break;
            }
        }
    };

    /**
     * @param brightness
     */
    private void setWindowBrightness(int brightness) {
        final Window window = getWindow();
        if (window == null) {
            return;
        }
        // 避开 Choreographer.doTraversal 期间改窗口属性，否则华为上可能
        // removeSyncBarrier 时 token 已失效而崩溃。
        window.getDecorView().post(() -> {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.screenBrightness = brightness / 255.0f;
            window.setAttributes(lp);
        });
    }
    private void initVoice() {
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        if (AEFacePack.getInstance().isVoiceOff()) {
            voiceTriggle = false;
        } else {
            AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
            int volume = 0;
            if (audioManager != null) {
                volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            }
            voiceTriggle = volume != 0;
        }
        updateVoice();
    }

    private void updateVoice() {
        ivVoice.setActivated(voiceTriggle);
    }

    public boolean isVoiceOpen(){
        return  voiceTriggle;
    }

    /**
     * 初始化摄像头方向数据并保存到 SharedPreferences
     */
    private void initData() {
        /** 初始化使用摄像头ID */
        int cameraD = -1;
        if (Camera.getNumberOfCameras() == 1) {
            cameraD = 0;
        } else if (Camera.getNumberOfCameras() == 2) {
            cameraD = 1;
        } else {
            cameraD = 0;
        }

        cameraDirection = getIntent().getIntExtra(CAMERA_DIRECTION, cameraD);

        Editor editor = spCameraInfo.edit();
        editor.clear();
        editor.putInt(ConfigData.SP_CAMERA_DIRECTION, cameraDirection);
        editor.apply();
    }

    public void setDecodeStatus(boolean decode) {
        isDecode = decode;
    }

    public boolean getDecodeStatus() {
        return isDecode;
    }

    /**
     * 显示对应的活体动作提示文字和播放语音
     * @param id 动作ID (例如: 抬头, 低头, 摇头)
     * @param voice 是否播放语音
     * @param anim 是否显示动画(目前暂未使用)
     */
    public void showAlivePose(int id, boolean voice, boolean anim) {
        int audioId, hintResId;
        try {
            hintResId = resolvePoseHintTextId(id);
            audioId = resolvePoseHintAudioId(id);
        } catch (Exception e) {
            Log.e("AEYE", "m_Afd == null " + e.toString());
            return;
        }
        if (hintResId == 0 && audioId == 0) {
            return;
        }

        anim = true;
        if (hintResId != 0) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                applyCheckHintText(hintResId, HINT_COLOR_THEME);
            } else {
                Message msg = new Message();
                msg.what = UI_MSG_HINT_SHOW;
                msg.obj = hintResId;
                msg.arg1 = HINT_COLOR_THEME;
                mUIHandler.sendMessage(msg);
            }
        }

		
		/*ivMovie.setImageResource(animId);
		AnimationDrawable animationDrawable = (AnimationDrawable) ivMovie.getDrawable();
		if (AEFacePack.getInstance().isModelAllSide() &&
				AEFacePack.getInstance().isAliveOff()) {
			animationDrawable.setOneShot(true);
		}
		animationDrawable.start();*/
        if (voice && voiceTriggle && audioId != 0) {
            final Handler decodeCtl = isLightAliveMode() ? lightHandler : handler;
            if (decodeCtl != null) {
                if (decodeCtl instanceof CaptureActivityHandler) {
                    ((CaptureActivityHandler) decodeCtl).pauseDecode();
                } else if (decodeCtl instanceof CaptureActivityHandlerLight) {
                    ((CaptureActivityHandlerLight) decodeCtl).pauseDecode();
                }
                decodeCtl.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (decodeCtl instanceof CaptureActivityHandler) {
                            ((CaptureActivityHandler) decodeCtl).resumeDecode();
                        } else if (decodeCtl instanceof CaptureActivityHandlerLight) {
                            ((CaptureActivityHandlerLight) decodeCtl).resumeDecode();
                        }
                    }
                }, 300);
            }
            AudioUtils.playVoice(getApplication(), audioId, new MediaPlayer.OnCompletionListener() {

                @Override
                public void onCompletion(MediaPlayer mp) {
                    if (curVoice != 0 && isDecode) {
                        AudioUtils.playVoice(getApplication(), curVoice);
                    }
                }
            });
        }
    }

    public void stopTimer() {
        if (mCountdown != null) {
            mCountdown.stop();
        }
    }

    public void restartTimer(long timeout) {
        restartTimer(timeout, FaceCountdownController.ACTION);
    }

    private void restartTimer(long timeout, int kind) {
        if (mCountdown == null || !mCountdown.restart(timeout, kind)) {
            return;
        }
        if (kind == FaceCountdownController.ACTION && handler != null
                && AEFacePack.getInstance().isAliveOff()
                && AEFacePack.getInstance().isModelAllSide()) {
            if (!handler.startOneSide()) {
                mCountdown.stop();
                mUIHandler.sendEmptyMessage(UI_MSG_MESSAGE_BOX);
            }
        }
    }

    /** 纯动作、动作+炫彩的动作阶段才展示 10 秒入框倒计时 */
    private boolean shouldShowActionCountdown() {
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return false;
        }
        if (aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT) {
            return !mLightFlashStarted;
        }
        return aliveMode == AEFaceParam.ALIVEMODE_MOTION
                && !AEFacePack.getInstance().isAliveOff();
    }

    /** 动作 / 炫彩 / 动作+炫彩 / 静默：脸不在框内连续 20 秒则验证失败 */
    private boolean shouldUseOutOfFrameFail() {
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return false;
        }
        return canShowCountdownNumber();
    }

    /** 动作 10s、出框 20s（含炫彩、静默）都显示同一处倒计时 */
    private boolean canShowCountdownNumber() {
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return false;
        }
        if (isSilentAliveMode()) {
            return true;
        }
        if (AEFacePack.getInstance().isAliveOff()) {
            return false;
        }
        return aliveMode == AEFaceParam.ALIVEMODE_MOTION || isLightAliveMode();
    }

    private void hideActionCountdown() {
        if (mCountdown != null) {
            mCountdown.hide();
        }
    }

    /** 人脸入框：立刻取消 20 秒并恢复动作计时；文案等稳定后再切 */
    private void onFaceEnteredGuide() {
        cancelPendingFarUi();
        mGuideOvalState = 1;
        cancelNoFaceFailTimer();
        cancelMultiFaceFailTimer();
        faceDisplayed = true;
        mPendingOutHintKey = null;
        if (shouldShowActionCountdown()) {
            if (mDisplayedGuideState != 1) {
                mCountdown.setFrozen(true);
                hideActionCountdown();
                // 出框后再入框按产品重计 10s；尚未展示入框 UI 时先不启动，避免第一眼就是 9s
                if (mDisplayedGuideState == -1 || mCountdown.getActionRemainSec() <= 0) {
                    mCountdown.setActionRemainSec((int) AEFacePack.getInstance().getMotionTime());
                }
            } else {
                mCountdown.setFrozen(false);
                int sec = mCountdown.getActionRemainSec() > 0
                        ? mCountdown.getActionRemainSec()
                        : (int) AEFacePack.getInstance().getMotionTime();
                mCountdown.clearActionRemain();
                restartTimer(sec, FaceCountdownController.ACTION);
            }
        } else {
            stopTimer();
            hideActionCountdown();
        }
        scheduleGuideUiCommit(true);
    }

    /** 人脸出框：立刻改跑 20 秒；文案/数字等稳定后再切，避免边缘抖动闪烁 */
    private void onFaceLeftGuide() {
        mGuideOvalState = -1;
        if (!shouldUseOutOfFrameFail()) {
            if (shouldShowActionCountdown() || isLightAliveMode()) {
                stopTimer();
            }
            scheduleGuideUiCommit(false);
            return;
        }
        mCountdown.stashActionRemain();
        if (mDisplayedGuideState != -1) {
            mCountdown.setFrozen(true);
            // 仍展示入框 UI 时不要立刻藏 10s，等出框提交后再切，避免临界抖动
        }
        startNoFaceCountdown();
        scheduleGuideUiCommit(false);
    }

    private boolean shouldHoldOutOfFrameHint() {
        return mGuideOvalState < 0 && mDisplayedGuideState >= 0;
    }

    private boolean shouldHoldInFrameHint() {
        return mGuideOvalState > 0 && mDisplayedGuideState <= 0;
    }

    private static boolean isOutHintKey(String key) {
        return "aeye_quality_out".equals(key) || "quality_out".equals(key)
                || "face_far".equals(key) || "face_near".equals(key);
    }

    private static boolean sameOutHint(String a, String b) {
        boolean aOut = "aeye_quality_out".equals(a) || "quality_out".equals(a);
        boolean bOut = "aeye_quality_out".equals(b) || "quality_out".equals(b);
        if (aOut && bOut) {
            return true;
        }
        return TextUtils.equals(a, b);
    }

    /** 靠近一点不要挡住「移入框内」；反过来才短防抖，避免两句对打。 */
    /**
     * 出框类提示之间的切换防抖：请将脸移入框内 / 请靠近一点 / 请离远一点。
     * 距离临界时两者会来回跳，短时间内保持当前文案，避免闪烁。
     */
    private boolean shouldHoldOutHintSwitch(String incoming) {
        if (!isOutHintKey(incoming)) {
            return false;
        }
        if (!isOutHintKey(mDisplayedCheckHintKey)) {
            return false;
        }
        if (sameOutHint(incoming, mDisplayedCheckHintKey)) {
            return false;
        }
        if (tvCheckHint == null || tvCheckHint.getVisibility() != View.VISIBLE) {
            return false;
        }
        return SystemClock.elapsedRealtime() - mOutHintAppliedAt < OUT_HINT_SWITCH_MS;
    }

    private boolean shouldHoldOutHintRes(int incomingResId) {
        if (incomingResId != R.string.aeye_face_far) {
            return false;
        }
        if (mDisplayedCheckHintResId != R.string.aeye_quality_out) {
            return false;
        }
        if (tvCheckHint == null || tvCheckHint.getVisibility() != View.VISIBLE) {
            return false;
        }
        return SystemClock.elapsedRealtime() - mOutHintAppliedAt < OUT_HINT_SWITCH_MS;
    }

    /**
     * 出框/过远提示。解码线程每帧都可能回调，文案必须走滞回，不能直接刷。
     */
    public void notifyOutOfFrameHint(String key) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final String k = key;
            runOnUiThread(() -> notifyOutOfFrameHint(k));
            return;
        }
        if (TextUtils.isEmpty(key)) {
            key = "aeye_quality_out";
        }
        mPendingOutHintKey = key;
        if (shouldHoldOutOfFrameHint()) {
            return;
        }
        if (shouldHoldOutHintSwitch(key)) {
            return;
        }
        if ("face_far".equals(key) || "face_near".equals(key)
                || mDisplayedGuideState < 0 || mFaceOK < 0) {
            showHint(key, HINT_COLOR_THEME);
        }
    }

    /** 已处于出框展示时，仍要把 pending 文案刷上去（例如从「靠近一点」变成无人脸）。 */
    private void publishPendingOutHint() {
        if (mWaitingMultiFace || mWaitingLightAbnormal) {
            return;
        }
        String key = mPendingOutHintKey != null ? mPendingOutHintKey : "aeye_quality_out";
        if (sameOutHint(key, mDisplayedCheckHintKey)
                && tvCheckHint != null && tvCheckHint.getVisibility() == View.VISIBLE) {
            return;
        }
        // 出框类提示之间未到切换窗口：保持当前文案，避免来回跳
        if (shouldHoldOutHintSwitch(key)) {
            return;
        }
        showHint(key, HINT_COLOR_THEME);
    }

    private void cancelGuideUiCommit() {
        if (mGuideUiRunnable != null && mUIHandler != null) {
            mUIHandler.removeCallbacks(mGuideUiRunnable);
            mGuideUiRunnable = null;
        }
        mPendingGuideUiIn = null;
    }

    /**
     * 同一方向的防抖只排一次。过远/出框会每帧回调，若每次都重计 500ms，文案永远不会提交。
     * 首次进页（尚未展示过入框/出框文案）立即提交，让 20s 与「请将脸移入框内」同时出现。
     */
    private void scheduleGuideUiCommit(final boolean inOval) {
        if (mUIHandler == null) {
            commitGuideUi(inOval);
            return;
        }
        int want = inOval ? 1 : -1;
        if (mDisplayedGuideState == want) {
            mCountdown.setFrozen(false);
            if (!inOval) {
                publishPendingOutHint();
            }
            return;
        }
        if (mGuideUiRunnable != null && mPendingGuideUiIn != null && mPendingGuideUiIn == inOval) {
            return;
        }
        cancelGuideUiCommit();
        mPendingGuideUiIn = inOval;
        long delay;
        if (inOval) {
            delay = GUIDE_ENTER_UI_DELAY_MS;
        } else if (mDisplayedGuideState == 0) {
            delay = 0L;
        } else {
            delay = GUIDE_LEAVE_UI_DELAY_MS;
        }
        mGuideUiRunnable = () -> {
            mGuideUiRunnable = null;
            mPendingGuideUiIn = null;
            if (inOval != (mGuideOvalState == 1)) {
                return;
            }
            commitGuideUi(inOval);
        };
        if (delay <= 0) {
            mUIHandler.post(mGuideUiRunnable);
        } else {
            mUIHandler.postDelayed(mGuideUiRunnable, delay);
        }
    }

    private void commitGuideUi(boolean inOval) {
        mDisplayedGuideState = inOval ? 1 : -1;
        mCountdown.setFrozen(false);
        if (inOval) {
            mPendingOutHintKey = null;
            mNearHintActive = false;
            mNearDetectedAt = 0L;
            mFaceLostAt = 0L;
            cancelDistanceVoice();
            if (mDisplayedCheckHintResId == R.string.aeye_face_far
                    || mDisplayedCheckHintResId == R.string.aeye_face_near) {
                mDisplayedCheckHintResId = 0;
                mDisplayedCheckHintKey = null;
            }
            if (shouldShowActionCountdown() && !mCountdown.isAction()) {
                int sec = mCountdown.getActionRemainSec() > 0
                        ? mCountdown.getActionRemainSec()
                        : (int) AEFacePack.getInstance().getMotionTime();
                mCountdown.clearActionRemain();
                restartTimer(sec, FaceCountdownController.ACTION);
            }
            publishCountdownNow();
            restoreInFrameHint();
            return;
        }
        publishCountdownNow();
        if (mWaitingMultiFace) {
            showHint("more_people", HINT_COLOR_THEME);
            return;
        }
        if (mWaitingLightAbnormal) {
            showHint(lightAbnormalHintKey(), HINT_COLOR_THEME);
            return;
        }
        String key = mPendingOutHintKey != null ? mPendingOutHintKey : "aeye_quality_out";
        // 出框类提示之间未到切换窗口：保持当前文案，避免「离远一点/移入框内」来回跳
        if (shouldHoldOutHintSwitch(key)) {
            return;
        }
        mOutHintAppliedAt = SystemClock.elapsedRealtime();
        showHint(key, HINT_COLOR_THEME);
        if (voiceTriggle) {
            // 过近/过远语音已在 applyFaceDistanceNow 里直接播放，这里只处理真正的出框/无人脸，避免重复发声
            if (!"face_far".equals(key) && !"face_near".equals(key)) {
                // 首次无人脸时 showHint 可能已写入 textId，不能再走 showQualityHint 的去重，否则会静音
                playGuideLeaveVoice(R.raw.aeye_out, R.string.aeye_quality_out);
            }
        }
    }

    /**
     * 出框 / 无人脸语音。与文案是否已展示解耦：第一次进页无人脸时文案和 20s 同步出现，语音也要播。
     */
    private void playGuideLeaveVoice(final int voiceResId, final int hintResId) {
        if (!voiceTriggle || voiceResId == 0) {
            return;
        }
        if (mQualityVoiceRunnable != null) {
            mUIHandler.removeCallbacks(mQualityVoiceRunnable);
            mQualityVoiceRunnable = null;
        }
        mQualityVoiceRunnable = () -> {
            mQualityVoiceRunnable = null;
            if (!voiceTriggle || mInPlaceFailUi || mInPlaceSuccessUi) {
                return;
            }
            if (mFaceOK > 0 || mGuideOvalState == 1) {
                return;
            }
            AudioUtils.playVoice(getApplication(), voiceResId);
            textId = hintResId;
        };
        mUIHandler.postDelayed(mQualityVoiceRunnable, 250);
    }

    /** 距离提示语音（过近/过远）。独立于出框语音，避免 commitGuideUi 的取消/抑制逻辑导致不发声。 */
    private void playDistanceVoice(final boolean near) {
        if (!voiceTriggle) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        // 同一方向 2 秒内只播一次：检测线程逐帧回调，避免「请请请靠近一点」叠音
        if (mDistanceVoicePlayed && mDistanceVoicePlayedNear == near
                && now - mDistanceVoicePlayedAt < 2000L) {
            return;
        }
        mDistanceVoicePlayed = true;
        mDistanceVoicePlayedNear = near;
        mDistanceVoicePlayedAt = now;
        clearDistanceVoiceRunnable();
        final int voiceResId = near ? R.raw.aeye_quality_near : R.raw.aeye_quality_far;
        final int hintResId = near ? R.string.aeye_face_near : R.string.aeye_face_far;
        mDistanceVoiceRunnable = () -> {
            mDistanceVoiceRunnable = null;
            if (!voiceTriggle || mInPlaceFailUi || mInPlaceSuccessUi) {
                return;
            }
            // 已回框则不播
            if (mFaceOK > 0) {
                return;
            }
            AudioUtils.playVoice(getApplication(), voiceResId);
            textId = hintResId;
        };
        mUIHandler.postDelayed(mDistanceVoiceRunnable, 250);
    }

    private void clearDistanceVoiceRunnable() {
        if (mDistanceVoiceRunnable != null && mUIHandler != null) {
            mUIHandler.removeCallbacks(mDistanceVoiceRunnable);
        }
        mDistanceVoiceRunnable = null;
    }

    private void cancelDistanceVoice() {
        clearDistanceVoiceRunnable();
        // 回框/无人脸后重置去重，下一次再次过近/过远时能重新播报
        mDistanceVoicePlayed = false;
    }

    private void publishCountdownNow() {
        if (mCountdown != null) {
            mCountdown.publishNow();
        }
    }

    private void restoreInFrameHint() {
        if (aliveMode == AEFaceParam.ALIVEMODE_LIGHT) {
            if (isFlashing()) {
                showHint("keep_face", HINT_COLOR_THEME);
            }
            return;
        }
        if (aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT && isLightFlashStarted()) {
            showHint("keep", HINT_COLOR_THEME);
            return;
        }
        int curPose = lightHandler != null ? lightHandler.getCurPos()
                : (handler != null ? handler.getCurPos() : pose);
        showAlivePose(curPose, false, false);
    }

    /**
     * 炫彩闪光阶段：脸在不在圆框只驱动 20 秒出框计时，不通过 {@link #showFaceOut(boolean)}
     * 以免暂停色光后无法恢复。
     */
    public void notifyGuideOvalForTimeout(boolean inOval) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> notifyGuideOvalForTimeout(inOval));
            return;
        }
        int next = inOval ? 1 : -1;
        if (next == mGuideOvalState) {
            return;
        }
        mGuideOvalState = next;
        if (inOval) {
            onFaceEnteredGuide();
        } else {
            onFaceLeftGuide();
        }
    }

    @Override
    /**初始化SurfaceView预览、倒计时*/
    protected void onResume() {
        super.onResume();
        if (mUsbDebugBlocked) {
            return;
        }
        // 提交/轮询、结果页、流程结束：不重开相机
        if (shouldKeepCameraOff()) {
            return;
        }
        SurfaceView surfaceView = (SurfaceView) findViewById(R.id.preview_view);
        SurfaceHolder surfaceHolder = surfaceView.getHolder();
//        setSurfaceSize(surfaceView, 720, 960);
        WindowManager manager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Display display = manager.getDefaultDisplay();
        int w = display.getWidth();
        int h = display.getHeight();
        Log.e(TAG, "display w=" + w + ",h=" + h);
        if (isLightAliveMode()) {
            screenWidth = w;
            screenHeight = h;
        }
//        float rate = 1.5f;
        float rate = 1.2f;

        if(AEFacePack.getInstance().isLand() ){
            if(w>1200) {
                rate = 2.5f;
            }else  if(w<1199){
                rate = 1.5f;
            }
        }


        // 动作相机约 640×480 → 竖屏 3:4；炫彩强制 1920×1080 → 竖屏 9:16。
        // Surface 比例必须与相机帧一致，否则会 fitXY 拉伸；分辨率仍保持算法所需的 1080×1920。
        float previewHeightOverWidth = isLightAliveMode() ? (16f / 9f) : (4f / 3f);
        int targetW = (int) (w / rate);
        int targetH = Math.round(targetW * previewHeightOverWidth);

        if (AEFacePack.getInstance().isWhiteBackgroud() && !AEFacePack.getInstance().isLand()) {
            int panelPx = getResources().getDimensionPixelSize(R.dimen.face_preview_panel_size);
            int[] previewSize = ScanRingOverlayView.computePortraitPreviewCoverSize(
                    this, panelPx, previewHeightOverWidth);
            clearCircularPreviewClip(surfaceView);
            setSurfaceSize(surfaceView, previewSize[0], previewSize[1], false);
        } else {
            setSurfaceSize(surfaceView, targetW, targetH, false);
        }

        if (hasSurface || isSurfaceReady(surfaceHolder)) {
            hasSurface = true;
            initCamera(surfaceHolder);
        } else {
            surfaceHolder.addCallback(this);
            surfaceHolder.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        }
    }

    private boolean isSurfaceReady(SurfaceHolder holder) {
        return holder != null && holder.getSurface() != null && holder.getSurface().isValid();
    }

    private void setSurfaceSize(SurfaceView mSurfaceView, int w, int h, boolean fillParent) {
        Log.e(TAG, "setSurfaceSize w=" + w + ",h=" + h + " fillParent=" + fillParent);
        CameraConfig.getInstance().setSurfaceSize(w, h);
        FrameLayout.LayoutParams lp;
        if (fillParent) {
            lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        } else {
            lp = new FrameLayout.LayoutParams(w, h);
        }
        lp.gravity = Gravity.CENTER;
        mSurfaceView.setLayoutParams(lp);
    }

    /** 竖屏白底：取消圆形裁剪，靠圆孔遮罩做 center-cover，避免 1:1 拉伸 */
    private void clearCircularPreviewClip(View preview) {
        if (preview == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        preview.setClipToOutline(false);
        preview.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
    }

    /** 停止预览并显示缓存的最后一帧（成功/失败/超时）。 */
    private void freezePreviewFrame() {
        if (mPreviewFrozen) {
            return;
        }
        mPreviewFrozen = true;
        try {
            if (isLightAliveMode()) {
                CameraManagerLight.get(this).stopPreview();
            } else {
                CameraManager.get(this).stopPreview();
            }
        } catch (Exception ignored) {
        }
        if (!PreviewFrameCache.hasFrame()) {
            return;
        }
        new Thread(() -> {
            final Bitmap bitmap = PreviewFrameCache.toBitmap();
            runOnUiThread(() -> {
                if (isFinishing() || !mPreviewFrozen) {
                    if (bitmap != null && !bitmap.isRecycled()) {
                        bitmap.recycle();
                    }
                    return;
                }
                releaseFrozenPreviewBitmap();
                mFrozenPreviewBitmap = bitmap;
                if (ivPreviewFreeze != null && bitmap != null) {
                    ivPreviewFreeze.setImageBitmap(bitmap);
                    ivPreviewFreeze.setVisibility(View.VISIBLE);
                }
            });
        }, "AEFace-FreezePreview").start();
    }

    /** 重新核验时恢复实时预览。 */
    private void unfreezePreviewFrame() {
        if (!mPreviewFrozen) {
            return;
        }
        mPreviewFrozen = false;
        if (ivPreviewFreeze != null) {
            ivPreviewFreeze.setVisibility(View.GONE);
        }
        hideSubmitOverlay();
        releaseFrozenPreviewBitmap();
    }

    private void releaseFrozenPreviewBitmap() {
        if (mFrozenPreviewBitmap != null && !mFrozenPreviewBitmap.isRecycled()) {
            mFrozenPreviewBitmap.recycle();
        }
        mFrozenPreviewBitmap = null;
        if (ivPreviewFreeze != null) {
            ivPreviewFreeze.setImageBitmap(null);
        }
    }

    /** 遮罩裁成与扫描环圆孔一致，避免方块压在灰轨外。 */
    private void applySubmitOverlayCircleClip() {
        if (faceSubmitOverlay == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        faceSubmitOverlay.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                clipSubmitOverlayToPreviewHole());
        faceSubmitOverlay.post(this::clipSubmitOverlayToPreviewHole);
    }

    private void clipSubmitOverlayToPreviewHole() {
        if (faceSubmitOverlay == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            return;
        }
        final int w = faceSubmitOverlay.getWidth();
        final int h = faceSubmitOverlay.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        faceSubmitOverlay.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int vw = view.getWidth();
                int vh = view.getHeight();
                if (vw <= 0 || vh <= 0) {
                    return;
                }
                float holeR = ScanRingOverlayView.computePreviewHoleRadius(
                        view.getContext(), vw);
                int cx = vw / 2;
                int cy = vh / 2;
                int radius = Math.round(holeR);
                outline.setOval(cx - radius, cy - radius, cx + radius, cy + radius);
            }
        });
        faceSubmitOverlay.setClipToOutline(true);
    }

    private void showSubmitOverlay() {
        if (faceSubmitOverlay == null) {
            return;
        }
        faceSubmitOverlay.setVisibility(View.VISIBLE);
        if (pbSubmitLoading != null) {
            pbSubmitLoading.setVisibility(View.VISIBLE);
        }
    }

    private void hideSubmitOverlay() {
        if (pbSubmitLoading != null) {
            pbSubmitLoading.setVisibility(View.GONE);
        }
        if (faceSubmitOverlay != null) {
            faceSubmitOverlay.setVisibility(View.GONE);
        }
    }

    /**
     * 提交 / 轮询核验结果期间锁定返回：标题栏返回仍显示但不可点，系统返回键/手势不响应。
     * 否则轮询未结束就退出，后台收不到任何终态。
     */
    private void setFaceVerifying(boolean verifying) {
        mFaceVerifying = verifying;
        updateReturnButtonForVerifying();
    }

    private void updateReturnButtonForVerifying() {
        if (ivReturn == null) {
            return;
        }
        if (!AEFacePack.getInstance().isOpenReturnButton()) {
            ivReturn.setVisibility(View.GONE);
            ivReturn.setEnabled(false);
            ivReturn.setClickable(false);
            return;
        }
        boolean allow = !mFaceVerifying;
        ivReturn.setVisibility(View.VISIBLE);
        ivReturn.setEnabled(allow);
        ivReturn.setClickable(allow);
    }

    public boolean isCollect() {
        return collect;
    }

    private void prepareRecog() {
        if (isLightAliveMode()) {
            prepareRecogLight();
            return;
        }
        handler.startPreview();
        mCountdown.setLegacyGone();
        if (AEFacePack.getInstance().isShowPrepare()) {
            mUIHandler.sendEmptyMessage(UI_MSG_TVENVHINT_HIDE);
            Drawable[] drawable = tvEnvHint.getCompoundDrawables();
            ((AnimationDrawable) drawable[0]).start();
            ivNumber.setVisibility(View.VISIBLE);
            AnimationDrawable anim = (AnimationDrawable) ivNumber.getBackground();
            anim.start();
            armLightCheckGrace();
            handler.postDelayed(new Runnable() {

                @Override
                public void run() {
                    startRecog();
                }
            }, anim.getNumberOfFrames() * 1000);
            showFaceStatus(true, true);
        } else {
            startRecog();
            // 进页先等检测：脸已在框内则直接做动作，不要先播「请将脸移入框内」
        }
    }

    /** 炫彩：准备识别后直接开始，无 3-2-1 倒计时 */
    private void prepareRecogLight() {
        // 必须先 AliveInit，再 startPreview/解码；否则 SetImageData 会因 not init 崩溃
        mLightSeqResetDone = false;
        resetLightSessionFlags();
        if (!isAeyeLightInit) {
            lightInit();
        }
        // 炫彩 native（LightAlive）在某些设备 ABI（如 arm64-v8a）下可能缺失 so，
        // 为避免 FATAL crash，这里检查初始化结果并按现有失败 UI 结束流程。
        if (!isAeyeLightInit) {
            // 多数为宿主 APK 含 arm64-v8a 其它 .so，进程走 64 位，但本 SDK 仅有 32 位 LightAlive.so
            finishActivityByOther(AEFacePack.ERROR_FAIL,
                    "当前设备不支持炫彩活体（缺少可用的 LightAlive.so，请确认宿主未以纯 arm64 进程运行，或提供 arm64-v8a 版 so）");
            return;
        }
        if (lightHandler != null) {
            lightHandler.startPreview();
        }
        mCountdown.setLegacyVisible(false);
        if (tvEnvHint != null) {
            tvEnvHint.setVisibility(View.INVISIBLE);
        }
        if (ivNumber != null) {
            ivNumber.setVisibility(View.GONE);
        }
        armLightCheckGrace();
        startRecog();
        if (aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT) {
            int curPose = lightHandler != null ? lightHandler.getCurPos() : pose;
            setPose(curPose);
            // 进页先等检测：脸在框内再出口令，没脸再提示「请将脸移入框内」
        }
    }

    /**
     * 开始人脸核验和活体检测
     * 重启摄像头预览和解码任务，并启动相应的超时定时器
     */
    private void startRecog() {
        startRecog(false);
    }

    /**
     * @param keepProgress true：后台返回，保留当前动作/序列，只重开预览
     */
    private void startRecog(boolean keepProgress) {
        if (isLightAliveMode()) {
            startRecogLight(keepProgress);
            return;
        }
        if (!keepProgress && AEFacePack.getInstance().isAliveOff() && !isSilentAliveMode()) {
            if (AEFacePack.getInstance().isModelAllSide()) {
                showAlivePose(IDConstants.SIDE_MIN, true, false);
                restartTimer(AEFacePack.getInstance().getMotionTime());
            } else {
                restartTimer(AEFacePack.getInstance().getRecogTime());
            }
        }
        // 动作 10 秒倒计时只在人脸入框后由 onFaceEnteredGuide 启动；
        // 第 15 项首次无人脸 20s 与「请将脸移入框内」在 onFaceLeftGuide 同步出现

        if (!AEFacePack.getInstance().isFaceAppearStartMode()) {
            mUIHandler.sendEmptyMessage(UI_MSG_TIMEOUTCOUNT_SHOW);
        }

        ivNumber.setVisibility(View.GONE);

        handler.restartPreviewAndDecode(!keepProgress);
        armLightCheckGrace();
        prepareScanRingOverlay();
    }

    private void startRecogLight() {
        startRecogLight(false);
    }

    private void startRecogLight(boolean keepProgress) {
        // 颜色序列（currentIndex / colorForSo / timeHandler 队列）必须单线程推进。
        // showNoFace 由解码线程回调，若直接在此重置，可能与主线程正在执行的
        // MSG_CODE_UPDATE 交错，产生两条并行的变色链，导致色序与帧号错位。
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final boolean keep = keepProgress;
            runOnUiThread(() -> startRecogLight(keep));
            return;
        }
        // 只清会话标志，禁止在此处 AliveDestroy：prepareRecogLight 已完成 Init，
        // 若再 Destroy，解码线程调用 SetImageData 会直接 FATAL。
        if (!keepProgress) {
            resetLightSessionFlags();
        }
        if (!isAeyeLightInit || !AEyeLightAlive.getInstance().isInitialized()) {
            lightInit();
        }
        if (!isAeyeLightInit) {
            finishActivityByOther(AEFacePack.ERROR_FAIL, "炫彩算法未初始化");
            return;
        }
        if (!keepProgress) {
            if (lightHandler != null) {
                lightHandler.resetData();
            }
            initFirstColor();
            PictureManagerUtilsLight.getPictureManager().resetPictureManager();
            isRecord = false;
            mLightFlashStarted = false;
        }
        if (ivNumber != null) {
            ivNumber.setVisibility(View.GONE);
        }
        try {
            CameraManagerLight.get(this).startPreview();
        } catch (Throwable t) {
            Log.e(TAG, "light startPreview failed", t);
        }
        if (lightHandler != null) {
            lightHandler.restartPreviewAndDecode(!keepProgress);
        }
        armLightCheckGrace();
        prepareScanRingOverlay();
    }

    /**
     * 启动炫彩色光序列（白→三色→黑）。纯炫彩在人脸稳定后调用；动作+炫彩在动作通过后调用。
     */
    private void beginLightFlashSequence() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::beginLightFlashSequence);
            return;
        }
        if (mLightFlashStarted || isFinishing() || m_hasFinishReturn || !isLightAliveMode()) {
            return;
        }
        // native 正在 Destroy/Init：等重建完成回调里启动，避免用半初始化的 native 采集
        if (mLightInitInFlight) {
            return;
        }
        cancelScheduledBeginFlash();
        // 方案 A：上一轮闪光被出框/遮挡打断后 native 内残留插帧，需先 Destroy + 重新 Init，
        // 从干净 frameId 0 重新采集，否则 getImage 会因「插入太多图片」失败。
        if (mLightNativeDirty) {
            mLightNativeDirty = false;
            rebuildLightNativeThenStartFlash();
            return;
        }
        startLightFlashInternal();
    }

    /** 启动色光的实际逻辑；native 已就绪（无需重建）时直接调用。 */
    private void startLightFlashInternal() {
        // 先置 isRecord，再放开闪光：避免解码线程看到「已闪光但未录制」后走最后一帧路径，
        // 此时 cacheBeanArrayList 仍为空会 IndexOutOfBoundsException。
        isRecord = true;
        isGetLastBitmap = false;
        isSave = false;
        mLightFlashStarted = true;
        // 采集期间锁定 AE / AWB，避免闪光过程中自动曝光、白平衡自调整造成色偏
        setLightCaptureLock(true);
        mLightSeqResetDone = false;
        showFaceBgForFlash();
        initFirstColor();
        timeHandler.removeMessages(MSG_CODE_UPDATE);
        timeHandler.removeMessages(MSG_CODE_START);
        timeHandler.removeMessages(MSG_CODE_END);
        timeHandler.removeMessages(MSG_CODE_SAVE);
        timeHandler.removeMessages(MSG_CODE_COLOR_INDEX_UPDATE);
        clearPicNumber();
        PictureManagerUtilsLight.getPictureManager().resetPictureManager();
        if (lightHandler != null) {
            lightHandler.resetColorTracking();
        }
        timeHandler.sendEmptyMessage(MSG_CODE_START);
        Log.d(TAG, "beginLightFlashSequence: mode=" + aliveMode);
    }

    /** 炫彩采集期间锁定 / 解锁 AE、AWB（Camera1 等价于 Camera2 的 CONTROL_AE_LOCK / CONTROL_AWB_LOCK）。 */
    private void setLightCaptureLock(boolean lock) {
        if (!isLightAliveMode()) {
            return;
        }
        try {
            CameraManagerLight manager = CameraManagerLight.get(this);
            Camera camera = manager.getCamera();
            if (camera == null) {
                return;
            }
            manager.getConfigManager().setCaptureLock(camera, lock);
        } catch (Exception e) {
            Log.e(TAG, "setLightCaptureLock(" + lock + ") failed: " + e);
        }
    }

    /** 平台请求记录行：时间,姓名,AuthRecordId,图片数量,阈值,分数,seq,check_color,三种颜色,最终结果。 */
    private String buildLightRecordLine(String seq, int picCount, String result) {
        String name = "";
        FaceUserInfo info = FaceVerifySession.getUserInfo();
        if (info != null && !TextUtils.isEmpty(info.getCertName())) {
            name = info.getCertName();
        }
        String authRecordId = FaceVerifySession.getAuthRecordId();
        return LightCaptureRecorder.now()
                + "," + name
                + ",AuthRecordId:" + (authRecordId == null ? "" : authRecordId)
                + ",图片数量" + picCount
                + ",阈值:0.5"
                + ",分数:"
                + ",seq:" + (seq == null ? "" : seq)
                + ",check_color:"
                + ",颜色:" + buildLightColorValues()
                + ",最终结果:" + result
                + ",";
    }

    /** 拉色接口返回的三种颜色（R-G-B）。 */
    private String buildLightColorValues() {
        try {
            return colorValue(AEFacePack.getInstance().getmColor1()) + ";"
                    + colorValue(AEFacePack.getInstance().getmColor2()) + ";"
                    + colorValue(AEFacePack.getInstance().getmColor3());
        } catch (Exception e) {
            return "";
        }
    }

    private static String colorValue(ColorInfo colorInfo) {
        return colorInfo == null ? ""
                : colorInfo.getR() + "-" + colorInfo.getG() + "-" + colorInfo.getB();
    }

    /**
     * 重建炫彩 native（Destroy + AliveInit）后再启动色光。Init 耗时，放子线程执行，
     * 与 {@link #continueAfterCameraOpenLight()} 的进页初始化一致。
     */
    private void rebuildLightNativeThenStartFlash() {
        if (mLightInitInFlight) {
            return;
        }
        mLightInitInFlight = true;
        final Bitmap mask = drawOvalMask();
        new Thread(() -> {
            try {
                if (AEyeLightAlive.getInstance().isInitialized()) {
                    AEyeLightAlive.getInstance().AEYE_AliveDestroy();
                }
                isAeyeLightInit = false;
                lightInitWithMask(mask);
            } catch (Throwable t) {
                Log.e(TAG, "rebuildLightNativeThenStartFlash", t);
            } finally {
                mLightInitInFlight = false;
            }
            runOnUiThread(() -> {
                if (isFinishing() || m_hasFinishReturn) {
                    return;
                }
                if (mLightFlashStarted) {
                    // 重建期间闪光已由其它路径启动，不再重复启动
                    return;
                }
                if (mLightNativeDirty) {
                    // 重建期间又被打断，作废本轮，等下一次 begin
                    return;
                }
                if (isAeyeLightInit && AEyeLightAlive.getInstance().isInitialized()) {
                    startLightFlashInternal();
                } else {
                    finishActivityByOther(AEFacePack.ERROR_FAIL, "炫彩算法未初始化");
                }
            });
        }, "aeye-light-reinit").start();
    }

    private final Runnable mBeginFlashRunnable = new Runnable() {
        @Override
        public void run() {
            mBeginFlashScheduled = false;
            if (isFinishing() || m_hasFinishReturn || mLightFlashStarted) {
                return;
            }
            if (mFaceOK <= 0) {
                return;
            }
            if (mWaitingLightAbnormal) {
                // 环境光异常等待中：暂缓启动闪光并持续复检，恢复后再进入色光
                mUIHandler.postDelayed(mBeginFlashRunnable, LIGHT_FLASH_SETTLE_MS);
                return;
            }
            beginLightFlashSequence();
        }
    };

    /** 纯炫彩：人脸入框后稍等再启动色光，减少入框瞬间帧与首屏色不同步 */
    private void scheduleBeginLightFlash() {
        if (aliveMode != AEFaceParam.ALIVEMODE_LIGHT || mLightFlashStarted || mBeginFlashScheduled) {
            return;
        }
        mBeginFlashScheduled = true;
        mUIHandler.postDelayed(mBeginFlashRunnable, LIGHT_FLASH_SETTLE_MS);
    }

    private void cancelScheduledBeginFlash() {
        mBeginFlashScheduled = false;
        mUIHandler.removeCallbacks(mBeginFlashRunnable);
    }

    /** 人脸丢失/过远：暂停色光，等人脸恢复后再从头采集，避免色序与帧继续错位 */
    private void pauseLightFlashSequence() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::pauseLightFlashSequence);
            return;
        }
        if (!mLightFlashStarted) {
            cancelScheduledBeginFlash();
            return;
        }
        cancelScheduledBeginFlash();
        mLightFlashStarted = false;
        // 本轮采集结束：释放 AE / AWB 锁定，避免预览一直停在锁定状态
        setLightCaptureLock(false);
        hideFaceBgFlash();
        timeHandler.removeMessages(MSG_CODE_UPDATE);
        timeHandler.removeMessages(MSG_CODE_START);
        timeHandler.removeMessages(MSG_CODE_END);
        timeHandler.removeMessages(MSG_CODE_SAVE);
        timeHandler.removeMessages(MSG_CODE_COLOR_INDEX_UPDATE);
        isRecord = false;
        isGetLastBitmap = false;
        isSave = false;
        initFirstColor();
        clearPicNumber();
        PictureManagerUtilsLight.getPictureManager().resetPictureManager();
        if (lightHandler != null) {
            lightHandler.resetColorTracking();
        }
        // 整轮作废：闪光已启动却被出框/遮挡打断，native 内已累积插帧，
        // 回框后必须重建 native 从 frameId 0 重新采集，否则 getImage 会「插入太多图片」失败。
        mLightNativeDirty = true;
        Log.d(TAG, "pauseLightFlashSequence");
    }

    /**
     * 炫彩闪光进行中被遮挡/非正脸/多人脸打断：整轮作废并暂停色光。
     * 只重置 Java 计数是不够的——native 内已插入的帧仍在，继续采集会同一颜色重复插帧，
     * 最终 getImage 返回 1（插入太多图片）。回框后由 beginLightFlashSequence 重建 native 重新采集。
     */
    public void abortLightFlashRound() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::abortLightFlashRound);
            return;
        }
        if (!mLightFlashStarted) {
            return;
        }
        pauseLightFlashSequence();
    }

    /**
     * 清掉上轮炫彩会话标志（isGetLastBitmap / picNumber 等），不 Destroy native。
     * Destroy + 再 Init 只在「重新核验」入口 {@link #destroyLightAliveForReinit()} 做。
     */
    private void resetLightSessionFlags() {
        isGetLastBitmap = false;
        isRecord = false;
        isSave = false;
        isFinish = false;
        mPendingLightJson = null;
        currentIndex = 0;
        mLightFlashStarted = false;
        cancelScheduledBeginFlash();
        // 会话重置后不再处于采集态，释放 AE / AWB 锁定
        setLightCaptureLock(false);
        clearPicNumber();
        setIsFirstHasFace(false);
        mPlayedPoseVoiceId = Integer.MIN_VALUE;
        timeHandler.removeMessages(MSG_CODE_UPDATE);
        timeHandler.removeMessages(MSG_CODE_START);
        timeHandler.removeMessages(MSG_CODE_END);
        timeHandler.removeMessages(MSG_CODE_SAVE);
        timeHandler.removeMessages(MSG_CODE_COLOR_INDEX_UPDATE);
    }

    /** 重新核验前销毁 native，迫使 prepareRecogLight 重新 AliveInit */
    private void destroyLightAliveForReinit() {
        if (!isAeyeLightInit && !AEyeLightAlive.getInstance().isInitialized()) {
            return;
        }
        try {
            AEyeLightAlive.getInstance().AEYE_AliveDestroy();
        } catch (Throwable t) {
            Log.w(TAG, "destroyLightAliveForReinit: " + t.getMessage());
        }
        isAeyeLightInit = false;
        mLightInitInFlight = false;
    }

    private void initFirstColor() {
        currentIndex = 0;
        // 首屏常为白光；先写入 RGB，避免闪光层刚显示时字色仍按 0 算成白字
        currentR = 255;
        currentG = 255;
        currentB = 255;
        colorForSo = (currentB << 16) + (currentG << 8) + currentR;
    }

    private void showFaceBgForFlash() {
        if (faceBgView == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::showFaceBgForFlash);
            return;
        }
        syncFlashHoleToPreviewPanel();
        faceBgView.setVisibility(View.VISIBLE);
        // 闪光时关掉圆外白底，避免盖住色光；扫描环本身在 chrome 层仍可见
        if (mScanRing != null) {
            mScanRing.setHoleMaskEnabled(false);
            mScanRing.setVisible(true);
        }
        // 文案浮层 / 顶栏叠在闪光之上；闪光底色较深时用白色文字保证可读
        View chrome = findViewById(R.id.face_chrome_overlay);
        if (chrome != null) {
            chrome.bringToFront();
        }
        applyFlashChromeTextColors(true);
        View toolbar = findViewById(R.id.face_toolbar);
        if (toolbar != null) {
            toolbar.bringToFront();
        }
        View introduce = findViewById(R.id.introduceView);
        if (introduce != null) {
            introduce.bringToFront();
        }
    }

    /** 闪光阶段按当前闪光亮度选字色；结束后恢复主题色 */
    private void applyFlashChromeTextColors(boolean flashing) {
        int color;
        if (flashing) {
            color = resolveFlashChromeTextColor();
        } else {
            color = ContextCompat.getColor(this, R.color.face_theme_primary);
        }
        if (tvHint != null) {
            tvHint.setTextColor(color);
        }
        if (tvCheckHint != null && !mInPlaceFailUi && !mInPlaceSuccessUi) {
            tvCheckHint.setTextColor(color);
        }
    }

    /**
     * 浅色闪光（白/黄等）用深蓝字，深色闪光用白字，保证提示可读。
     */
    private int resolveFlashChromeTextColor() {
        // 相对亮度（ITU-R BT.601）
        double luminance = 0.299 * currentR + 0.587 * currentG + 0.114 * currentB;
        if (luminance >= 180) {
            return ContextCompat.getColor(this, R.color.face_theme_primary);
        }
        return ContextCompat.getColor(this, R.color.white);
    }

    /**
     * 将炫彩镂空对齐到方形取景面板的预览圆孔，消除「黑大圆 + 白方块」错位。
     */
    private void syncFlashHoleToPreviewPanel() {
        if (faceBgView == null) {
            return;
        }
        View panel = findViewById(R.id.face_preview_panel);
        if (panel == null || panel.getWidth() <= 0 || panel.getHeight() <= 0) {
            faceBgView.post(this::syncFlashHoleToPreviewPanel);
            return;
        }
        int bgW = faceBgView.getWidth();
        int bgH = faceBgView.getHeight();
        if (bgW <= 0 || bgH <= 0) {
            Display display = getWindowManager().getDefaultDisplay();
            bgW = display.getWidth();
            bgH = display.getHeight();
        }
        int[] panelLoc = new int[2];
        panel.getLocationOnScreen(panelLoc);
        int[] bgLoc = new int[2];
        faceBgView.getLocationOnScreen(bgLoc);
        // View 尚未 layout 时 getLocationOnScreen 可能为 0，按全屏覆盖估算
        int bgLeft = bgLoc[0];
        int bgTop = bgLoc[1];
        if (faceBgView.getVisibility() != View.VISIBLE && bgLeft == 0 && bgTop == 0
                && faceBgView.getWidth() <= 0) {
            bgLeft = 0;
            bgTop = 0;
        }
        float holeR = ScanRingOverlayView.computePreviewHoleRadius(this, panel.getWidth());
        float cx = (panelLoc[0] - bgLeft) + panel.getWidth() / 2f;
        float cy = (panelLoc[1] - bgTop) + panel.getHeight() / 2f;
        RectF hole = new RectF(cx - holeR, cy - holeR, cx + holeR, cy + holeR);
        faceBgView.setPreviewHole(hole);
    }

    private void hideFaceBgFlash() {
        if (faceBgView == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::hideFaceBgFlash);
            return;
        }
        faceBgView.clearPreviewHole();
        faceBgView.setVisibility(View.GONE);
        if (mScanRing != null) {
            mScanRing.setHoleMaskEnabled(mRingHoleUiEnabled);
        }
        applyFlashChromeTextColors(false);
    }

    /**
     * 根据摄像头ID开启摄像头、初始CaptureActivityHandler(处理编码结果、网络请求超时结果)<BR/>
     * 预览Act里初始化一个CaptureActivityHandler来处理解码的消息<BR/>
     * CaptureActivityHandler里初始一个DecodeThread线程,该线程包括一个DecodeHandler处理图片解码消息
     * DecodeHandler处理后最终给CaptureActivityHandler发送消息处理
     */
    private void initCamera(SurfaceHolder surfaceHolder) {
        if (isLightAliveMode()) {
            initCameraLight(surfaceHolder);
            return;
        }
        // Camera1 openDriver（Camera.open + setParameters）在部分机型上可能阻塞数秒~数十秒，
        // 放主线程会触发「Application does not have a focused window」ANR，改为子线程打开，
        // 打开成功后再回主线程建 Handler 并进入取景。相机回调线程不变（子线程无 Looper，
        // 帧/对焦回调仍投递到主 Looper）。
        openCameraAsync(surfaceHolder, false);
    }

    private void initCameraLight(SurfaceHolder surfaceHolder) {
        openCameraAsync(surfaceHolder, true);
    }

    /** 在子线程打开相机并 startPreview，成功后回主线程创建 Handler。避免 Camera.startPreview 卡住 UI。 */
    private void openCameraAsync(final SurfaceHolder surfaceHolder, final boolean light) {
        if (mCameraOpenInFlight) {
            return;
        }
        mCameraOpenInFlight = true;
        new Thread(() -> {
            try {
                if (light) {
                    CameraManagerLight.get(this).openDriver(surfaceHolder, cameraDirection);
                    // 首次进页必须先 AliveInit 再 startPreview；后台返回时 Init 已完成，
                    // 这里立刻开预览，否则 continueAfterCameraOpenLight 会跳过 startPreview 导致黑屏
                    if (isAeyeLightInit && AEyeLightAlive.getInstance().isInitialized()) {
                        CameraManagerLight.get(this).startPreview();
                    }
                } else {
                    CameraManager.get(this).openDriver(surfaceHolder, cameraDirection);
                    CameraManager.get(this).startPreview();
                }
            } catch (Throwable e) {
                mCameraOpenInFlight = false;
                e.printStackTrace();
                runOnUiThread(() -> {
                    if (isFinishing()) {
                        return;
                    }
                    String str = getApplication().getString(R.string.aeye_camera_error);
                    finishActivityByOther(AEFacePack.ERROR_CAMERA, str);
                });
                return;
            }
            if (light) {
                runOnUiThread(() -> {
                    mCameraOpenInFlight = false;
                    continueAfterCameraOpenLight();
                });
            } else {
                runOnUiThread(() -> {
                    mCameraOpenInFlight = false;
                    continueAfterCameraOpenMotion();
                });
            }
        }, "aeye-camera-open").start();
    }

    private void continueAfterCameraOpenMotion() {
        if (isFinishing()) {
            return;
        }
        if (handler == null) {
            handler = new CaptureActivityHandler(this);
        }
        if (introduceTriggle) {
            return;
        }
        resumeRecogAfterCameraOpen();
    }

    /**
     * 炫彩：mask 在主线程画完后，AliveInit + startPreview 放到子线程，避免进页卡 1~2 秒。
     * 必须先 AliveInit 再 startPreview/解码。
     */
    private void continueAfterCameraOpenLight() {
        if (isFinishing()) {
            return;
        }
        if (lightHandler == null) {
            lightHandler = new CaptureActivityHandlerLight(this);
        }
        if (introduceTriggle) {
            return;
        }
        if (isAeyeLightInit && AEyeLightAlive.getInstance().isInitialized()) {
            try {
                CameraManagerLight.get(this).startPreview();
            } catch (Throwable t) {
                Log.e(TAG, "light startPreview failed", t);
            }
            resumeRecogAfterCameraOpen();
            return;
        }
        if (mLightInitInFlight) {
            return;
        }
        mLightInitInFlight = true;
        final Bitmap mask = drawOvalMask();
        new Thread(() -> {
            try {
                lightInitWithMask(mask);
                if (isAeyeLightInit) {
                    try {
                        CameraManagerLight.get(this).startPreview();
                    } catch (Throwable t) {
                        Log.e(TAG, "light startPreview failed", t);
                    }
                }
            } finally {
                mLightInitInFlight = false;
            }
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                if (!introduceTriggle) {
                    resumeRecogAfterCameraOpen();
                }
            });
        }, "aeye-light-init").start();
    }

    /** 相机重新打开后：后台返回则直接开检（倒计时从头开始），否则走进页准备。 */
    private void resumeRecogAfterCameraOpen() {
        if (mResumeFromBackground) {
            mResumeFromBackground = false;
            boolean keepAction = mPausedWhileInAction;
            // 后台返回一律保留当前动作/序列，不要重算口令或回到「正视摄像头」
            startRecog(true);
            if (keepAction) {
                restoreCurrentActionAfterResume();
            }
            mPausedWhileInAction = false;
            return;
        }
        prepareRecog();
    }

    public int getOrientation() {
        if (AEFacePack.getInstance().isSetCaptureOrientation()) {
            return AEFacePack.getInstance().getCaptureOrientation();
        } else if (isLightAliveMode()) {
            return CameraManagerLight.get(this).getOrientation(cameraDirection);
        } else {
            return CameraManager.get(this).getOrientation(cameraDirection);
        }
    }

    // ===== 环境光：系统光照传感器 + 调试弹窗 + 屏幕亮度手动调节 =====
    private static final String SP_AMBIENT = "aeye_ambient";
    private static final String KEY_MANUAL_BRIGHTNESS = "manual_brightness";
    /** 用户手动调过亮度：持久化，避免返回检测页/重启后又被强制最亮 */
    private static boolean sBrightnessManualAdjusted = false;
    /** 系统环境光传感器；不可用时由解码侧整帧亮度判定兜底 */
    private AmbientLightSensor mAmbientLightSensor;
    /** 进入检测时记录的系统亮度，用户手动调整后释放窗口亮度覆盖 */
    private int mSystemBrightnessBase = -1;
    private android.database.ContentObserver mBrightnessObserver;
    private long mAmbientDebugLastMs = 0L;

    /** 监听用户手动调整系统亮度：一旦变化就释放窗口亮度覆盖，改为跟随手动设置 */
    private final Runnable mBrightnessWatchRunnable = new Runnable() {
        @Override
        public void run() {
            int cur = readSystemBrightness();
            if (mSystemBrightnessBase >= 0 && cur >= 0
                    && Math.abs(cur - mSystemBrightnessBase) > 8) {
                sBrightnessManualAdjusted = true;
                setManualBrightnessFlag(true);
                // 记录用户新亮度，避免下次进入把“手动值”当成基线又强行拉满
                mSystemBrightnessBase = cur;
                releaseWindowBrightnessOverride();
                return;
            }
            mUIHandler.postDelayed(this, 500L);
        }
    };

    /**
     * 进入检测页时决定是否强制最亮：
     * 上次检测后用户手动改过系统亮度，则保留其亮度并释放窗口覆盖，不再拉满。
     */
    private void handleEntryBrightness() {
        sBrightnessManualAdjusted = getManualBrightnessFlag();
        int cur = readSystemBrightness();
        mSystemBrightnessBase = cur;
        if (cur >= 0 && sBrightnessManualAdjusted && cur >= 240) {
            // 用户把亮度调回接近最亮：恢复默认最亮策略
            sBrightnessManualAdjusted = false;
            setManualBrightnessFlag(false);
        }
        if (sBrightnessManualAdjusted) {
            releaseWindowBrightnessOverride();
        } else {
            setWindowBrightness(255);
        }
        mUIHandler.removeCallbacks(mBrightnessWatchRunnable);
        mUIHandler.postDelayed(mBrightnessWatchRunnable, 500L);
    }

    private boolean getManualBrightnessFlag() {
        try {
            return getSharedPreferences(SP_AMBIENT, MODE_PRIVATE)
                    .getBoolean(KEY_MANUAL_BRIGHTNESS, false);
        } catch (Throwable t) {
            return sBrightnessManualAdjusted;
        }
    }

    private void setManualBrightnessFlag(boolean manual) {
        try {
            getSharedPreferences(SP_AMBIENT, MODE_PRIVATE).edit()
                    .putBoolean(KEY_MANUAL_BRIGHTNESS, manual).apply();
        } catch (Throwable ignored) {
        }
    }

    private int readSystemBrightness() {
        try {
            return Settings.System.getInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 监听系统亮度变化（用户拖动亮度条），比轮询更即时 */
    private void registerBrightnessObserver() {
        if (mBrightnessObserver != null) {
            return;
        }
        mBrightnessObserver = new android.database.ContentObserver(mUIHandler) {
            @Override
            public void onChange(boolean selfChange) {
                onSystemBrightnessChanged();
            }
        };
        try {
            getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false, mBrightnessObserver);
        } catch (Throwable ignored) {
        }
    }

    private void unregisterBrightnessObserver() {
        if (mBrightnessObserver == null) {
            return;
        }
        try {
            getContentResolver().unregisterContentObserver(mBrightnessObserver);
        } catch (Throwable ignored) {
        }
        mBrightnessObserver = null;
    }

    /** 用户手动调整了系统亮度：释放窗口覆盖，之后不再强制最亮 */
    private void onSystemBrightnessChanged() {
        int cur = readSystemBrightness();
        if (cur < 0 || mSystemBrightnessBase < 0
                || Math.abs(cur - mSystemBrightnessBase) <= 8) {
            return;
        }
        sBrightnessManualAdjusted = true;
        setManualBrightnessFlag(true);
        mSystemBrightnessBase = cur;
        releaseWindowBrightnessOverride();
    }

    private void releaseWindowBrightnessOverride() {
        final Window window = getWindow();
        if (window == null) {
            return;
        }
        window.getDecorView().post(() -> {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            window.setAttributes(lp);
        });
    }

    /**
     * 系统环境光判定：null 表示设备无传感器或暂无读数，
     * 调用方需回退到摄像头整帧亮度判定
     */
    public Boolean getSensorDarkState() {
        AmbientLightSensor sensor = mAmbientLightSensor;
        if (sensor == null || !sensor.hasReading()) {
            return null;
        }
        return sensor.isDark();
    }

    /** 系统环境光过亮判定：null 表示设备无传感器或暂无读数 */
    public Boolean getSensorBrightState() {
        AmbientLightSensor sensor = mAmbientLightSensor;
        if (sensor == null || !sensor.hasReading()) {
            return null;
        }
        return sensor.isBright();
    }

    /** 调试用：弹出当前环境光数值，便于真机确定过暗阈值 */
    public void showAmbientDebugInfo(int median, float darkRatio, boolean dark) {
        long now = SystemClock.elapsedRealtime();
        if (now - mAmbientDebugLastMs < 1200L) {
            return;
        }
        mAmbientDebugLastMs = now;
        AmbientLightSensor sensor = mAmbientLightSensor;
        String luxPart = (sensor != null && sensor.hasReading())
                ? ("lux=" + Math.round(sensor.getLux()))
                : "lux=N/A";
        final String msg = "median=" + median
                + " ratio=" + Math.round(darkRatio * 100) + "%"
                + " " + luxPart + " dark=" + dark
                + " bright=" + (sensor != null && sensor.hasReading() && sensor.isBright());
        runOnUiThread(() -> {
            if (isFinishing()) {
                return;
            }
            Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    /**持锁保持屏幕唤醒*/
    protected void onStart() {
        super.onStart();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        m_WakeLock = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "AE:Screen");
        m_WakeLock.acquire();

        // 默认最亮，但允许手动调节：用户手动调过后保留其亮度，不再拉满
        if (mAmbientLightSensor == null) {
            mAmbientLightSensor = new AmbientLightSensor(this);
        }
        mAmbientLightSensor.start();
        handleEntryBrightness();
        registerBrightnessObserver();

        Long timeout = Long.parseLong("60");
        Log.e("timeout", "" + timeout);
    }

    @Override
    /** 进后台：立刻停预览、关相机、停解码。不结束核验（切走再回来可继续）。 */
    protected void onPause() {
        super.onPause();
        if (mAmbientLightSensor != null) {
            mAmbientLightSensor.stop();
        }
        unregisterBrightnessObserver();
        mUIHandler.removeCallbacks(mBrightnessWatchRunnable);
        if (mUsbDebugBlocked) {
            return;
        }
        if (handler != null) {
            handler.cancelDecodeTask();
        }
        if (lightHandler != null) {
            lightHandler.cancelDecodeTask();
        }
        pauseLivenessCountdowns();
        try {
            if (isLightAliveMode()) {
                CameraManagerLight.get(this).stopPreview();
                CameraManagerLight.get(this).closeDriver();
            } else {
                CameraManager.get(this).closeDriver();
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // WakeLock 与 onStart 配对：部分遮挡只会 onPause、不会 onStop，避免弹窗时提前灭屏。
        releaseWakeLockQuietly();
    }

    /** 进后台：停掉动作/无人脸/多人/环境光倒计时，回来后按当前画面从头计。 */
    private void pauseLivenessCountdowns() {
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return;
        }
        mResumeFromBackground = true;
        mPausedWhileInAction = mGuideOvalState == 1 && shouldShowActionCountdown();
        stopTimer();
        mCountdown.clearActionRemain();
        cancelNoFaceFailTimer();
        cancelMultiFaceFailTimer();
        cancelLightAbnormalTimer(false);
        // 动作进行中：保留入框态，回来后继续当前动作；否则清零，让检测重新判定
        if (!mPausedWhileInAction) {
            mGuideOvalState = 0;
        }
        pauseLightFlashSequence();
    }

    /** 后台返回：立刻恢复当前动作文案，并从头再计该动作的 10s。 */
    private void restoreCurrentActionAfterResume() {
        mCountdown.setFrozen(false);
        mDisplayedGuideState = 1;
        mGuideOvalState = 1;
        restoreInFrameHint();
        if (shouldShowActionCountdown()) {
            restartTimer((int) AEFacePack.getInstance().getMotionTime(), FaceCountdownController.ACTION);
        }
    }

    private void armLightCheckGrace() {
        mLightCheckAfterElapsedMs = SystemClock.elapsedRealtime() + LIGHT_CHECK_GRACE_MS;
    }

    /** 预览刚打开时曝光未稳，这段时间内不提示过暗/过亮 */
    private boolean shouldAcceptLightAbnormal() {
        return SystemClock.elapsedRealtime() >= mLightCheckAfterElapsedMs;
    }

    private boolean shouldKeepCameraOff() {
        return mUsbDebugBlocked || mFaceVerifying || mInPlaceFailUi || mInPlaceSuccessUi
                || mFinish || m_hasFinishReturn || isFinishing();
    }

    private void releaseWakeLockQuietly() {
        if (m_WakeLock != null && m_WakeLock.isHeld()) {
            m_WakeLock.release();
        }
    }

    @Override
    /**退出预览*/
    public void onDestroy() {
        markQrRecordCancelled();
        AEFacePack.getInstance().unregisterFaceFlowActivity(this);
        super.onDestroy();
        clearPicNumber();
        if (handler != null) {
            handler.quitSynchronously();
            handler = null;
        }
        if (lightHandler != null) {
            lightHandler.quitSynchronously();
            lightHandler = null;
        }
        if (mCountdown != null) {
            mCountdown.release();
        }
        timeHandler.removeMessages(MSG_CODE_UPDATE);
        timeHandler.removeMessages(MSG_CODE_START);
        timeHandler.removeMessages(MSG_CODE_END);
        cancelScheduledBeginFlash();
        PictureManagerUtils.destroyManager();
        PictureManagerUtilsLight.destroyManager();
        PreviewFrameCache.clear();
        releaseFrozenPreviewBitmap();
        CameraManager.unInit();
        if (isLightAliveMode()) {
            CameraManagerLight.unInit();
        }
        AudioUtils.destroyPlayer();
        if (mScanRing != null) {
            mScanRing.release();
        }
        if (mSuccessFinishRunnable != null) {
            mUIHandler.removeCallbacks(mSuccessFinishRunnable);
            mSuccessFinishRunnable = null;
        }
        cancelVerifyTimeout();
        cancelNoFaceFailTimer();
    }

    @Override
    public void finish() {
        super.finish();
        mFinish = true;
    }

    public void showToast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private Toast mToast;
    private void showShortToast(String msg) {
        if(mToast != null){
            mToast.cancel();
            mToast = null;
        }
        mToast = Toast.makeText(RecognizeActivity.this,msg,Toast.LENGTH_LONG);
        mToast.setGravity(Gravity.CENTER_HORIZONTAL,0,200);
        mToast.show();
    }

    /**
     * 更新预览框上方文字提示信息
     */
    /**
     * 更新预览框上方文字提示信息
     */
    public void showHint(final String msg, final int hintColorKind) {
        Message message = new Message();
        message.what = UI_MSG_HINT_TEXT_SHOW;
        message.obj = msg;
        message.arg1 = hintColorKind;
        mUIHandler.sendMessage(message);
    }

    public void showFaceMaskHint(boolean show) {
        if (mFaceMaskHintShowing == show) {
            return;
        }
        mFaceMaskHintShowing = show;
        if (show) {
            mFrontFaceHintShowing = false;
            mPendingOutHintKey = null;
            if (mQualityVoiceRunnable != null) {
                mUIHandler.removeCallbacks(mQualityVoiceRunnable);
                mQualityVoiceRunnable = null;
            }
            showHint("face_mask", HINT_COLOR_THEME);
        } else {
            mDisplayedCheckHintKey = null;
            mDisplayedCheckHintResId = 0;
            textId = 0;
            // 只清标志位不会刷新 TextView：遮挡解除后若没有新提示覆盖，
            // 界面会一直停留在「请勿遮挡面部」。主线程先隐藏再恢复当前应有的提示。
            mUIHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (mFaceMaskHintShowing || mFrontFaceHintShowing
                            || mInPlaceSuccessUi || mInPlaceFailUi) {
                        return;
                    }
                    if (mFaceOK < 0 || mGuideOvalState < 0) {
                        // 当前确实出框/无人脸时立即覆盖遮挡文案，不能依赖后续消息再次刷新。
                        publishPendingOutHint();
                        return;
                    }
                    // 已回框时丢弃遮挡期间缓存的出框文案，避免它阻止遮挡提示退出。
                    mPendingOutHintKey = null;
                    syncHideCheckHint();
                    restoreInFrameHint();
                }
            });
        }
    }

    public void showFrontFaceHint(boolean show) {
        if ((show && mFaceMaskHintShowing) || mFrontFaceHintShowing == show) {
            return;
        }
        mFrontFaceHintShowing = show;
        if (show) {
            mPendingOutHintKey = null;
            if (mQualityVoiceRunnable != null) {
                mUIHandler.removeCallbacks(mQualityVoiceRunnable);
                mQualityVoiceRunnable = null;
            }
            showHint("face_front", HINT_COLOR_THEME);
        } else {
            mDisplayedCheckHintKey = null;
            mDisplayedCheckHintResId = 0;
            textId = 0;
            if (mGuideOvalState == 1) {
                restoreInFrameHint();
            }
        }
    }

    int mId = 0;
    public void showQualityHint(final int quality, final boolean voice) {
        mId =0;
        int voiceId = 0;
        curVoice = 0;
        switch (quality) {
            default:
            case AEFaceQuality.QUALITY_UNKNOW:
                return;
            case AEFaceQuality.QUALITY_OK:
                faceAppear();
                break;
            case AEFaceQuality.QUALITY_NEAR:
                mId = R.string.aeye_quality_near;
                voiceId = R.raw.aeye_quality_near;
                break;
            case AEFaceQuality.QUALITY_FAR:
                // 文案和倒计时由 showFaceTooFar 防抖后再切
                break;
            case AEFaceQuality.QUALITY_BRIGHT:
                mId = R.string.aeye_quality_bright;
                voiceId = R.raw.aeye_quality_bright;
                break;
            case AEFaceQuality.QUALITY_DARK:
                mId = R.string.aeye_quality_dim;
                voiceId = R.raw.aeye_quality_dim;
                break;
            case AEFaceQuality.QUALITY_UNEVEN:
                mId = R.string.aeye_quality_uneven;
                break;
            case QUALITY_OUT:
                mId = R.string.aeye_quality_out;
                voiceId = R.raw.aeye_out;
                // 文案走 notifyOutOfFrameHint / commitGuideUi 防抖，避免与「请靠近一点」每帧对打
                break;
            case QUALITY_SIDE:
                mId = R.string.aeye_quality_side;
                break;
        }
        curVoice = voiceId;

        final int id = mId;
        final int playVoiceId = voiceId;
        final int qualityType = quality;
        if (textId != id) {
            textId = id;
            if (id == 0) {
                if (mQualityVoiceRunnable != null) {
                    mUIHandler.removeCallbacks(mQualityVoiceRunnable);
                    mQualityVoiceRunnable = null;
                }
                mUIHandler.sendEmptyMessage(UI_MSG_TVENVHINT_HIDE);
                if (handler != null && !isShowingCurrentPoseHint()) {
                    handler.flashDisplay(false, false);
                }
                return;
            }

            if (mQualityVoiceRunnable != null) {
                mUIHandler.removeCallbacks(mQualityVoiceRunnable);
            }
            mQualityVoiceRunnable = () -> {
                mQualityVoiceRunnable = null;
                if (!voiceTriggle || playVoiceId == 0 || !voice) {
                    return;
                }
                // 检测抖动：脸已回框则不播「请将脸移入框内」，避免口型动作文案配出框语音
                if ((qualityType == QUALITY_OUT || qualityType == AEFaceQuality.QUALITY_FAR)
                        && mFaceOK > 0) {
                    return;
                }
                if (qualityType == QUALITY_OUT || qualityType == AEFaceQuality.QUALITY_FAR) {
                    AudioUtils.playVoice(getApplication(), playVoiceId);
                } else {
                    AudioUtils.playVoiceIdle(getApplication(), playVoiceId);
                }
            };
            mUIHandler.postDelayed(mQualityVoiceRunnable, 250);
        }
    }


    public void showPoseSuccessMsg(final boolean display) {
        // 动作间隔不再展示「很好！请再次正视摄像头」
    }
	
	/*public void showHint(int textId, int color) {
		tvCheckHint.setText(textId);
		tvCheckHint.setVisibility(View.VISIBLE);
		tvCheckHint.setTextColor(color);
	}*/

    public void dismissHint() {
        if(tvCheckHint.getVisibility() == View.VISIBLE) {
            mUIHandler.sendEmptyMessage(UI_MSG_HINT_HIDE);
        }

    }

    /** 与 dismissHint 不同：主线程同步清空，避免与紧接着的成功提示异步冲突 */
    public void syncHideCheckHint() {
        if (tvCheckHint != null) {
            tvCheckHint.setVisibility(View.GONE);
            mDisplayedCheckHintResId = 0;
            mDisplayedCheckHintKey = null;
        }
    }

    /** 当前活体动作通过：不再展示「很好！请再次正视摄像头」类中间提示，直接进入下一动作。 */
    public void showPoseStepPassedBriefly() {
        // intentionally empty
    }

    /** 动作未通过或校验失败：底部红色提示 */
    public void showPoseStepFailedBriefly() {
        Runnable apply = new Runnable() {
            @Override
            public void run() {
                if (tvCheckHint == null || mInPlaceSuccessUi || mInPlaceFailUi) {
                    return;
                }
                clearCheckHintLeadingIcon();
                tvCheckHint.setVisibility(View.VISIBLE);
                tvCheckHint.setText(R.string.face_pose_fail_hint);
                tvCheckHint.setTextColor(ContextCompat.getColor(RecognizeActivity.this,
                        R.color.face_result_fail));
                mDisplayedCheckHintResId = R.string.face_pose_fail_hint;
                mDisplayedCheckHintKey = null;
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run();
        } else {
            runOnUiThread(apply);
        }
    }

    private int resolvePoseHintTextId(int poseId) {
        if (!AEFacePack.getInstance().isAlivePose()) {
            return 0;
        }
        if (poseId == AEFaceAlive.POSE_FACE_UP) {
            return R.string.aeye_face_up;
        }
        if (poseId == AEFaceAlive.POSE_FACE_DOWN) {
            return R.string.aeye_face_down;
        }
        if (poseId == AEFaceAlive.POSE_FACE_SHAKE) {
            return R.string.aeye_face_shake;
        }
        if (poseId == AEFaceAlive.POSE_MOUTH_OPEN) {
            return R.string.aeye_face_mouth;
        }
        if (poseId == AEFaceAlive.POSE_EYE_BLINK) {
            return R.string.aeye_face_blick;
        }
        return 0;
    }

    private int resolvePoseHintAudioId(int poseId) {
        if (!AEFacePack.getInstance().isAlivePose()) {
            return 0;
        }
        if (poseId == AEFaceAlive.POSE_FACE_UP) {
            return R.raw.aeye_up;
        }
        if (poseId == AEFaceAlive.POSE_FACE_DOWN) {
            return R.raw.aeye_down;
        }
        if (poseId == AEFaceAlive.POSE_FACE_SHAKE) {
            return R.raw.aeye_shake;
        }
        if (poseId == AEFaceAlive.POSE_MOUTH_OPEN) {
            return R.raw.aeye_mouth;
        }
        if (poseId == AEFaceAlive.POSE_EYE_BLINK) {
            return R.raw.aeye_eye;
        }
        return 0;
    }

    private boolean isShowingCurrentPoseHint() {
        Handler active = isLightAliveMode() ? lightHandler : handler;
        if (active == null || tvCheckHint == null || tvCheckHint.getVisibility() != View.VISIBLE) {
            return false;
        }
        int curPos = isLightAliveMode()
                ? lightHandler.getCurPos()
                : handler.getCurPos();
        int expectedId = resolvePoseHintTextId(curPos);
        return expectedId != 0 && mDisplayedCheckHintResId == expectedId;
    }

    private void applyCheckHintText(int textResId, int hintColorKind) {
        if (tvCheckHint == null || mInPlaceFailUi || mInPlaceSuccessUi || textResId == 0
                || mFaceMaskHintShowing || mFrontFaceHintShowing) {
            return;
        }
        if (mWaitingMultiFace
                && (textResId == R.string.aeye_quality_out || textResId == R.string.aeye_face_far)) {
            return;
        }
        if (mWaitingLightAbnormal
                && (textResId == R.string.aeye_quality_out || textResId == R.string.aeye_face_far)) {
            return;
        }
        if (shouldHoldInFrameHint()
                && textResId != R.string.aeye_quality_out
                && textResId != R.string.aeye_face_far) {
            return;
        }
        // 出框 UI 未提交前不刷动作口令，避免和「移入框内 / 靠近一点」对打
        if (mDisplayedGuideState != 1
                && textResId != R.string.aeye_quality_out
                && textResId != R.string.aeye_face_far) {
            return;
        }
        if ((textResId == R.string.aeye_quality_out || textResId == R.string.aeye_face_far)
                && shouldHoldOutHintRes(textResId)) {
            return;
        }
        if (isUpAndroid6) {
            int color = ContextCompat.getColor(this, hintColorResId(hintColorKind));
            if (mDisplayedCheckHintResId == textResId
                    && tvCheckHint.getVisibility() == View.VISIBLE
                    && tvCheckHint.getCurrentTextColor() == color
                    && tvCheckHint.getCompoundDrawables()[0] == null) {
                return;
            }
            if (tvCheckHint.getCompoundDrawables()[0] != null) {
                clearCheckHintLeadingIcon();
            }
            if (tvCheckHint.getVisibility() != View.VISIBLE) {
                tvCheckHint.setVisibility(View.VISIBLE);
            }
            if (tvCheckHint.getCurrentTextColor() != color) {
                tvCheckHint.setTextColor(color);
            }
            mSpecialVoiceHintResId = 0;
            tvCheckHint.setText(textResId);
            mDisplayedCheckHintResId = textResId;
            if (textResId == R.string.aeye_quality_out) {
                mDisplayedCheckHintKey = "aeye_quality_out";
                mOutHintAppliedAt = SystemClock.elapsedRealtime();
            } else if (textResId == R.string.aeye_face_far) {
                mDisplayedCheckHintKey = "face_far";
                mOutHintAppliedAt = SystemClock.elapsedRealtime();
            } else {
                mDisplayedCheckHintKey = null;
            }
            textId = textResId;
            cancelPendingOutVoiceIfPoseHint(textResId);
        } else {
            showShortToast(getString(textResId));
        }
    }

    private void cancelPendingOutVoiceIfPoseHint(int textResId) {
        if (textResId == R.string.aeye_quality_out || textResId == R.string.aeye_face_far) {
            return;
        }
        if (mQualityVoiceRunnable != null) {
            mUIHandler.removeCallbacks(mQualityVoiceRunnable);
            mQualityVoiceRunnable = null;
        }
    }

    private int hintColorResId(int kind) {
        // 闪光层可见时按闪光亮度选字色，避免白底白字 / 彩底蓝字看不清
        if (faceBgView != null && faceBgView.getVisibility() == View.VISIBLE) {
            double luminance = 0.299 * currentR + 0.587 * currentG + 0.114 * currentB;
            return luminance >= 180 ? R.color.face_theme_primary : R.color.white;
        }
        switch (kind) {
            case HINT_COLOR_SUCCESS:
                return R.color.face_result_success;
            case HINT_COLOR_ERROR:
                return R.color.face_result_fail;
            default:
                return R.color.face_theme_primary;
        }
    }
    private void showFaceStatus(final boolean face, final boolean voice) {
        Message msg = new Message();
        msg.obj = face;
        msg.what = UI_MSG_FACESTATUS;
        mUIHandler.sendMessage(msg);

        if (face) {
            // 纯炫彩回框不走 showAlivePose，keep_face 也不会改 textId，
            // 不重置的话下次 QUALITY_OUT 会被当成重复文案而不播报
            if (textId == R.string.aeye_quality_out || textId == R.string.aeye_face_far
                    || textId == R.string.aeye_face_near || textId == R.string.aeye_quality_near) {
                textId = 0;
            }
            if (isDecode) {
                mUIHandler.sendEmptyMessage(UI_MSG_TVENVHINT_HIDE);
            }
            // 口令/出框文案由 commitGuideUi 防抖后再切，避免边缘抖动闪字
        } else if (mPendingOutHintKey == null) {
            mPendingOutHintKey = "aeye_quality_out";
        }
    }

    /**
     * 当检测到合格的人脸并且出现在屏幕中时触发，开始动作判定
     */
    private void faceAppear() {
        if (AEFacePack.getInstance().isFaceAppearStartMode() && !faceDisplayed) {
            mUIHandler.sendEmptyMessage(UI_MSG_TIMEOUTCOUNT_SHOW);
            showAlivePose(handler.getCurPos(), false, false);
            // 10s 只由 onFaceEnteredGuide 在入框确认后启动，避免 QUALITY_OK 先闪 10s
        }
        faceDisplayed = true;
    }

    /*mFaceOK
     * -1 	 无人脸
     * 0	不确定
     * 1 	有人脸
     */
    public void showFaceOut(final boolean inRange) {
        showFaceOut(inRange, true);
    }

    public void showFaceOut(final boolean inRange, final boolean playVoice) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> showFaceOut(inRange, playVoice));
            return;
        }
        if (inRange) {
            mLightSeqResetDone = false;
            cancelPendingFarUi();
        } else {
            cancelPendingFarUi();
            if (isLightAliveMode()) {
                pauseLightFlashSequence();
                mLightSeqResetDone = true;
            }
        }
        if ((inRange && mFaceOK < 0) ||
                (!inRange && mFaceOK > 0) || mFaceOK == 0) {
            if (mFaceOK > 0) {
                mFaceOK = -1;
            } else if (mFaceOK < 0) {
                mFaceOK = 1;
            } else if (mFaceOK == 0) {
                if (inRange) {
                    mFaceOK = 1;
                } else {
                    mFaceOK = -1;
                }
            }
            sFaceOK = mFaceOK;
            if (isLightAliveMode() && !isIsFirstHasFace()) {
                setIsFirstHasFace(true);
            }
            if (aliveMode == AEFaceParam.ALIVEMODE_LIGHT && inRange && !mLightFlashStarted) {
                scheduleBeginLightFlash();
            }
            showFaceStatus(inRange, playVoice);
            if (isLightAliveMode()) {
                // 炫彩 / 动作+炫彩：脸不在圆形框内不转蓝弧，由检测线程确认入框后再开
                if (!inRange) {
                    updateScanRingForFace(false);
                }
            } else {
                updateScanRingForFace(inRange);
            }
            // 纯炫彩 / 已进闪光：入框与否由 notifyGuideOvalForTimeout 驱动。
            // 这里若因「检测到人脸」走 inRange=true，会误取消 20 秒并挡住出框文案。
            boolean ovalManagedSeparately = aliveMode == AEFaceParam.ALIVEMODE_LIGHT
                    || mLightFlashStarted;
            if (!ovalManagedSeparately) {
                if (inRange) {
                    onFaceEnteredGuide();
                } else {
                    onFaceLeftGuide();
                }
            }
        } else if (aliveMode == AEFaceParam.ALIVEMODE_LIGHT && inRange && !mLightFlashStarted) {
            scheduleBeginLightFlash();
        }
    }

    /** 炫彩 / 动作+炫彩：仅人脸在圆形引导框内时启动旋转蓝弧。 */
    public void setLightScanArcEnabled(boolean inGuideFrame) {
        if (!isLightAliveMode()) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> setLightScanArcEnabled(inGuideFrame));
            return;
        }
        updateScanRingForFace(inGuideFrame);
    }

    /**
     * 刚提示过「请离远一点」：极近距离导致人脸丢失时继续保留该提示，避免立刻切回「请将脸移入框内」。
     * 从「有人脸→无人脸」开始计时，超过保持时间才恢复为出框提示；期间不来回切换。
     */
    private boolean shouldKeepNearHintOnNoFace() {
        long now = SystemClock.elapsedRealtime();
        // 已展示过或刚检测到过近：贴近到丢失人脸时继续提示「请离远一点」
        boolean nearRecent = mNearHintActive
                || (mNearDetectedAt > 0 && now - mNearDetectedAt < 1500L);
        if (!nearRecent) {
            return false;
        }
        if (mFaceLostAt == 0L) {
            mFaceLostAt = now;
        }
        if (now - mFaceLostAt < NEAR_HINT_HOLD_ON_NO_FACE_MS) {
            return true;
        }
        // 长时间仍无人脸：不再保持，恢复「请将脸移入框内」
        mNearHintActive = false;
        mNearDetectedAt = 0L;
        mFaceLostAt = 0L;
        return false;
    }

    public void showNoFace() {
        // 无人脸优先级最高，立即清除遮挡/正脸状态，确保显示“请将脸移入框内”。
        cancelDistanceVoice();
        showFaceMaskHint(false);
        showFrontFaceHint(false);
        mFaceOK = -1;
        sFaceOK = mFaceOK;
        cancelPendingFarUi();
        // 极近距离时人脸检测可能直接丢失：刚提示过「请离远一点」则短暂保持，不切回「请将脸移入框内」
        mPendingOutHintKey = shouldKeepNearHintOnNoFace() ? "face_near" : "aeye_quality_out";
        if (isLightAliveMode()) {
            pauseLightFlashSequence();
            mLightSeqResetDone = false;
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    showFaceStatus(false, true);
                    updateScanRingForFace(false);
                    onFaceLeftGuide();
                }
            });
            return;
        }
        showFaceStatus(false, true);
        updateScanRingForFace(false);
        onFaceLeftGuide();
    }

    /** 当前是否处于「请离远一点」状态，供解码线程在丢脸时避免重复切出框提示。 */
    public boolean isNearHintActive() {
        return mNearHintActive;
    }

    /** 人脸出框时清除过近状态，确保提示切回「请将脸移入框内」。 */
    public void clearNearHintState() {
        mNearHintActive = false;
        mNearDetectedAt = 0L;
        mFaceLostAt = 0L;
    }

    /** 动作阶段通过后进入炫彩；可能由 DecodeHandlerLight 后台线程回调，需切主线程。 */
    public void setMotionAliveSuc() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::setMotionAliveSuc);
            return;
        }
        if (voiceTriggle) {
            new VoicePlayer(this).playVoice(R.raw.ding);
        }
        showHint("keep", HINT_COLOR_THEME);
        stopTimer();
        beginLightFlashSequence();
    }

    /** 动作+炫彩：闪光阶段人脸恢复后，仅重新开始色光采集，保留已通过的动作。 */
    public void resumeMotionLightFlash() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::resumeMotionLightFlash);
            return;
        }
        if (aliveMode != AEFaceParam.ALIVEMODE_MOTION_LIGHT
                || mLightFlashStarted || mFaceOK <= 0 || mWaitingLightAbnormal) {
            return;
        }
        // showNoFace 暂停色光后可能恢复了动作倒计时，重新进入炫彩前必须停掉。
        showHint("keep", HINT_COLOR_THEME);
        stopTimer();
        beginLightFlashSequence();
    }

    /**
     * 动作+炫彩：当前动作通过，切换到下一个动作的提示/语音。
     * 由解码线程回调，需切主线程。
     */
    public void onMotionLightPoseChanged(int poseId, boolean playVoice) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> onMotionLightPoseChanged(poseId, playVoice));
            return;
        }
        setPose(poseId);
        if (playVoice && voiceTriggle) {
            new VoicePlayer(this).playVoice(R.raw.ding);
            mPlayedPoseVoiceId = poseId;
        }
        showAlivePose(poseId, playVoice, false);
        if (shouldShowActionCountdown() && mFaceOK > 0) {
            restartTimer(AEFacePack.getInstance().getMotionTime());
        }
    }

    /** 炫彩闪光层是否正在展示 */
    private boolean isFlashing() {
        return faceBgView != null && faceBgView.getVisibility() == View.VISIBLE;
    }

    /**
     * 检测到人脸但人脸过小：提示靠近一点，与「无人脸」的「请将脸移入框内」区分。
     * 距离临界时需稳定一段时间再切，避免 10s 与「请靠近一点」来回跳。
     */
    public void showFaceTooFar() {
        showFaceDistanceHint(false);
    }

    /**
     * 检测到人脸且过近（脸过大/贴近镜头）：提示离远一点，与「无人脸」的「请将脸移入框内」区分。
     * 与 showFaceTooFar 共用防抖流程，只切换展示文案。
     */
    public void showFaceTooNear() {
        showFaceDistanceHint(true);
    }

    private void showFaceDistanceHint(final boolean near) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> showFaceDistanceHint(near));
            return;
        }
        mPendingFaceNear = near;
        if (near) {
            mNearDetectedAt = SystemClock.elapsedRealtime();
        }
        String key = near ? "face_near" : "face_far";
        if (key.equals(mDisplayedCheckHintKey) && mDisplayedGuideState < 0) {
            // 已在出框/无人脸流程时，不要把 pending 重新钉成距离提示
            if (!"aeye_quality_out".equals(mPendingOutHintKey)
                    && !"quality_out".equals(mPendingOutHintKey)) {
                mPendingOutHintKey = key;
            }
            return;
        }
        if (mPendingFarUiRunnable != null) {
            // 已在防抖等待，方向由 mPendingFaceNear 决定
            return;
        }
        // 与当前出框类提示不同且未到切换窗口：保持当前文案，防止「离远一点/移入框内」来回跳
        if (shouldHoldOutHintSwitch(key)) {
            return;
        }
        mPendingFarUiRunnable = this::applyFaceDistanceNow;
        if (mUIHandler != null) {
            mUIHandler.postDelayed(mPendingFarUiRunnable, FAR_UI_HOLD_MS);
        } else {
            applyFaceDistanceNow();
        }
    }

    private void cancelPendingFarUi() {
        if (mPendingFarUiRunnable != null && mUIHandler != null) {
            mUIHandler.removeCallbacks(mPendingFarUiRunnable);
        }
        mPendingFarUiRunnable = null;
    }

    private void applyFaceDistanceNow() {
        mPendingFarUiRunnable = null;
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return;
        }
        if (isLightAliveMode()) {
            pauseLightFlashSequence();
            mLightSeqResetDone = true;
        }
        if (mFaceOK > 0 || mFaceOK == 0) {
            mFaceOK = -1;
            sFaceOK = mFaceOK;
            updateScanRingForFace(false);
            Message statusMsg = Message.obtain();
            statusMsg.obj = false;
            statusMsg.what = UI_MSG_FACESTATUS;
            mUIHandler.sendMessage(statusMsg);
        }
        if (mQualityVoiceRunnable != null) {
            mUIHandler.removeCallbacks(mQualityVoiceRunnable);
            mQualityVoiceRunnable = null;
        }
        boolean near = mPendingFaceNear;
        mNearHintActive = near;
        // 本次应用说明当前有人脸，丢失计时清零，避免极近距离丢脸时过早超时误判
        mFaceLostAt = 0L;
        if (near) {
            mLastFaceNearAt = SystemClock.elapsedRealtime();
        }
        String key = near ? "face_near" : "face_far";
        mPendingOutHintKey = key;
        onFaceLeftGuide();
        notifyOutOfFrameHint(key);
        // 直接播距离提示语音，不依赖 commitGuideUi 的状态切换，避免被出框语音逻辑吞掉
        playDistanceVoice(near);
    }

    public void showTipAfterHasFace() {
        if (aliveMode == AEFaceParam.ALIVEMODE_LIGHT) {
            // 纯炫彩不展示「请正视摄像头」
            return;
        }
        int curPose = lightHandler != null ? lightHandler.getCurPos() : pose;
        int hintResId = resolvePoseHintTextId(curPose);
        // 与纯动作一致：同一动作只播一次口令，出框/过远再回框只恢复文案
        boolean playVoice = voiceTriggle && hintResId != 0 && mPlayedPoseVoiceId != curPose;
        if (playVoice) {
            mPlayedPoseVoiceId = curPose;
            textId = hintResId;
        }
        showAlivePose(curPose, playVoice, false);
    }

    /**
     * 连续超过配置的无人脸超时时间仍未在框内则验证失败，未配置时使用 20 秒；
     * 期间若重新入框则 {@link #cancelNoFaceFailTimer()}。
     * 第 15 项：首次进入检测从未入框；第 23 项：曾经入框后再出框。
     * 倒计时数字与「请将脸移入框内」在 {@link #commitGuideUi} 一并展示。
     */
    private void scheduleNoFaceFailAfterDelay() {
        startNoFaceCountdown();
    }

    private void startNoFaceCountdown() {
        // 出框文案走 Handler 消息，倒计时必须排在它后面，避免先出 20s 再出「请将脸移入框内」
        if (mUIHandler != null) {
            mUIHandler.post(this::startNoFaceCountdownNow);
            return;
        }
        startNoFaceCountdownNow();
    }

    private void startNoFaceCountdownNow() {
        if (mGuideOvalState == 1 || mWaitingMultiFace || mWaitingLightAbnormal) {
            return;
        }
        if (!shouldUseOutOfFrameFail()) {
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi) {
            return;
        }
        if (mCountdown.isNoFace()) {
            return;
        }
        // 出框文案尚未提交时先冻住并藏掉数字，等 commitGuideUi 与「请将脸移入框内」一起出
        if (mDisplayedGuideState != -1) {
            mCountdown.setFrozen(true);
            hideActionCountdown();
        }
        FaceActionConfig config = FaceActionConfigManager.getCached();
        int noFaceTimeoutSec = config != null
                ? config.getNoFaceTimeoutSec() : FaceActionConfig.DEFAULT_NO_FACE_TIMEOUT_SEC;
        long noFaceFailDelayMs = noFaceTimeoutSec * 1000L;
        long now = SystemClock.elapsedRealtime();
        if (mNoFaceSinceElapsedMs < 0) {
            mNoFaceSinceElapsedMs = now;
        }
        long elapsed = now - mNoFaceSinceElapsedMs;
        if (elapsed >= noFaceFailDelayMs) {
            failByNoFaceTimeout();
            return;
        }
        int remainSec = (int) Math.ceil((noFaceFailDelayMs - elapsed) / 1000.0);
        if (remainSec < 1) {
            remainSec = 1;
        }
        if (remainSec > noFaceTimeoutSec) {
            remainSec = noFaceTimeoutSec;
        }
        restartTimer(remainSec, FaceCountdownController.NO_FACE);
    }

    private void cancelNoFaceFailTimer() {
        mNoFaceSinceElapsedMs = -1L;
        if (mNoFaceFailRunnable != null) {
            mUIHandler.removeCallbacks(mNoFaceFailRunnable);
            mNoFaceFailRunnable = null;
        }
        if (mCountdown != null) {
            mCountdown.cancelKind(FaceCountdownController.NO_FACE);
        }
    }

    /**
     * 第 16 项：框内多人。连续 20s 仍多人则失败；回到单脸/无人脸则取消。
     * 解码线程可调用；非多人且当前未在等待时不切主线程。
     */
    public void notifyMultiFace(boolean many) {
        if (!many && !mWaitingMultiFace) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final boolean manyFaces = many;
            runOnUiThread(() -> notifyMultiFace(manyFaces));
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return;
        }
        if (many) {
            onMultiFaceDetected();
        } else {
            cancelMultiFaceFailTimer();
        }
    }

    private void onMultiFaceDetected() {
        if (isLightAliveMode()) {
            pauseLightFlashSequence();
            mLightSeqResetDone = true;
        }
        mFaceOK = -1;
        sFaceOK = -1;
        updateScanRingForFace(false);
        cancelGuideUiCommit();
        if (mQualityVoiceRunnable != null) {
            mUIHandler.removeCallbacks(mQualityVoiceRunnable);
            mQualityVoiceRunnable = null;
        }
        mGuideOvalState = -1;
        mDisplayedGuideState = -1;
        mCountdown.setFrozen(false);
        mCountdown.stashActionRemain();
        cancelNoFaceFailTimer();
        cancelLightAbnormalTimer(false);
        if (mMultiFaceSinceElapsedMs < 0) {
            mMultiFaceSinceElapsedMs = SystemClock.elapsedRealtime();
        }
        mWaitingMultiFace = true;
        showHint("more_people", HINT_COLOR_THEME);
        startMultiFaceCountdown();
    }

    private void startMultiFaceCountdown() {
        if (mUIHandler != null) {
            mUIHandler.post(this::startMultiFaceCountdownNow);
            return;
        }
        startMultiFaceCountdownNow();
    }

    private void startMultiFaceCountdownNow() {
        if (!shouldUseOutOfFrameFail()) {
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi) {
            return;
        }
        if (mCountdown.isMultiFace()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (mMultiFaceSinceElapsedMs < 0) {
            mMultiFaceSinceElapsedMs = now;
        }
        mWaitingMultiFace = true;
        long elapsed = now - mMultiFaceSinceElapsedMs;
        if (elapsed >= NO_FACE_FAIL_DELAY_MS) {
            failByMultiFace();
            return;
        }
        int remainSec = (int) Math.ceil((NO_FACE_FAIL_DELAY_MS - elapsed) / 1000.0);
        if (remainSec < 1) {
            remainSec = 1;
        }
        if (remainSec > NO_FACE_FAIL_SEC) {
            remainSec = NO_FACE_FAIL_SEC;
        }
        restartTimer(remainSec, FaceCountdownController.MULTI_FACE);
    }

    private void cancelMultiFaceFailTimer() {
        mWaitingMultiFace = false;
        mMultiFaceSinceElapsedMs = -1L;
        if (mCountdown != null) {
            mCountdown.cancelKind(FaceCountdownController.MULTI_FACE);
        }
    }

    private void failByMultiFace() {
        cancelMultiFaceFailTimer();
        cancelNoFaceFailTimer();
        cancelLightAbnormalTimer(false);
        noteLivenessFailForQrRecord();
        showInPlaceFailUi(false, getString(R.string.face_fail_multi_face_detail),
                FaceUniResultCodes.RESULT_MULTI_FACE);
    }

    /**
     * 第 17/18 项：环境光过暗/过亮。连续 20s 未调整则失败；恢复正常则取消。
     * {@code quality} 为 {@link AEFaceQuality#QUALITY_DARK} / {@link AEFaceQuality#QUALITY_BRIGHT}；
     * 其它值视为光线已正常。
     */
    public void notifyLightAbnormal(int quality) {
        notifyLightAbnormal(quality, false);
    }

    /**
     * 环境光异常上报。动作/纯炫彩/动作+炫彩在闪光开始前均判定，
     * 过暗/过亮环境提前提示并倒计时失败，避免跑到闪光阶段才以核验不过收尾。
     *
     * @param facePositionOk 解码侧已确认人脸几何位置可用（已排除出框/过远/过近）时为 true，
     *                       绕过椭圆框态门槛，避免「暗光→不入框→不提示」死锁
     */
    public void notifyLightAbnormal(int quality, boolean facePositionOk) {
        notifyLightAbnormal(quality, facePositionOk, false);
    }

    /**
     * @param bypassGrace 整帧环境光判定独立于预览曝光，无需等 2s 宽限，可立即提示；
     *                    宽限若被反复重置，黑暗环境会长时间提示不出来
     */
    public void notifyLightAbnormal(int quality, boolean facePositionOk, boolean bypassGrace) {
        boolean abnormal = quality == AEFaceQuality.QUALITY_DARK
                || quality == AEFaceQuality.QUALITY_BRIGHT;
        if (!abnormal && !mWaitingLightAbnormal) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final int q = quality;
            final boolean posOk = facePositionOk;
            final boolean bypass = bypassGrace;
            runOnUiThread(() -> notifyLightAbnormal(q, posOk, bypass));
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn) {
            return;
        }
        // 已进入色光阶段：屏幕亮度持续变化，无法判定环境光，不再提示
        if (mLightFlashStarted) {
            cancelLightAbnormalTimer(false);
            return;
        }
        // 出框 / 过远 / 入框防抖期间，边缘脸很容易被判过暗，不当成环境光；
        // 解码侧已确认位置可用时直接放行
        if (!facePositionOk && (mGuideOvalState != 1 || mDisplayedGuideState != 1)) {
            if (mWaitingLightAbnormal) {
                cancelLightAbnormalTimer(false);
            }
            return;
        }
        if (!abnormal) {
            notifyLightNormal();
            return;
        }
        if (!bypassGrace && !shouldAcceptLightAbnormal()) {
            return;
        }
        onLightAbnormal(quality);
    }

    /** 光线恢复正常（解码线程可调用） */
    public void notifyLightNormal() {
        if (!mWaitingLightAbnormal) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::notifyLightNormal);
            return;
        }
        cancelLightAbnormalTimer(true);
    }

    private void onLightAbnormal(int quality) {
        if (mWaitingMultiFace) {
            return;
        }
        if (mWaitingLightAbnormal && mLightAbnormalQuality == quality) {
            startLightAbnormalCountdown();
            return;
        }
        if (isLightAliveMode()) {
            pauseLightFlashSequence();
            mLightSeqResetDone = true;
        }
        mCountdown.stashActionRemain();
        cancelNoFaceFailTimer();
        if (mLightAbnormalQuality != quality) {
            mLightAbnormalSinceElapsedMs = SystemClock.elapsedRealtime();
        }
        if (mLightAbnormalSinceElapsedMs < 0) {
            mLightAbnormalSinceElapsedMs = SystemClock.elapsedRealtime();
        }
        mLightAbnormalQuality = quality;
        mWaitingLightAbnormal = true;
        showHint(lightAbnormalHintKey(), HINT_COLOR_THEME);
        if (voiceTriggle) {
            int voiceRes = quality == AEFaceQuality.QUALITY_BRIGHT
                    ? R.raw.aeye_quality_bright : R.raw.aeye_quality_dim;
            AudioUtils.playVoiceIdle(getApplication(), voiceRes);
        }
        startLightAbnormalCountdown();
    }

    private String lightAbnormalHintKey() {
        return mLightAbnormalQuality == AEFaceQuality.QUALITY_BRIGHT ? "light_bright" : "light_dark";
    }

    private void startLightAbnormalCountdown() {
        if (mUIHandler != null) {
            mUIHandler.post(this::startLightAbnormalCountdownNow);
            return;
        }
        startLightAbnormalCountdownNow();
    }

    private void startLightAbnormalCountdownNow() {
        if (!shouldUseOutOfFrameFail()) {
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi || mWaitingMultiFace) {
            return;
        }
        if (mCountdown.isLight()) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (mLightAbnormalSinceElapsedMs < 0) {
            mLightAbnormalSinceElapsedMs = now;
        }
        mWaitingLightAbnormal = true;
        long elapsed = now - mLightAbnormalSinceElapsedMs;
        if (elapsed >= NO_FACE_FAIL_DELAY_MS) {
            failByLightAbnormal();
            return;
        }
        int remainSec = (int) Math.ceil((NO_FACE_FAIL_DELAY_MS - elapsed) / 1000.0);
        if (remainSec < 1) {
            remainSec = 1;
        }
        if (remainSec > NO_FACE_FAIL_SEC) {
            remainSec = NO_FACE_FAIL_SEC;
        }
        restartTimer(remainSec, FaceCountdownController.LIGHT);
    }

    /**
     * @param resumeAction 光线恢复时，若人脸仍在框内则接着跑动作 10s
     */
    private void cancelLightAbnormalTimer(boolean resumeAction) {
        boolean wasWaiting = mWaitingLightAbnormal;
        mWaitingLightAbnormal = false;
        mLightAbnormalQuality = 0;
        mLightAbnormalSinceElapsedMs = -1L;
        if (mCountdown != null) {
            mCountdown.cancelKind(FaceCountdownController.LIGHT);
        }
        if (resumeAction && wasWaiting && mGuideOvalState == 1 && shouldShowActionCountdown()) {
            int sec = mCountdown.getActionRemainSec() > 0
                    ? mCountdown.getActionRemainSec()
                    : (int) AEFacePack.getInstance().getMotionTime();
            mCountdown.clearActionRemain();
            restartTimer(sec, FaceCountdownController.ACTION);
            restoreInFrameHint();
        }
    }

    private void failByLightAbnormal() {
        int quality = mLightAbnormalQuality;
        cancelLightAbnormalTimer(false);
        cancelNoFaceFailTimer();
        cancelMultiFaceFailTimer();
        noteLivenessFailForQrRecord();
        int detailRes = quality == AEFaceQuality.QUALITY_BRIGHT
                ? R.string.face_fail_light_bright_detail
                : R.string.face_fail_light_dark_detail;
        String exceptionCode = quality == AEFaceQuality.QUALITY_BRIGHT
                ? FaceUniResultCodes.RESULT_LIGHT_BRIGHT
                : FaceUniResultCodes.RESULT_LIGHT_DARK;
        showInPlaceFailUi(false, getString(detailRes), exceptionCode);
    }

    /** 无人脸及动作过程中出框超时，统一提示未检测到人脸。 */
    private String resolveLoseFaceFailDetail() {
        return getString(R.string.face_fail_no_face_detail);
    }

    /** 无人脸倒计时结束的两个入口统一处理，避免漏传 riskType 或误用动作超时文案。 */
    private void failByNoFaceTimeout() {
        cancelNoFaceFailTimer();
        noteLivenessFailForQrRecord();
        FaceVerifyLogManager.uploadNoFaceTimeout(getApplicationContext());
        showInPlaceFailUi(false, resolveLoseFaceFailDetail(), resolveLoseFaceFailCode());
    }

    /** 第 12 项 {@code 0412002} / 第 17 项 {@code 0414009} */
    private String resolveLoseFaceFailCode() {
        return faceDisplayed
                ? FaceUniResultCodes.RESULT_ACTION_OUT_OF_FRAME
                : FaceUniResultCodes.RESULT_NO_FACE_TIMEOUT;
    }


    /**
     * 原「未检测到人脸」弹窗（{@link R.layout#aeye_dialog_noface}），已改为取景页内联失败 UI。
     * 保留旧实现便于回溯。
     */
    public void showMessageBox() {
        scheduleNoFaceFailAfterDelay();
        /*
        handler.cancelDecodeTask();
        AlertDialog.Builder alert = new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_LIGHT);
        alert.setView(getLayoutInflater().inflate(R.layout.aeye_dialog_noface, null));
        alert.setPositiveButton(getString(android.R.string.ok), null);
        alert.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                if (AEFacePack.getInstance().isStrictMode()) {
                    prepareRecog();
                } else {
                    Log.d(TAG, "showMessageBox");
                    finishActivityByFail();
                }
            }
        });
        AlertDialog dialog = alert.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        dialog.show();
        Button btnPo = (Button) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        btnPo.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
        */
    }

    /**
     * 第 22 项：单动作超时（默认 10s），内联失败文案与第 23 项相同。
     */
    public void showTimeOutBox() {
        noteLivenessFailForQrRecord();
        showInPlaceFailUi(false, getString(R.string.face_fail_action_no_face_detail),
                FaceUniResultCodes.RESULT_ACTION_TIMEOUT);
        /*
        handler.cancelDecodeTask();
        AlertDialog.Builder alert = new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_LIGHT);
        alert.setView(getLayoutInflater().inflate(R.layout.aeye_dialog_timeout, null));
        alert.setPositiveButton(R.string.aeye_msg_retry, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                prepareRecog();
            }
        });
        alert.setNegativeButton(R.string.aeye_msg_cancel, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finishActivityByTimeOut();
            }
        });
        alert.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    finishActivityByTimeOut();
                    return true;
                }
                return false;
            }
        });
        AlertDialog dialog = alert.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        dialog.show();
        Button btnPo = (Button) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        btnPo.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
        */
    }

    /** 多人脸：内联失败提示（20s 未调整后由倒计时回调） */
    public void showManyPersonMessageBox() {
        failByMultiFace();
        /*
        handler.cancelDecodeTask();
        AlertDialog.Builder alert = new AlertDialog.Builder(this, AlertDialog.THEME_HOLO_LIGHT);
        View view = getLayoutInflater().inflate(R.layout.aeye_dialog_noface, null);
        alert.setView(view);
        TextView content = view.findViewById(R.id.content);
        content.setText(R.string.aeye_notice_morepeople);
        alert.setPositiveButton(getString(android.R.string.ok), null);
        alert.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                if (AEFacePack.getInstance().isStrictMode()) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            prepareRecog();
                        }
                    });
                } else {
                    Log.d(TAG, "showMessageBox");
                    finishActivityByFail();
                }
            }
        });
        AlertDialog dialog = alert.create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        dialog.show();
        Button btnPo = (Button) dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        btnPo.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
        */
    }
    public void showFaceRect(Rect rect, int width, int height,
                             boolean bMirror) {
        faceRect.drawFaceRect(rect, width, height, bMirror);
    }

    // ///////////////////////SurfaceHolder.Callback
    // 的三个重写方法///////////////////////////
    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        if (!hasSurface) {
            hasSurface = true;
            if (shouldKeepCameraOff()) {
                return;
            }
            initCamera(holder);
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width,
                               int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        hasSurface = false;
    }

    public CaptureActivityHandler getHandler() {
        return handler;
    }

    public void resetData() {
        isDecode = false;
        mFaceOK = 0;
        sFaceOK = 0;
        mGuideOvalState = 0;
        mDisplayedGuideState = 0;
        if (mCountdown != null) {
            mCountdown.resetSessionFlags();
        }
        mPendingOutHintKey = null;
        mPendingGuideUiIn = null;
        cancelGuideUiCommit();
        cancelPendingFarUi();
        faceDisplayed = false;
        mWaitingMultiFace = false;
        mMultiFaceSinceElapsedMs = -1L;
        mWaitingLightAbnormal = false;
        mLightAbnormalQuality = 0;
        mLightAbnormalSinceElapsedMs = -1L;
        textId = -1;
        mPlayedPoseVoiceId = Integer.MIN_VALUE;
        mFrontFaceHintShowing = false;
        mFaceMaskHintShowing = false;
        mSpecialVoiceHintResId = 0;

        mFinish = false;
    }

    /***********************************************************************************/

    public void finishActivityByOther(final int code, final String reason) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> finishActivityByOther(code, reason));
            return;
        }
        stopRingProgress();
        // 其它错误结束流程：不上报 status=2；避免 onDestroy 误报任务取消
        mQrRecordFinalized = true;
        FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), false,
                TextUtils.isEmpty(reason) ? String.valueOf(code) : reason);
        final AEFaceInterface listener = AEFacePack.getInstance().getInterface();
        if (listener == null || m_hasFinishReturn) {
            m_hasFinishReturn = true;
            finishFlowActivities();
            return;
        }
        m_hasFinishReturn = true;
        PictureManagerUtils.getPictureManager().setCode(code);
        buildLivenessJsonAsync(json -> {
            AEFaceCallbackHelper.dispatchFinish(listener, code, json, reason);
            finishFlowActivities();
        });
    }

    public void finishActivityByTimeOut() {
        showInPlaceFailUi(true, null);
    }

    public void finishActivityByUserCancel() {
        if (mFaceVerifying) {
            return;
        }
        stopRingProgress();
        markQrRecordCancelled();
        FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), false,
                getString(R.string.aeye_user_cancel));
        final AEFaceInterface listener = AEFacePack.getInstance().getInterface();
        if (listener == null || m_hasFinishReturn) {
            finishFlowActivities();
            return;
        }
        m_hasFinishReturn = true;
        PictureManagerUtils.getPictureManager().setCode(AEFaceParam.CODE_ERROR_CANCEL);
        buildLivenessJsonAsync(json -> {
            AEFaceCallbackHelper.dispatchFinish(listener, AEFacePack.ERROR_CANCEL, json);
            finishFlowActivities();
        });
    }

    public void finishActivityBySuccessful() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::finishActivityBySuccessful);
            return;
        }
        boolean isHook = DeviceSafeCheckUtils.isHook(this);
        if (isHook) {
            finishActivityByOther(AEFacePack.ERROR_DANGER_DEVICE,
                    getString(R.string.face_fail_device_unsafe_detail));
            return;
        }
        if (mInPlaceSuccessUi) {
            return;
        }
        if (isLightAliveMode()) {
            finishLightAliveSuccessful();
            return;
        }
        setFaceVerifying(true);
        stopRingProgress();
        if (handler != null) {
            handler.cancelDecodeTask();
        }

        // 动作活体本地通过即报结束日志，不绑定后续 faceIdent 提交结果
        FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), true, null);

        // 本地核验模式：不调用我方人脸核验接口，活体通过即视为成功，直接回调结果与图片数组。
        if (FaceVerifySession.isLocalVerifyOnly()) {
            onFaceVerifyPassed();
            return;
        }

        showInPlaceVerifying();

        buildLivenessJsonAsync(json -> {
            if (isFinishing()) {
                return;
            }
            if (TextUtils.isEmpty(json)) {
                onFaceVerifyFailed("采集结果组装失败");
                return;
            }
            FaceVerifyManager.submit(json, new FaceVerifyManager.Callback() {
                @Override
                public void onPassed(FaceIdentResult result) {
                    if (isFinishing()) {
                        return;
                    }
                    runOnUiThread(() -> onFaceVerifyPassed());
                }

                @Override
                public void onFailed(String message) {
                    onFailed(message, null);
                }

                @Override
                public void onFailed(String message, String backendErrorCode) {
                    if (isFinishing()) {
                        return;
                    }
                    runOnUiThread(() -> onFaceVerifyFailed(message, backendErrorCode));
                }
            });
        });
    }

    /**
     * 炫彩活体成功：组装 light JSON，可选 Thunder 校验，再走既有 FaceVerifyManager / 成功 UI。
     */
    private void finishLightAliveSuccessful() {
        setFaceVerifying(true);
        stopRingProgress();
        if (lightHandler != null) {
            lightHandler.cancelDecodeTask();
        }
        if (faceBgView != null) {
            hideFaceBgFlash();
        }
        try {
            CameraManagerLight.get(this).stopPreview();
        } catch (Exception ignored) {
        }

        Bitmap bitmap = AEyeLightAlive.getInstance().AEYE_CurrentSetImageData(4);
        if (bitmap == null) {
            finishActivityByOther(-15, "闪光颜色获取最佳图失败！");
            return;
        }
        // 与 demo 一致：用最后一帧预览 imgRect 放大到最佳图坐标系，保证五帧对齐口径统一
        Rect previewRect = PictureManagerUtilsLight.getPictureManager().getFaceRect();
        if (previewRect == null) {
            finishActivityByOther(-16, "获取最佳图人脸失败！");
            return;
        }
        int x = previewRect.centerX() * 2;
        int y = previewRect.centerY() * 2;
        int width = previewRect.width();
        Rect scaleRect = new Rect(x - width, y - width, x + width, y + width);
        Rect[] rects = new Rect[]{scaleRect};
        Log.e(TAG, "finishLightAlive frame=4, previewRect=" + previewRect
                + ", alignRect=" + scaleRect + ", img=" + bitmap.getWidth() + "x" + bitmap.getHeight()
                + ", colorSeq=" + AEFacePack.getInstance().getColorSeq());
        float[] mLandMark;
        try {
            mLandMark = AEyeLightAlive.getInstance().getBestBitLocation(rects, bitmap);
        } catch (Exception e) {
            e.printStackTrace();
            finishActivityByOther(AEFacePack.ERROR_FAIL, "关键点获取失败");
            return;
        }
        if (mLandMark == null) {
            finishActivityByOther(AEFacePack.ERROR_FAIL, "关键点为空");
            return;
        }
        AEyeLightAlive.getInstance().insetKeyPoints(4, mLandMark);
        int ret = AEyeLightAlive.getInstance().AEYE_GetImageData();
        Log.e(TAG, " finish light getImage ret : " + ret);
        if (ret != 0) {
            finishActivityByOther(AEFacePack.ERROR_FAIL, "炫彩算法返回失败 ret=" + ret);
            return;
        }
        Bitmap alignBitmap = AEyeLightAlive.getInstance().getAlignBitmap();
        Bitmap cuesBitmap = AEyeLightAlive.getInstance().getNormalCuesBitmap();
        String encodeDataBase64 = BitmapUtils.convertIconToString(cuesBitmap);
        String alignBitBase64 = BitmapUtils.convertIconToString(alignBitmap);
        final String lightJson = PictureManagerUtilsLight.getPictureManager()
                .getJsonString(encodeDataBase64, alignBitBase64);
        if (lightJson == null) {
            finishActivityByOther(AEFacePack.ERROR_FAIL, "炫彩结果组装失败");
            return;
        }
        mPendingLightJson = lightJson;
        // 炫彩 so 本地通过即报结束日志，不等 faceIdent
        FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), true, null);

        if (FaceVerifySession.isLocalVerifyOnly()) {
            runOnUiThread(this::onFaceVerifyPassed);
            return;
        }

        // UI 在主线程展示；组包/请求留在当前工作线程，避免大图 base64 堵主线程。
        runOnUiThread(() -> showInPlaceVerifying(false));
        submitColorVerify(lightJson, cuesBitmap);
    }

    private void submitColorVerify(final String lightJson, final Bitmap cuesBitmap) {
        final String seq = AEFacePack.getInstance().getColorSeq();
        // 动作+炫彩提交 PNG；纯炫彩完整预览帧使用 JPEG 90 降低上传体积。
        final JSONArray facePics = buildColorFacePics();
        final int expectedFacePicCount = aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT
                ? Math.max(0, Math.min(5, AEFacePack.getInstance().getAliveMotions())) + 1
                : 1;
        if (facePics == null || facePics.length() != expectedFacePicCount) {
            final String error = "人脸图数量异常，期望 " + expectedFacePicCount + " 张，实际 "
                    + (facePics == null ? 0 : facePics.length()) + " 张";
            runOnUiThread(() -> {
                cancelVerifyTimeout();
                setFaceVerifying(false);
                showInPlaceFailUi(false, error, true,
                        FaceUniResultCodes.RESULT_SERVICE_ERROR);
            });
            return;
        }
        // 最终提交的 colorPics 使用 JPEG 95，避免 PNG 经 Base64 后体积过大。
        final String alivePic = BitmapUtils.convertJpegToString(cuesBitmap, 95);
        final JSONArray colorPics = new JSONArray();
        colorPics.put(alivePic);
        scheduleVerifyTimeout(faceVerifyUiTimeoutMs());
        submitFaceVerifyWithColor(seq, facePics, colorPics);
    }

    /**
     * 动作+炫彩返回正脸及动作 PNG；纯炫彩只返回首张正脸完整帧 JPEG。
     */
    private JSONArray buildColorFacePics() {
        if (aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT) {
            return PictureManagerUtilsLight.getPictureManager().getMotionPicturesJson();
        }
        return PictureManagerUtilsLight.getPictureManager().getColorFullPicturesJson();
    }

    private void submitFaceVerifyWithJson(final String livenessJson) {
        FaceVerifyManager.submit(livenessJson, new FaceVerifyManager.Callback() {
            @Override
            public void onPassed(FaceIdentResult result) {
                if (isFinishing()) {
                    return;
                }
                runOnUiThread(() -> onFaceVerifyPassed());
            }

            @Override
            public void onFailed(String message) {
                onFailed(message, null);
            }

            @Override
            public void onFailed(String message, String backendErrorCode) {
                if (isFinishing()) {
                    return;
                }
                runOnUiThread(() -> onFaceVerifyFailed(message, backendErrorCode));
            }
        });
    }

    /** 炫彩活体提交核验：faceIdent 带 isColor/seq/colorPics */
    private void submitFaceVerifyWithColor(final String seq, final JSONArray facePics, final JSONArray colorPics) {
        final int recordPicCount = colorPics == null ? 0 : colorPics.length();
        FaceVerifyManager.submitColor(seq, facePics, colorPics, new FaceVerifyManager.Callback() {
            @Override
            public void onPassed(FaceIdentResult result) {
                // 每次平台请求记一行：分数 / check_color 由后台按任务 id 关联，这里留空
                LightCaptureRecorder.appendRecord(getApplicationContext(),
                        buildLightRecordLine(seq, recordPicCount, "通过"));
                if (isFinishing()) {
                    return;
                }
                runOnUiThread(() -> onFaceVerifyPassed());
            }

            @Override
            public void onFailed(String message) {
                onFailed(message, null);
            }

            @Override
            public void onFailed(String message, String backendErrorCode) {
                LightCaptureRecorder.appendRecord(getApplicationContext(),
                        buildLightRecordLine(seq, recordPicCount, "失败:" + message));
                if (isFinishing()) {
                    return;
                }
                runOnUiThread(() -> onFaceVerifyFailed(message, backendErrorCode));
            }
        });
    }

    /** 动作完成，等待后台人脸核验结果（默认启动 faceIdent 短超时） */
    private void showInPlaceVerifying() {
        showInPlaceVerifying(true);
    }

    /**
     * @param scheduleDefaultTimeout true：启动 25s faceIdent 兜底；false：仅展示 UI，
     *                               由调用方按 Thunder/faceIdent 阶段自行 {@link #scheduleVerifyTimeout(long)}
     */
    private void showInPlaceVerifying(boolean scheduleDefaultTimeout) {
        stopTimer();
        freezePreviewFrame();
        hideVerifySubtitle();
        if (ivVoice != null) {
            ivVoice.setVisibility(View.GONE);
        }
        hideActionCountdown();
        // 提交核验阶段显示旋转蓝弧：动作模式检测期已在转，炫彩/动作+炫彩需在此显式启动，
        // 否则「人脸核验中 / 核验通过」看不到圆弧提示。
        startVerifyingRingArc();
        showSubmitOverlay();
        if (tvCheckHint == null) {
            return;
        }
        tvCheckHint.setVisibility(View.VISIBLE);
        tvCheckHint.setText(R.string.face_verify_submitting);
        tvCheckHint.setTextColor(ContextCompat.getColor(this, R.color.face_theme_primary));
        clearCheckHintLeadingIcon();
        if (scheduleDefaultTimeout) {
            scheduleVerifyTimeout(faceVerifyUiTimeoutMs());
        }
        // scheduleDefaultTimeout=false 时不 cancel：调用方可能已在工作线程安排了 Thunder 长超时，
        // 若此处 cancel 会因 runOnUiThread 时序把刚设好的超时清掉。
    }

    /**
     * 进入「提交核验中」时，把扫描环对齐到与动作模式一致的取景态：可见 + 灰色轨道 + 进度归零。
     * 动作模式检测期已进入该态，此处对炫彩/动作+炫彩尤为必要——否则扫描环可能停留在旧状态，
     * 后续 {@link ScanRingAnimator#animateToSuccess()} 的「核验通过」蓝弧填充/绿环无从显示。
     */
    private void startVerifyingRingArc() {
        if (mInPlaceSuccessUi || mInPlaceFailUi || mScanRing == null) {
            return;
        }
        mScanRing.prepareVerifying();
    }

    /** 「人脸核验中」UI 兜底超时（faceIdent + queryVerifyResult 轮询） */
    private long faceVerifyUiTimeoutMs() {
        return FaceVerifyManager.recommendedUiTimeoutMs();
    }

    /** 核验请求挂死时，超时切到失败 UI，避免一直停在「人脸核验中」 */
    private void scheduleVerifyTimeout(long timeoutMs) {
        cancelVerifyTimeout();
        final long delay = timeoutMs > 0 ? timeoutMs : faceVerifyUiTimeoutMs();
        mVerifyTimeoutRunnable = () -> {
            mVerifyTimeoutRunnable = null;
            if (isFinishing() || !mFaceVerifying || mInPlaceFailUi || mInPlaceSuccessUi) {
                return;
            }
            onFaceVerifyFailed(getString(R.string.face_verify_network_timeout));
        };
        mUIHandler.postDelayed(mVerifyTimeoutRunnable, delay);
    }

    private void cancelVerifyTimeout() {
        if (mVerifyTimeoutRunnable != null) {
            mUIHandler.removeCallbacks(mVerifyTimeoutRunnable);
            mVerifyTimeoutRunnable = null;
        }
    }

    private void onFaceVerifyPassed() {
        if (mInPlaceFailUi || mInPlaceSuccessUi || isFinishing()) {
            return;
        }
        cancelVerifyTimeout();
        cancelGuideUiCommit();
        if (mCountdown != null) {
            mCountdown.setFrozen(false);
        }
        setFaceVerifying(false);
        mInPlaceSuccessUi = true;
        hideSubmitOverlay();
        // 查询核验结果已确认通过；不报 status=5（产品约定由后台/业务二次确认）
        // 结束日志已在本地活体通过时上报，此处不再按提交结果重报。
        mQrRecordFinalized = true;
        showInPlaceVerifySuccess();
        startSuccessAutoFinishCountdown();
    }

    private void onFaceVerifyFailed(String message) {
        onFaceVerifyFailed(message, null);
    }

    private void onFaceVerifyFailed(String message, String backendErrorCode) {
        cancelVerifyTimeout();
        setFaceVerifying(false);
        String failReason = TextUtils.isEmpty(message)
                ? getString(R.string.face_verify_submit_server_error)
                : message;
        markQrRecordNotPass();
        if (TextUtils.isEmpty(backendErrorCode)) {
            backendErrorCode = FaceUniResultCodes.submitSceneCode(failReason);
        }
        AEFacePack.getInstance().setPendingAuthStatusError(backendErrorCode, failReason);
        showInPlaceFailUi(false, failReason, true);
    }

    private void clearCheckHintLeadingIcon() {
        if (tvCheckHint != null) {
            tvCheckHint.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
        }
    }

    /** 检测成功：隐藏取景，展示人物图标 +「验证通过」，3 秒后关闭 */
    private void showInPlaceVerifySuccess() {
        freezePreviewFrame();
        hidePreviewForResult();
        hideVerifySubtitleForResult();
        if (ivVoice != null) {
            ivVoice.setVisibility(View.GONE);
        }
        hideActionCountdown();
        collapseTipColumnForResult();
        showResultPersonIcon(true);
        if (tvCheckHint == null) {
            return;
        }
        applyResultTitleStyle(R.color.face_result_success);
        tvCheckHint.setText(R.string.face_verify_passed);
        bindSuccessJumpHint(SUCCESS_AUTO_FINISH_SEC);
    }

    private void startSuccessAutoFinishCountdown() {
        if (mSuccessFinishRunnable != null) {
            mUIHandler.removeCallbacks(mSuccessFinishRunnable);
        }
        mSuccessRemainSec = SUCCESS_AUTO_FINISH_SEC;
        bindSuccessJumpHint(mSuccessRemainSec);
        mSuccessFinishRunnable = new Runnable() {
            @Override
            public void run() {
                mSuccessRemainSec--;
                if (mSuccessRemainSec <= 0) {
                    mSuccessFinishRunnable = null;
                    deliverSuccessCallbackAndFinish();
                    return;
                }
                bindSuccessJumpHint(mSuccessRemainSec);
                mUIHandler.postDelayed(this, 1000);
            }
        };
        final Runnable tick = mSuccessFinishRunnable;
        // 等结果文案完成布局后再开始减秒，避免第一帧还没画出来就变成 2S
        View anchor = tvFailDetail != null ? tvFailDetail : tvCheckHint;
        if (anchor != null) {
            anchor.post(() -> {
                if (mSuccessFinishRunnable != tick || isFinishing()) {
                    return;
                }
                mUIHandler.postDelayed(tick, 1000);
            });
        } else {
            mUIHandler.postDelayed(tick, 1000);
        }
    }

    private void bindSuccessJumpHint(int seconds) {
        if (tvFailDetail == null) {
            return;
        }
        String full = getString(R.string.face_verify_success_auto_jump, seconds);
        SpannableString sp = new SpannableString(full);
        String token = seconds + "S";
        int start = full.indexOf(token);
        if (start >= 0) {
            int color = ContextCompat.getColor(this, R.color.face_theme_primary);
            sp.setSpan(new ForegroundColorSpan(color), start, start + token.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        tvFailDetail.setVisibility(View.VISIBLE);
        tvFailDetail.setText(sp);
    }

    /** 出结果后隐藏取景/扫描环/闪光，只留结果文案 */
    private void hidePreviewForResult() {
        View panel = findViewById(R.id.face_preview_panel);
        if (panel != null) {
            panel.setVisibility(View.GONE);
        }
        View slot = findViewById(R.id.face_scan_ring_slot);
        if (slot != null) {
            slot.setVisibility(View.GONE);
        }
        if (mScanRing != null) {
            mScanRing.setVisible(false);
        }
        if (faceBgView != null) {
            hideFaceBgFlash();
        }
        if (ivPreviewFreeze != null) {
            ivPreviewFreeze.setVisibility(View.GONE);
        }
        collapseTipColumnForResult();
        // 失败/成功页把 SurfaceView 设为 GONE 后 Surface 会被销毁。
        // 若仍占着旧 Surface，隔很久再点「重新核验」startPreview 会黑屏。
        releaseCameraAfterPreviewHidden();
    }

    private void releaseCameraAfterPreviewHidden() {
        try {
            if (isLightAliveMode()) {
                CameraManagerLight.get(this).stopPreview();
                CameraManagerLight.get(this).closeDriver();
            } else {
                CameraManager.get(this).closeDriver();
            }
        } catch (Exception ignored) {
        }
        mCameraOpenInFlight = false;
    }

    /** 结果页收紧标题与详情间距，去掉扫描态下移占位和动作倒计时空位 */
    private void collapseTipColumnForResult() {
        if (faceTipColumn != null) {
            faceTipColumn.setMinimumHeight(0);
        }
        setFaceBlockTopGapVisible(false);
        if (faceResultTopGap != null) {
            faceResultTopGap.setVisibility(View.VISIBLE);
        }
        if (mCountdown != null) {
            mCountdown.hideForResult();
        }
    }

    private void restoreTipColumnAfterRetry() {
        if (faceTipColumn != null) {
            faceTipColumn.setMinimumHeight(getResources()
                    .getDimensionPixelSize(R.dimen.face_tip_column_min_height));
        }
        setFaceBlockTopGapVisible(true);
        if (faceResultTopGap != null) {
            faceResultTopGap.setVisibility(View.GONE);
        }
        hideActionCountdown();
        hideFailActions();
    }

    private void setFaceBlockTopGapVisible(boolean visible) {
        int vis = visible ? View.VISIBLE : View.GONE;
        if (faceBlockTopGap != null) {
            faceBlockTopGap.setVisibility(vis);
        }
        if (faceChromeBlockTopGap != null) {
            faceChromeBlockTopGap.setVisibility(vis);
        }
    }

    private void showPreviewAfterFailRetry() {
        View chromeScroll = findViewById(R.id.face_chrome_scroll);
        if (chromeScroll != null) {
            chromeScroll.scrollTo(0, 0);
        }
        View panel = findViewById(R.id.face_preview_panel);
        if (panel != null) {
            panel.setVisibility(View.VISIBLE);
        }
        View slot = findViewById(R.id.face_scan_ring_slot);
        if (slot != null) {
            slot.setVisibility(View.VISIBLE);
        }
        if (mScanRing != null) {
            mScanRing.setVisible(true);
        }
    }

    /** 蓝弧扫满后切换为绿色整圈，与产品稿第二张一致 */
    private void animateScanRingToSuccess() {
        if (mScanRing != null) {
            mScanRing.animateToSuccess();
        }
    }

    /**
     * 结束人脸核验流程：连同确认页等 SDK 页面一起销毁，避免确认页残留导致取景页结束后回不到发起页。
     */
    private void finishFlowActivities() {
        AEFacePack.getInstance().finishAllFaceFlowActivities();
    }

    private void deliverSuccessCallbackAndFinish() {
        if (isFinishing()) {
            return;
        }
        if (m_hasFinishReturn) {
            finishFlowActivities();
            return;
        }
        final AEFaceInterface listener = AEFacePack.getInstance().getInterface();
        if (listener == null) {
            m_hasFinishReturn = true;
            finishFlowActivities();
            return;
        }
        m_hasFinishReturn = true;
        PictureManagerUtils.getPictureManager().setCode(AEFaceParam.CODE_SUCCESS);
        if (isLightAliveMode() && !TextUtils.isEmpty(mPendingLightJson)) {
            final String json = mPendingLightJson;
            AEFaceCallbackHelper.dispatchFinish(
                    AEFacePack.getInstance().getInterface(), AEFacePack.SUCCESS, json);
            finishFlowActivities();
            return;
        }
        buildLivenessJsonAsync(json -> {
            AEFaceCallbackHelper.dispatchFinish(listener, AEFacePack.SUCCESS, json);
            finishFlowActivities();
        });
    }

    /** 采集结果 JSON 序列化回调（在主线程触发）。 */
    private interface OnLivenessJsonReady {
        void onReady(String json);
    }

    /**
     * 在子线程序列化采集结果 JSON（含 Base64 图片数组，可达 MB 级），完成后回到主线程回调。
     * 避免在主线程 {@code JSONObject.toString()} 阻塞导致 ANR（华为 P40Pro 等高分辨率机型尤甚）。
     */
    private void buildLivenessJsonAsync(final OnLivenessJsonReady callback) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String json = PictureManagerUtils.getPictureManager()
                        .getJsonString(RecognizeActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        callback.onReady(json);
                    }
                });
            }
        }, "AEFace-BuildJson").start();
    }

    public void finishActivityByFail() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::finishActivityByFail);
            return;
        }
        MLog.d(TAG, "finishActivityByFail");
        noteLivenessFailForQrRecord();
        showInPlaceFailUi(false, getString(R.string.face_fail_liveness_algorithm_detail),
                FaceUniResultCodes.RESULT_LIVENESS_FAIL);
    }

    /**
     * 取景页内联失败/超时（人物图标 + 红色「验证失败」+ 原因 + 重新核验/返回）。
     *
     * @param timeout      true=认证超时；false=活体/比对失败
     * @param customDetail 自定义原因文案，可为 null
     */
    public void showInPlaceFailUi(boolean timeout, String customDetail) {
        showInPlaceFailUi(timeout, customDetail, false, null);
    }

    /** 本地场景失败：点返回时 {@code onFinish} 回传 {@code exceptionCode}。 */
    public void showInPlaceFailUi(boolean timeout, String customDetail, String exceptionCode) {
        showInPlaceFailUi(timeout, customDetail, false, exceptionCode);
    }

    /**
     * @param submitFailure true=faceIdent 提交阶段失败（标题「核验失败」）；false=活体等失败（标题「验证失败」）
     */
    public void showInPlaceFailUi(boolean timeout, String customDetail, boolean submitFailure) {
        showInPlaceFailUi(timeout, customDetail, submitFailure, null);
    }

    public void showInPlaceFailUi(boolean timeout, String customDetail, boolean submitFailure,
                                  String exceptionCode) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(() -> showInPlaceFailUi(timeout, customDetail, submitFailure, exceptionCode));
            return;
        }
        if (mInPlaceFailUi || mInPlaceSuccessUi) {
            return;
        }
        cancelVerifyTimeout();
        setFaceVerifying(false);
        freezePreviewFrame();
        hidePreviewForResult();
        hideSubmitOverlay();
        cancelNoFaceFailTimer();
        cancelMultiFaceFailTimer();
        cancelLightAbnormalTimer(false);
        cancelGuideUiCommit();
        if (mCountdown != null) {
            mCountdown.setFrozen(false);
        }
        mInPlaceFailUi = true;
        mInPlaceFailIsTimeout = timeout;
        mInPlaceFailIsSubmit = submitFailure && !timeout;
        stopRingProgress();
        stopTimer();
        collapseTipColumnForResult();
        // 炫彩失败时也必须停 lightHandler / 色序定时器，避免后台仍在切色或占着解码
        if (isLightAliveMode()) {
            timeHandler.removeMessages(MSG_CODE_UPDATE);
            timeHandler.removeMessages(MSG_CODE_START);
            timeHandler.removeMessages(MSG_CODE_END);
            timeHandler.removeMessages(MSG_CODE_SAVE);
            if (lightHandler != null) {
                lightHandler.cancelDecodeTask();
            }
            if (faceBgView != null) {
                hideFaceBgFlash();
            }
        } else if (handler != null) {
            handler.cancelDecodeTask();
        }
        final String detail;
        if (!TextUtils.isEmpty(customDetail)) {
            detail = customDetail;
        } else if (timeout) {
            detail = getString(R.string.face_fail_timeout_detail);
        } else {
            String pending = AEFacePack.getInstance().getPendingFailDetail();
            detail = !TextUtils.isEmpty(pending)
                    ? pending
                    : getString(submitFailure
                    ? R.string.face_verify_submit_server_error
                    : R.string.face_fail_no_face_detail);
        }
        if (!timeout) {
            persistSceneExceptionCode(exceptionCode, detail);
        }
        final int titleRes = R.string.face_verify_failed;
        // 本地活体未通过/超时在出失败页时上报；faceIdent 提交失败不报（结束日志已在检测通过时打过）
        if (!submitFailure) {
            FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), false, detail);
        }

        syncHideCheckHint();
        hideVerifySubtitleForResult();
        if (ivVoice != null) {
            ivVoice.setVisibility(View.GONE);
        }
        showResultPersonIcon(false);
        if (tvCheckHint != null) {
            applyResultTitleStyle(R.color.face_result_fail);
            tvCheckHint.setText(titleRes);
        }
        if (tvFailDetail != null) {
            tvFailDetail.setVisibility(View.VISIBLE);
            tvFailDetail.setText(detail);
        }
        showFailActions();
    }

    /** 点「返回」时 onFinish 使用的场景码；第 21/22 项后台码已写入则不覆盖。 */
    private void persistSceneExceptionCode(String exceptionCode, String detail) {
        AEFacePack pack = AEFacePack.getInstance();
        if (!TextUtils.isEmpty(pack.getPendingBackendErrorCode())) {
            return;
        }
        if (!TextUtils.isEmpty(exceptionCode)) {
            pack.setPendingAuthStatusError(exceptionCode, detail);
        } else if (!TextUtils.isEmpty(detail)) {
            pack.setPendingFailDetail(detail);
        }
    }

    private void showFailActions() {
        if (faceFailActions != null) {
            faceFailActions.setVisibility(View.VISIBLE);
            // 按钮区初始为 GONE，显示后再请求一次 Insets，确保旧机型也能应用导航栏间距。
            FaceImmersiveStatusBar.bindBottomMargin(this, faceFailActions, 0);
        }
        if (btnFailRetry != null) {
            boolean hideRetry = mInPlaceFailIsSubmit
                    && isNonRetryableBackendCode(
                            AEFacePack.getInstance().getPendingBackendErrorCode());
            btnFailRetry.setVisibility(hideRetry ? View.GONE : View.VISIBLE);
        }
        if (btnFailOther != null) {
            btnFailOther.setVisibility(View.VISIBLE);
        }
    }

    /**
     * 提交核验接口返回这些业务错误码时任务已失效（如验核任务已过期），重试无意义，
     * 失败页不展示「重新核验」按钮（仅提交失败场景生效，不影响本地活体失败的重试）。
     */
    private static boolean isNonRetryableBackendCode(String code) {
        return "0412002".equals(code) || "0412003".equals(code) || "0412004".equals(code);
    }

    private void hideFailActions() {
        if (faceFailActions != null) {
            faceFailActions.setVisibility(View.GONE);
        }
        if (btnFailRetry != null) {
            btnFailRetry.setVisibility(View.GONE);
        }
        if (btnFailOther != null) {
            btnFailOther.setVisibility(View.GONE);
        }
    }

    private void showResultPersonIcon(boolean success) {
        if (faceResultIconWrap != null) {
            faceResultIconWrap.setVisibility(View.VISIBLE);
        }
        if (ivResultBadge != null) {
            ivResultBadge.setImageResource(success
                    ? R.drawable.ic_result_badge_success
                    : R.drawable.ic_result_badge_fail);
        }
    }

    private void hideResultPersonIcon() {
        if (faceResultIconWrap != null) {
            faceResultIconWrap.setVisibility(View.GONE);
        }
    }

    private void applyResultTitleStyle(int colorRes) {
        if (tvCheckHint == null) {
            return;
        }
        clearCheckHintLeadingIcon();
        tvCheckHint.setVisibility(View.VISIBLE);
        tvCheckHint.setGravity(Gravity.CENTER);
        tvCheckHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tvCheckHint.setTextColor(ContextCompat.getColor(this, colorRes));
    }

    private void restoreScanHintStyle() {
        if (tvCheckHint == null) {
            return;
        }
        clearCheckHintLeadingIcon();
        tvCheckHint.setGravity(Gravity.CENTER);
        tvCheckHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tvCheckHint.setTextColor(ContextCompat.getColor(this, R.color.face_theme_primary));
    }

    private void resetInPlaceFailUi() {
        mInPlaceFailUi = false;
        mInPlaceFailIsTimeout = false;
        mInPlaceFailIsSubmit = false;
        setFaceVerifying(false);
        // 炫彩失败若发生在闪光阶段，闪光层可能仍盖在预览上；重试前清掉，避免重新预览被色光遮住
        if (faceBgView != null) {
            hideFaceBgFlash();
        }
        unfreezePreviewFrame();
        showPreviewAfterFailRetry();
        restoreTipColumnAfterRetry();
        cancelNoFaceFailTimer();
        cancelMultiFaceFailTimer();
        cancelLightAbnormalTimer(false);
        faceDisplayed = false;
        mGuideOvalState = 0;
        mFaceOK = 0;
        sFaceOK = 0;
        if (tvFailDetail != null) {
            tvFailDetail.setVisibility(View.GONE);
        }
        hideFailActions();
        hideResultPersonIcon();
        restoreScanHintStyle();
        if (ivVoice != null) {
            ivVoice.setVisibility(View.VISIBLE);
        }
        hideActionCountdown();
        clearCheckHintLeadingIcon();
        if (tvCheckHint != null) {
            tvCheckHint.setVisibility(View.GONE);
        }
        if (mScanRing != null) {
            mScanRing.resetForRetry();
        }
        showVerifySubtitle();
    }

    private void hideVerifySubtitle() {
        if (tvHint != null) {
            tvHint.setVisibility(View.INVISIBLE);
        }
    }

    /** 结果页去掉副标题占位，避免图标被顶下去 */
    private void hideVerifySubtitleForResult() {
        if (tvHint != null) {
            tvHint.setVisibility(View.GONE);
        }
    }

    private void showVerifySubtitle() {
        if (tvHint != null) {
            tvHint.setVisibility(View.VISIBLE);
        }
    }

    private void onInPlaceFailRetry() {
        mFailRetryClickCount++;
        if (mFailRetryClickCount > MAX_FAIL_RETRY_CLICKS) {
            FaceNoticeDialog.show(this,
                    R.string.aeye_retry_too_many_title,
                    R.string.aeye_retry_too_many_message,
                    R.string.aeye_retry_too_many_confirm,
                    this::handleUserExit);
            return;
        }
        FaceVerifySession.resetEndLogSent();
        mQrRecordFinalized = false;
        AEFacePack.getInstance().setPendingFailDetail(null);
        QrRecordStatusManager.update(QrRecordStatus.VERIFYING);
        resetInPlaceFailUi();
        // 失败页会 GONE 掉 SurfaceView 并释放相机；不能只 startPreview。
        // 等 Surface 重建后走 initCamera（与 onResume 相同）。
        if (isLightAliveMode()) {
            destroyLightAliveForReinit();
            AEFacePack.getInstance().refreshLightColors(this, refreshed -> {
                if (isFinishing() || isDestroyed() || m_hasFinishReturn) {
                    return;
                }
                initColorFromServer();
                reopenCameraAfterFailRetry();
            });
            return;
        }
        reopenCameraAfterFailRetry();
    }

    /** 失败页重试：Surface 若已就绪立刻开相机，否则等 {@link #surfaceCreated}。 */
    private void reopenCameraAfterFailRetry() {
        if (isFinishing() || isDestroyed() || m_hasFinishReturn) {
            return;
        }
        mResumeFromBackground = false;
        SurfaceView surfaceView = findViewById(R.id.preview_view);
        if (surfaceView == null) {
            Log.e(TAG, "onInPlaceFailRetry: preview_view missing");
            return;
        }
        SurfaceHolder holder = surfaceView.getHolder();
        if (hasSurface || isSurfaceReady(holder)) {
            hasSurface = true;
            initCamera(holder);
        }
    }

    /** 「其他核验方式」：结束人脸流程所有页面并回到宿主认证方式选择首页 */
    private void exitToAuthMethodHome() {
        if (m_hasFinishReturn) {
            AEFacePack.getInstance().returnToHostAuthHome();
            return;
        }
        markQrRecordCancelled();
        m_hasFinishReturn = true;
        cancelNoFaceFailTimer();
        stopRingProgress();
        stopTimer();
        if (handler != null) {
            handler.cancelDecodeTask();
        }
        if (null != AEFacePack.getInstance().getInterface()) {
            PictureManagerUtils.getPictureManager().setCode(AEFaceParam.CODE_ERROR_CANCEL);
            AEFaceCallbackHelper.dispatchFinish(AEFacePack.getInstance().getInterface(),
                    AEFacePack.ERROR_OTHER_VERIFY, null);
        }
        AEFacePack.getInstance().returnToHostAuthHome();
    }

    /**
     * 用户主动退出：失败结果页点「返回」回传当前场景码；核验中途退出才是用户取消。
     */
    private void handleUserExit() {
        if (mFaceVerifying) {
            return;
        }
        if (mInPlaceFailUi) {
            exitAfterInPlaceFail();
            return;
        }
        finishActivityByUserCancel();
    }

    /**
     * 失败/超时态退出：向宿主回传准确的 {@link AEFacePack#ERROR_TIMEOUT} /
     * {@link AEFacePack#ERROR_FAIL}（区别于「其他核验方式」的 {@link AEFacePack#ERROR_OTHER_VERIFY}）。
     */
    private void exitAfterInPlaceFail() {
        if (m_hasFinishReturn) {
            finishFlowActivities();
            return;
        }
        stopRingProgress();
        final boolean timeout = mInPlaceFailIsTimeout;
        final boolean submitFail = mInPlaceFailIsSubmit;
        final String failDetail = timeout
                ? getString(R.string.face_fail_timeout_detail)
                : AEFacePack.getInstance().getPendingFailDetail();
        // 结束日志兜底（会话内去重；活体失败已在出失败页时报过）+ 二维码终态兜底
        FaceVerifyLogManager.uploadVerifyEnd(getApplicationContext(), false,
                TextUtils.isEmpty(failDetail)
                        ? getString(timeout ? R.string.aeye_recog_timeout
                        : (submitFail ? R.string.face_verify_failed : R.string.face_liveness_failed))
                        : failDetail);
        markQrRecordCancelled();
        final AEFaceInterface listener = AEFacePack.getInstance().getInterface();
        if (listener == null) {
            m_hasFinishReturn = true;
            finishFlowActivities();
            return;
        }
        m_hasFinishReturn = true;
        if (timeout) {
            if (handler != null) {
                listener.onPrompt(handler.getCurPos(), null);
            }
            PictureManagerUtils.getPictureManager().setCode(AEFaceParam.CODE_ERROR_TIME_OUT);
            buildLivenessJsonAsync(json -> {
                AEFaceCallbackHelper.dispatchFinish(listener, AEFacePack.ERROR_TIMEOUT, json);
                finishFlowActivities();
            });
        } else {
            PictureManagerUtils.getPictureManager().setCode(AEFaceParam.CODE_ERROR_ALIVE_FAILED);
            buildLivenessJsonAsync(json -> {
                AEFaceCallbackHelper.dispatchFinish(listener, AEFacePack.ERROR_FAIL, json, failDetail, submitFail,
                        AEFacePack.getInstance().getPendingBackendErrorCode());
                finishFlowActivities();
            });
        }
    }

    private boolean isScanRingBlocked() {
        return mFinish || m_hasFinishReturn || mInPlaceSuccessUi || mInPlaceFailUi || mFaceVerifying;
    }

    private void stopRingProgress() {
        if (mScanRing != null) {
            mScanRing.stop();
        }
    }

    /** 仅展示灰色轨道，不启动蓝色旋转弧（动画时钟保持，避免下一动作重开时卡顿） */
    private void prepareScanRingOverlay() {
        if (mScanRing != null) {
            mScanRing.prepare();
        }
    }

    /** 有人脸时启动蓝色旋转弧。纯动作无人脸延迟隐藏以免切动作停一帧；炫彩/动作+炫彩出框立即停。 */
    private void updateScanRingForFace(boolean hasFace) {
        if (isScanRingBlocked() || mScanRing == null) {
            return;
        }
        if (hasFace && mScanRing.isAvailable()) {
            cancelNoFaceFailTimer();
        }
        mScanRing.updateForFace(hasFace, isLightAliveMode());
    }

    public void showMessage(String s) {
        tvMaskHint.setText(s);
    }

    private final class CountdownHost implements FaceCountdownController.Host {
        @Override
        public boolean isCountdownBlocked() {
            return mInPlaceFailUi || mInPlaceSuccessUi || mFaceVerifying || mFinish || m_hasFinishReturn;
        }

        @Override
        public boolean shouldShowActionCountdown() {
            return RecognizeActivity.this.shouldShowActionCountdown();
        }

        @Override
        public boolean canShowCountdownNumber() {
            return RecognizeActivity.this.canShowCountdownNumber();
        }

        @Override
        public boolean shouldSkipActionTimer() {
            if (aliveMode == AEFaceParam.ALIVEMODE_LIGHT) {
                return true;
            }
            return aliveMode == AEFaceParam.ALIVEMODE_MOTION_LIGHT && mLightFlashStarted;
        }

        @Override
        public int displayedGuideState() {
            return mDisplayedGuideState;
        }

        @Override
        public Handler timerHandler() {
            return mUIHandler != null ? mUIHandler : handler;
        }

        @Override
        public void postToUi(Runnable r) {
            runOnUiThread(r);
        }

        @Override
        public void onCountdownFinished(int kind) {
            handleCountdownFinished(kind);
        }
    }

    private void handleCountdownFinished(int kind) {
        if (m_hasFinishReturn) {
            return;
        }
        if (kind == FaceCountdownController.NO_FACE) {
            failByNoFaceTimeout();
            return;
        }
        if (kind == FaceCountdownController.MULTI_FACE) {
            failByMultiFace();
            return;
        }
        if (kind == FaceCountdownController.LIGHT) {
            failByLightAbnormal();
            return;
        }
        if (kind == FaceCountdownController.ACTION) {
            noteLivenessFailForQrRecord();
            showInPlaceFailUi(false, getString(R.string.face_fail_action_no_face_detail),
                    FaceUniResultCodes.RESULT_ACTION_TIMEOUT);
            return;
        }

        if (AEFacePack.getInstance().isModelAllSide() &&
                AEFacePack.getInstance().isAliveOff()) {
            int side = handler.getNextSide();
            if (side <= IDConstants.SIDE_MAX) {
                showAlivePose(side, true, false);
                restartTimer(AEFacePack.getInstance().getMotionTime());
            } else if (IDConstants.SIDE_NUM == PictureManagerUtils.getPictureManager().getCurNum()) {
                finishActivityBySuccessful();
            }
            return;
        }
        if (AEFacePack.getInstance().isNoticeTimeout()) {
            if (faceDisplayed) {
                mUIHandler.sendEmptyMessage(UI_MSG_TIMEOUT_BOX);
            } else {
                Log.d(TAG, "finish showMessageBox ");
                mUIHandler.sendEmptyMessage(UI_MSG_MESSAGE_BOX);
            }
        } else {
            showInPlaceFailUi(true, null);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && mFaceVerifying) {
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (mFaceVerifying) {
            return;
        }
        handleUserExit();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (mFaceVerifying) {
                return true;
            }
            handleUserExit();
            return true;
        }

        return super.onKeyUp(keyCode, event);
    }

    /** 后台比对等未通过：上报 status=4，不传 failedType */
    private void markQrRecordNotPass() {
        markQrRecordNotPass(null);
    }

    /**
     * @param failedType 仅动作活体未通过 3 次时传 {@link QrRecordStatus.FailedType#LIVENESS_ACTION}；其它未通过为 null
     */
    private void markQrRecordNotPass(String failedType) {
        if (mQrRecordFinalized) {
            return;
        }
        mQrRecordFinalized = true;
        // queryVerifyResult 轮询结束后仍未拿到 4/5 已上报 status=2，勿再覆盖为 4
        if (QrRecordStatusManager.isTerminalReported()) {
            return;
        }
        QrRecordStatusManager.update(QrRecordStatus.NOT_PASS, failedType);
    }

    /** 用户返回 / 系统返回：status=6，必传 failedType=6（已取消） */
    private void markQrRecordCancelled() {
        if (mQrRecordFinalized) {
            return;
        }
        mQrRecordFinalized = true;
        if (QrRecordStatusManager.isTerminalReported()) {
            return;
        }
        QrRecordStatusManager.update(QrRecordStatus.TASK_CANCELLED,
                QrRecordStatus.FailedType.CANCELLED);
    }

    /**
     * 累计动作活体未通过次数；满 3 次上报 {@code status=4} + {@code failedType=1}。
     * 超时、后台比对失败不计入。
     */
    private void noteLivenessFailForQrRecord() {
        mLivenessFailCount++;
        if (mLivenessFailCount == 3) {
            markQrRecordNotPass(QrRecordStatus.FailedType.LIVENESS_ACTION);
        }
    }

    // ========== 炫彩颜色序列 / 闪光 UI ==========

    private void initColorFromServer() {
        int firstR = 255, firstG = 255, firstB = 255;
        ColorInfo colorInfoWhite = DataUtil.getColorInfo(firstR, firstG, firstB, "白色");
        ColorInfo colorInfoBlack = DataUtil.getColorInfo(0, 0, 0, "黑色");
        colorInfoList.clear();
        colorForSoList.clear();
        colorInfoList.add(colorInfoWhite);
        if (AEFacePack.getInstance().getmColor1() != null) {
            colorInfoList.add(AEFacePack.getInstance().getmColor1());
        }
        if (AEFacePack.getInstance().getmColor2() != null) {
            colorInfoList.add(AEFacePack.getInstance().getmColor2());
        }
        if (AEFacePack.getInstance().getmColor3() != null) {
            colorInfoList.add(AEFacePack.getInstance().getmColor3());
        }
        colorInfoList.add(colorInfoBlack);
        colorForSo = (firstB << 16) + (firstG << 8) + firstR;
        currentIndex = 0;
        for (int i = 0; i < colorInfoList.size(); i++) {
            ColorInfo colorInfo = colorInfoList.get(i);
            int colorSo = (colorInfo.getB() << 16) + (colorInfo.getG() << 8) + colorInfo.getR();
            colorForSoList.add(colorSo);
        }
    }

    private void lightInit() {
        lightInitWithMask(drawOvalMask());
    }

    private void lightInitWithMask(Bitmap bitmapMask) {
        isAeyeLightInit = true;
        try {
            int ret = AEyeLightAlive.getInstance().AEYE_AliveInit(this, bitmapMask);
            if (ret != 0) {
                isAeyeLightInit = false;
            }
            String version;
            try {
                version = AEyeLightAlive.getInstance().AEYE_GetVersion();
            } catch (Throwable ignore) {
                version = "";
            }
            Log.e(TAG, "****lightInit ret=" + ret + " , version : " + version);
        } catch (UnsatisfiedLinkError e) {
            // 常见原因：设备选择了 arm64 进程，但 APK 里没有对应 ABI 的 libLightAlive.so
            isAeyeLightInit = false;
            Log.e(TAG, "LightAlive.so load failed, disable light mode.", e);
        }
    }

    private Bitmap drawOvalMask() {
        if (faceBgView == null) {
            return null;
        }
        // 优先用与取景圆孔对齐的镂空，保证 native mask 与界面一致
        syncFlashHoleToPreviewPanel();
        int canvasW = faceBgView.getWidth();
        int canvasH = faceBgView.getHeight();
        RectF oval = CheckFaceView.getOvalRect();
        if (canvasW <= 0 || canvasH <= 0) {
            Display display = getWindowManager().getDefaultDisplay();
            canvasW = display.getWidth();
            canvasH = display.getHeight();
        }
        if (oval == null || oval.width() <= 0 || oval.height() <= 0) {
            float cx = canvasW / 2f;
            float cy = canvasH / 3f;
            float rx = canvasW / 3f;
            float ry = rx * 1.2f;
            oval = new RectF(cx - rx, cy - ry, cx + rx, cy + ry);
        }
        Log.e(TAG, "canvasW： " + canvasW + ", canvasH : " + canvasH + " , oval : " + oval);
        BitmapView bitmapView = new BitmapView(canvasW, canvasH, oval);
        Bitmap bitmapOnDraw = bitmapView.onDraw();
        if (bitmapOnDraw == null) {
            return null;
        }
        if (screenWidth <= 0) {
            screenWidth = canvasW;
        }
        if (screenHeight <= 0) {
            screenHeight = canvasH;
        }
        int a = canvasW - screenWidth;
        int b = Math.max(0, a / 2);
        int cutW = Math.min(screenWidth, canvasW - b);
        int cutH = Math.min(screenHeight, canvasH);
        Bitmap cutBitmap = Bitmap.createBitmap(bitmapOnDraw, b, 0, cutW, cutH);
        return BitmapUtils.scaleBitmap(cutBitmap, mPreviewWidth, mPreviewHeight);
    }

    private int upDataColor() {
        int color = -1;
        int len = colorInfoList.size();
        if (currentIndex >= len) {
            return -1;
        }
        isChangeColor = 0;
        ColorInfo colorInfo = colorInfoList.get(currentIndex);
        if (colorInfo != null) {
            color = Color.rgb(colorInfo.getR(), colorInfo.getG(), colorInfo.getB());
            currentB = colorInfo.getB();
            currentG = colorInfo.getG();
            currentR = colorInfo.getR();
        }
        changeColor(color, timeHandler);
        return 0;
    }

    private void changeColor(int color, Handler timeHandler) {
        if (faceBgView != null) {
            faceBgView.setOutColor(color, timeHandler);
        }
        // 每切换一屏色光同步提示字色（白屏用深蓝，彩屏用白字）
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyFlashChromeTextColors(true);
        } else {
            runOnUiThread(() -> applyFlashChromeTextColors(true));
        }
    }

    private final Handler timeHandler = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message msg) {
            super.handleMessage(msg);
            int ret;
            switch (msg.what) {
                case MSG_CODE_FINISH:
                    break;
                case MSG_CODE_START:
                    ret = upDataColor();
                    startRecogTime = System.currentTimeMillis();
                    FLogUtil.printLog("start*****************colorForSo: " + colorForSo);
                    if (ret == 0) {
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_SAVE, splitTime / 2);
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_UPDATE, splitTime);
                    }
                    break;
                case MSG_CODE_SAVE:
                    isSave = true;
                    break;
                case MSG_CODE_END:
                    isRecord = false;
                    break;
                case MSG_CODE_UPDATE:
                    timeHandler.removeMessages(MSG_CODE_UPDATE);
                    int index = currentIndex > 0 ? currentIndex : 0;
                    int count = getPicNumber(index);
                    if (count < MIN_FRAMES_PER_COLOR) {
                        Log.e(TAG, "update****************count : " + count
                                + " ===延迟===闪光颜色序列： " + index);
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_UPDATE, 300);
                        return;
                    }
                    if (currentIndex == 1) {
                        showHint("keep_face", HINT_COLOR_THEME);
                    }
                    ret = upDataColor();
                    if (ret == 0) {
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_SAVE, splitTime);
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_UPDATE, splitTime);
                    } else {
                        isRecord = false;
                        timeHandler.sendEmptyMessageDelayed(MSG_CODE_END, splitTime);
                    }
                    isFinish = false;
                    break;
                case MSG_CODE_COLOR_INDEX_UPDATE:
                    currentIndex++;
                    colorForSo = (currentB << 16) + (currentG << 8) + currentR;
                    FLogUtil.printLog("change color success=====currentIndex================"
                            + currentIndex + " , currentColor: " + colorForSo);
                    break;
                case MSG_CODE_AUDIO_DELAY:
                    timeHandler.removeMessages(MSG_CODE_AUDIO_DELAY);
                    curVoice = 0;
                    break;
                case MSG_CODE_PREPARE_DELAY:
                    prepareRecog();
                    break;
                default:
                    break;
            }
        }
    };
}