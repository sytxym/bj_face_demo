package com.aeye.face.uitls;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Environment;
import android.util.Log;

import com.aeye.face.verify.FaceVerifySession;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 炫彩采集调试记录。
 * <p>按任务 id（authRecordId）建文件夹：保存闪光对齐的 5 帧照片，
 * 并把每次平台请求记录追加到 record.txt，便于后台按任务 id 关联分数。</p>
 */
public final class LightCaptureRecorder {

    private static final String TAG = "LightCaptureRecorder";
    private static final String ROOT_DIR = "AeyeLightCapture";
    private static final String RECORD_FILE = "record.txt";

    private LightCaptureRecorder() {
    }

    /** 任务目录：&lt;外部私有目录&gt;/AeyeLightCapture/&lt;authRecordId&gt;/ */
    public static File getTaskDir(Context context) {
        String taskId = FaceVerifySession.getAuthRecordId();
        if (taskId == null || taskId.trim().isEmpty()) {
            taskId = "unknown";
        }
        File root = context != null ? context.getExternalFilesDir(ROOT_DIR) : null;
        if (root == null) {
            root = new File(Environment.getExternalStorageDirectory(), "FaceCollect/" + ROOT_DIR);
        }
        File dir = new File(root, taskId.trim());
        if (!dir.exists() && !dir.mkdirs()) {
            Log.e(TAG, "task dir unavailable: " + dir.getAbsolutePath());
            return null;
        }
        return dir;
    }

    /** 保存某个闪光颜色的整帧预览图（ARGB），每个颜色覆盖写一张。 */
    public static void saveColorFrame(Context context, int[] argb, int width, int height, int colorIndex) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) {
            return;
        }
        File dir = getTaskDir(context);
        if (dir == null) {
            return;
        }
        Bitmap bitmap = null;
        FileOutputStream fos = null;
        try {
            bitmap = Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888);
            fos = new FileOutputStream(new File(dir, "flash_" + (colorIndex + 1) + ".jpg"));
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos);
            fos.flush();
            Log.d(TAG, "saveColorFrame " + (colorIndex + 1) + " -> " + width + "x" + height);
        } catch (Exception e) {
            Log.e(TAG, "saveColorFrame " + (colorIndex + 1) + " failed: " + e.getMessage());
        } finally {
            closeQuietly(fos);
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    /** 追加一行记录到任务目录下的 record.txt。 */
    public static void appendRecord(Context context, String line) {
        if (line == null) {
            return;
        }
        File dir = getTaskDir(context);
        if (dir == null) {
            return;
        }
        BufferedWriter writer = null;
        try {
            writer = new BufferedWriter(new FileWriter(new File(dir, RECORD_FILE), true));
            writer.write(line);
            writer.newLine();
            writer.flush();
        } catch (Exception e) {
            Log.e(TAG, "append record failed: " + e.getMessage());
        } finally {
            closeQuietly(writer);
        }
    }

    /** 记录行使用的本地时间。 */
    public static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
        }
    }
}
