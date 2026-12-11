package com.app.shakesos;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

public class ShakeDetector implements SensorEventListener {
    public interface OnShakeListener{
        void onShake();
    }

    private static final float SHAKE_THRESHOLD_G = 3.0f;
    private static final int MIN_GAP_MS = 300;
    private static final int WINDOW_MS = 2000;
    private static final int REQUIRED_SHAKES = 3;

    private final OnShakeListener listener;
    private long lastShakeTime = 0;
    private long firstShaketime = 0;
    private int shakeCount = 0;

    public ShakeDetector(OnShakeListener listener){
        this.listener = listener;
    }

    @Override
    public void onSensorChanged(SensorEvent event){
        float gx = event.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = event.values[1] / SensorManager.GRAVITY_EARTH;
        float gz = event.values[2] / SensorManager.GRAVITY_EARTH;

        double gForce = Math.sqrt(gx * gx + gy * gy + gz * gz);

        android.util.Log.d("shake","gForce = " + gForce);
        if(gForce > SHAKE_THRESHOLD_G){
            long now = System.currentTimeMillis();

            if(now - lastShakeTime < MIN_GAP_MS) return;

            if(shakeCount == 0 || now - firstShaketime > WINDOW_MS){
                firstShaketime = now;
                shakeCount = 0;
            }

            lastShakeTime = now;
            shakeCount++;

            if(shakeCount >= REQUIRED_SHAKES){
                shakeCount = 0;
                listener.onShake();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy){

    }
}
