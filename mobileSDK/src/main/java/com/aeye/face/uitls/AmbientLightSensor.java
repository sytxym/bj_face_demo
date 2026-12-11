package com.aeye.face.uitls;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Log;

/**
 * 系统环境光传感器（TYPE_LIGHT，单位 lux）。
 *
 * 绝大多数安卓手机都带该传感器（系统自动亮度即依赖它），但平板、模拟器、
 * 部分低端设备可能没有，因此必须允许不可用，由摄像头整帧亮度判定兜底。
 * 屏幕本身不会影响该传感器读数，能真实反映环境照度，是黑暗环境检测的首选。
 */
public class AmbientLightSensor implements SensorEventListener {

    private static final String TAG = "AmbientLightSensor";
    /** 低于该照度视为暗环境；行业参考：<10 lux 为暗环境，10~100 为普通室内 */
    private static final float DARK_LUX = 10f;
    /** 高于该照度视为过亮；10~500 为室内，晴天户外可达 10000~100000 lux */
    private static final float BRIGHT_LUX = 10000f;

    private final SensorManager mSensorManager;
    private final Sensor mSensor;
    private volatile float mLux = -1f;

    public AmbientLightSensor(Context context) {
        mSensorManager = (SensorManager) context.getApplicationContext()
                .getSystemService(Context.SENSOR_SERVICE);
        mSensor = mSensorManager == null ? null
                : mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
    }

    /** 设备是否有环境光传感器 */
    public boolean isAvailable() {
        return mSensor != null;
    }

    public void start() {
        if (mSensor == null || mSensorManager == null) {
            return;
        }
        try {
            mSensorManager.registerListener(this, mSensor,
                    SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Throwable t) {
            Log.e(TAG, "register light sensor failed", t);
        }
    }

    public void stop() {
        if (mSensorManager == null) {
            return;
        }
        try {
            mSensorManager.unregisterListener(this);
        } catch (Throwable ignored) {
        }
    }

    /** 最近一次照度值；无传感器或还没回调时返回 -1 */
    public float getLux() {
        return mLux;
    }

    public boolean hasReading() {
        return mLux >= 0f;
    }

    public boolean isDark() {
        return mLux >= 0f && mLux < DARK_LUX;
    }

    public boolean isBright() {
        return mLux >= BRIGHT_LUX;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor != null && event.sensor.getType() == Sensor.TYPE_LIGHT
                && event.values != null && event.values.length > 0) {
            mLux = event.values[0];
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
