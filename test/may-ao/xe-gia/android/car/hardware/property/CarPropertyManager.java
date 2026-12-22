package android.car.hardware.property;

import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.util.Log;

import java.util.LinkedHashMap;
import java.util.Map;

public class CarPropertyManager {
    public interface CarPropertyEventCallback {
        void onChangeEvent(CarPropertyValue value);
        void onErrorEvent(int property, int area);
        default void onErrorEvent(int property, int area, int code) { onErrorEvent(property, area); }
    }

    private final Map<CarPropertyEventCallback, Integer> callbacks = new LinkedHashMap<>();

    public synchronized boolean registerCallback(CarPropertyEventCallback cb, int property, float rate) {
        callbacks.put(cb, property);
        return true;
    }

    public synchronized void unregisterCallback(CarPropertyEventCallback cb) { callbacks.remove(cb); }

    public synchronized void fire(int property, int value) {
        int n = 0;
        for (Map.Entry<CarPropertyEventCallback, Integer> e : callbacks.entrySet()) {
            if (e.getValue() == property) {
                e.getKey().onChangeEvent(new CarPropertyValue<>(property, value));
                n++;
            }
        }
        Log.i("FakeCar", "tin hieu 0x" + Integer.toHexString(property) + " = " + value + " -> " + n + " noi nhan");
    }

    public boolean getBooleanProperty(int p, int a) { return false; }
    public int getIntProperty(int p, int a) { return 0; }
    public CarPropertyValue getProperty(int p, int a) { return new CarPropertyValue<>(p, 0); }
    public CarPropertyValue getProperty(Class c, int p, int a) { return new CarPropertyValue<>(p, 0); }
    public boolean isPropertyAvailable(int p, int a) { return false; }
    public CarPropertyConfig getCarPropertyConfig(int p) { return new CarPropertyConfig(); }
    public void setBooleanProperty(int p, int a, boolean v) { set(p, v); }
    public void setIntProperty(int p, int a, int v) { set(p, v); }
    public void setProperty(Class c, int p, int a, Object v) { set(p, v); }
    private void set(int p, Object v) { Log.i("FakeCar", "app ghi 0x" + Integer.toHexString(p) + " = " + v); }
}
