package com.aeye.face.uitls;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Log;

import com.aeye.android.data.AEFaceInfo;
import com.aeye.android.uitls.BitmapUtils;
import com.aeye.face.AEFacePack;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;

public class PictureManagerUtilsLight {
    private static PictureManagerUtilsLight instance = null;
    private int m_picNum = 0;
    private int m_MaxPicNum = 5;
    private String[] m_Pics = null;
    private String[] m_PicSigns = null;
    private ArrayList<String> mAlive = null;
    private ArrayList<String> mAliveSign = null;
    private Rect[] m_Faces = null;
    /** 动作+炫彩：正脸及动作原图，与炫彩 images[] 分开保存。 */
    private final ArrayList<String> mMotionPics = new ArrayList<>();
    /** 纯炫彩：提交核验的完整预览帧 JPEG，不影响算法裁剪图。 */
    private final ArrayList<String> mColorFullPics = new ArrayList<>();
    /** 当前纯炫彩核验图的模糊度，分数越低越清晰。 */
    private float mColorFullPicBlur = Float.MAX_VALUE;
    /** 当前纯炫彩核验图的双眼睁开分数，优先选择高分帧。 */
    private float mColorFullPicEyeOpen = -1.0f;

    public static PictureManagerUtilsLight getPictureManager() {
        if (instance == null)
            instance = new PictureManagerUtilsLight();
        return instance;
    }

    public static void destroyManager() {
        instance = null;
    }

    private PictureManagerUtilsLight() {
        mAlive = new ArrayList<String>();
        mAliveSign = new ArrayList<>();
    }

    public synchronized void setPicNum(int num) {
        m_Pics = new String[num];
        m_PicSigns = new String[num];
        m_Faces = new Rect[num];
        m_picNum = 0;
        m_MaxPicNum = num;
    }

    public synchronized void resetPictureManager() {
        m_picNum = 0;
        m_Pics = new String[m_MaxPicNum];
        m_PicSigns = new String[m_MaxPicNum];
        m_Faces = new Rect[m_MaxPicNum];
        mAlive.clear();
        mAliveSign.clear();
        mColorFullPics.clear();
        mColorFullPicBlur = Float.MAX_VALUE;
        mColorFullPicEyeOpen = -1.0f;
    }

    public synchronized void addOnePictureInfo(AEFaceInfo bitRect, int curPos) {
        Log.e("LIULU","add pic : "+curPos+", mPicNum : "+m_picNum+" ,maxPic : "+m_MaxPicNum);
        if (bitRect == null || bitRect.faceBitmap == null || bitRect.faceBitmap.isRecycled()
                || m_Pics == null || m_PicSigns == null || m_Faces == null
                || curPos < 0 || curPos > m_picNum || m_picNum < 0
                || m_picNum >= m_MaxPicNum || m_picNum >= m_Pics.length) {
            Log.w("LIULU", "skip invalid color picture");
            return;
        }
        int index = m_picNum;
        m_Faces[index] = bitRect.imgRect;
        m_PicSigns[index] = SMUtil.BitmapSM2Sign(bitRect.faceBitmap);
        // 算法图保持原尺寸和坐标，仅将加密前编码由 PNG 改为 JPEG 95，降低上传体积。
        ByteArrayOutputStream jpegStream = new ByteArrayOutputStream();
        bitRect.faceBitmap.compress(Bitmap.CompressFormat.JPEG, 95, jpegStream);
        m_Pics[index] = SMUtil.DataSM4Encode(decryptKey, jpegStream.toByteArray());
        m_picNum = index + 1;
        FLogUtil.printLog("add pic success nums : "+m_picNum);
    }


    private String decryptKey = "E3A03D4A1586F6952F0E699344D0F4E2";

    public void addAliveImage(Bitmap alive) {
        mAliveSign.add(SMUtil.BitmapSM2Sign(alive));
        mAlive.add(SMUtil.DataSM4Encode(decryptKey, alive));
    }

    /** 新动作会话开始时调用；进入炫彩阶段时不能清空。 */
    public synchronized void resetMotionPictures() {
        mMotionPics.clear();
    }

    /** 与纯动作一致：按原始宽高比缩放，最长边不超过 640，避免拉伸且控制图片大小。 */
    private static Bitmap scaleToMax640(Bitmap bitmap) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int max = Math.max(w, h);
        if (max <= 640) {
            return bitmap;
        }
        float scale = 640f / max;
        return Bitmap.createScaledBitmap(bitmap, Math.round(w * scale), Math.round(h * scale), true);
    }

    /** 与纯动作一致：保留完整预览帧原始宽高比，按比例缩放，避免人脸拉伸。 */
    public synchronized void addMotionPicture(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        int actionCount = Math.max(0, Math.min(5, AEFacePack.getInstance().getAliveMotions()));
        int maxCount = actionCount + 1;
        if (mMotionPics.size() >= maxCount) {
            return;
        }
        Bitmap scaledBitmap = scaleToMax640(bitmap);
        try {
            mMotionPics.add(BitmapUtils.convertJpegToString(scaledBitmap, 95));
            Log.i("FaceImageSize", "motion+color capture index=" + mMotionPics.size()
                    + ", expected=" + maxCount + ", size=" + scaledBitmap.getWidth() + "x" + scaledBitmap.getHeight());
        } finally {
            if (scaledBitmap != bitmap && !scaledBitmap.isRecycled()) {
                scaledBitmap.recycle();
            }
        }
    }

    public synchronized JSONArray getMotionPicturesJson() {
        JSONArray result = new JSONArray();
        for (String picture : mMotionPics) {
            result.put(picture);
        }
        return result;
    }

    /** 优先保留双眼睁开分数高的帧，同分再比较模糊度；按原始宽高比缩放，不拉伸。 */
    public synchronized void addColorFullPicture(Bitmap bitmap, float blur, float eyeOpen) {
        if (bitmap == null || bitmap.isRecycled()) {
            return;
        }
        if (!mColorFullPics.isEmpty()) {
            boolean eyeBetter = eyeOpen > mColorFullPicEyeOpen + 0.0001f;
            boolean sameEyeAndClearer = Math.abs(eyeOpen - mColorFullPicEyeOpen) <= 0.0001f
                    && blur < mColorFullPicBlur;
            if (!eyeBetter && !sameEyeAndClearer) {
                return;
            }
        }
        Bitmap scaledBitmap = scaleToMax640(bitmap);
        try {
            String picture = BitmapUtils.convertJpegToString(scaledBitmap, 95);
            if (mColorFullPics.isEmpty()) {
                mColorFullPics.add(picture);
            } else {
                mColorFullPics.set(0, picture);
            }
            mColorFullPicBlur = blur;
            mColorFullPicEyeOpen = eyeOpen;
            Log.i("FaceImageSize", "color full-frame selected blur=" + blur
                    + ", eyeOpen=" + eyeOpen + ", size=" + scaledBitmap.getWidth() + "x" + scaledBitmap.getHeight());
        } finally {
            if (scaledBitmap != bitmap && !scaledBitmap.isRecycled()) {
                scaledBitmap.recycle();
            }
        }
    }

    public synchronized JSONArray getColorFullPicturesJson() {
        JSONArray result = new JSONArray();
        for (String picture : mColorFullPics) {
            result.put(picture);
        }
        return result;
    }

    public synchronized Rect getFaceRect() {
        // 纯炫彩在闪光阶段反复「过近→整轮作废」会把 m_picNum 清零；若成功回调早于图片采集完成，
        // m_picNum 可能仍为 0，此时 m_Faces[-1] 会抛 ArrayIndexOutOfBoundsException。
        if (m_Faces == null || m_picNum <= 0 || m_picNum > m_Faces.length) {
            return null;
        }
        return m_Faces[m_picNum - 1];
    }

    public int getCurNum() {
        return m_picNum;
    }

    private String getJsonBody(String aliveEncodeData) {
        try {
            JSONArray imageJson = new JSONArray();
            JSONArray imageSignJson = new JSONArray();
            JSONArray rectJson = new JSONArray();
            JSONArray aliveJson = new JSONArray();
            JSONArray aliveSignJson = new JSONArray();
            FLogUtil.printLog("add pic  result  mPics : "+m_Pics.length);
            for (int i = 0; i < m_picNum; i++) {
                imageJson.put(m_Pics[i]);
                imageSignJson.put(m_PicSigns[i]);
                rectJson.put(m_Faces[i].flattenToString());
            }
            for (int i = 0; i < mAlive.size(); i++) {
                aliveJson.put(mAlive.get(i));
                aliveSignJson.put(mAliveSign.get(i));
            }
            JSONObject json = new JSONObject();
            json.put("images", imageJson);
            json.put("imageSign", imageSignJson);
            json.put("alive", aliveJson);
            json.put("aliveSign", aliveSignJson);
            json.put("rect", rectJson);
            json.put("picnum", m_picNum + "");

            json.put("bioType", "1");
            json.put("channel", "005");
            json.put("isCompress", true);
            json.put("isCrypt", false);
            json.put("pubKey", SMUtil.getPubKey());
            json.put("decryptKey", decryptKey);
            json.put("sequnce", AEFacePack.getInstance().getColorSeq());
            if(aliveEncodeData !=null){
//                json.put("lightData", Base64.encodeToString(encodeData, 2));
                json.put("lightData", aliveEncodeData);
            }

            return json.toString();
        } catch (JSONException e) {
            e.printStackTrace();
            return "JSONException error!";
        }
    }

    private String getJsonBody(String aliveEncodeData,String alignBitBase64) {
        try {
            JSONArray imageJson = new JSONArray();
            JSONArray imageSignJson = new JSONArray();
            JSONArray rectJson = new JSONArray();
            JSONArray aliveJson = new JSONArray();
            JSONArray aliveSignJson = new JSONArray();
            FLogUtil.printLog("add pic  result align  mPics : "+m_Pics.length);
            for (int i = 0; i < m_picNum; i++) {
                imageJson.put(m_Pics[i]);
                if(m_PicSigns !=null && m_PicSigns[i] !=null)
                imageSignJson.put(m_PicSigns[i]);
                if(m_Faces !=null && m_Faces[i] !=null)
                rectJson.put(m_Faces[i].flattenToString());
            }
            for (int i = 0; i < mAlive.size(); i++) {
                aliveJson.put(mAlive.get(i));
                aliveSignJson.put(mAliveSign.get(i));
            }
            JSONObject json = new JSONObject();
            json.put("images", imageJson);
            json.put("imageSign", imageSignJson);
            json.put("alive", aliveJson);
            json.put("aliveSign", aliveSignJson);
            json.put("rect", rectJson);
            json.put("picnum", m_picNum + "");

            json.put("bioType", "1");
            json.put("channel", "005");
            json.put("isCompress", true);
            json.put("isCrypt", false);
            json.put("pubKey", SMUtil.getPubKey());
            json.put("decryptKey", decryptKey);
            json.put("sequnce", AEFacePack.getInstance().getColorSeq());
            if(aliveEncodeData !=null){
//                json.put("lightData", Base64.encodeToString(encodeData, 2));
                json.put("lightData", aliveEncodeData);
            }

            if(alignBitBase64 !=null){
                json.put("alignData", alignBitBase64);
            }

            return json.toString();
        } catch (JSONException e) {
            e.printStackTrace();
            return "JSONException error!";
        }
    }
//    private String getJsonBody() {
//        try {
//            JSONArray imageJson = new JSONArray();
//            JSONArray imageSignJson = new JSONArray();
//            JSONArray rectJson = new JSONArray();
//            JSONArray aliveJson = new JSONArray();
//            JSONArray aliveSignJson = new JSONArray();
//            for (int i = 0; i < m_picNum; i++) {
//				imageJson.put(m_Pics[i]);
//                imageJson.put("加密图片" + i);
//                imageSignJson.put("图片签名" + i);
//                rectJson.put(m_Faces[i].flattenToString());
//
//
//            }
//            for (int i = 0; i < mAlive.size(); i++) {
//                aliveJson.put("加密活体图片" + i);
//                aliveSignJson.put("活体图片签名" + i);
//            }
//            JSONObject json = new JSONObject();
//            json.put("images", imageJson);
//            json.put("imageSign", imageSignJson);
//            json.put("alive", aliveJson);
//            json.put("aliveSign", aliveSignJson);
//            json.put("rect", rectJson);
//            json.put("picnum", m_picNum);
//
//            json.put("bioType", "1");
//            json.put("channel", "005");
//            json.put("isCompress", true);
//            json.put("isCrypt", false);
//            json.put("pubKey", "公钥");
//            json.put("decryptKey", "密钥");
//
//            return json.toString();
//        } catch (JSONException e) {
//            e.printStackTrace();
//            return "JSONException error!";
//        }
//    }

    public String getJsonString(String aliveEncodeData) {
        if (m_picNum == 0)
            return null;
        try {
            return getJsonBody(aliveEncodeData);
        } catch (Exception e) {
            e.printStackTrace();
        }

        return null;
    }

    public String getJsonString(String aliveEncodeData,String alignBitBase64) {
        if (m_picNum == 0)
            return null;
        try {
            return getJsonBody(aliveEncodeData,alignBitBase64);
        } catch (Exception e) {
            e.printStackTrace();
        }

        return null;
    }

    private static String bytesToHexString(byte[] src) {
        StringBuilder stringBuilder = new StringBuilder("");
        if (src == null || src.length <= 0) {
            return null;
        }
        for (int i = 0; i < src.length; i++) {
            int v = src[i] & 0xFF;
            String hv = Integer.toHexString(v);
            if (hv.length() < 2) {
                stringBuilder.append(0);
            }
            stringBuilder.append(hv);
        }
        return stringBuilder.toString();
    }

}
