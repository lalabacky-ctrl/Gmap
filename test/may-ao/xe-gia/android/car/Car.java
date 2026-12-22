package android.car;

import android.car.hardware.CarSensorManager;
import android.car.hardware.property.CarPropertyManager;
import android.car.media.CarAudioManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** XE GIẢ, chỉ để thử trên máy ảo: phát tín hiệu nút vô lăng khi nhận lệnh từ adb. */
public class Car {
    public interface CarServiceLifecycleListener {
        void onLifecycleChanged(Car car, boolean ready);
    }

    private static final CarPropertyManager PROPERTY = new CarPropertyManager();
    private static boolean injector;

    static {
        // AutoKeyServer nhận đời xe qua tên này: đặt cho máy ảo chạy đúng nhánh của IHU689G.
        try {
            java.lang.reflect.Field name = android.os.Build.class.getField("PRODUCT");
            name.setAccessible(true);
            name.set(null, "IHU689G");
        } catch (ReflectiveOperationException e) {
            Log.e("FakeCar", "khong doi duoc ten xe", e);
        }
    }

    private final ServiceConnection connection;
    private final Handler handler;

    private Car(Context context, ServiceConnection connection, Handler handler) {
        this.connection = connection;
        this.handler = handler != null ? handler : new Handler(Looper.getMainLooper());
        synchronized (Car.class) {
            if (!injector) {
                injector = true;
                context.getApplicationContext().registerReceiver(new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent i) {
                        // Bấm "clicks" lần: giữ "hold" ms, nghỉ "gap" ms. 1 = nhấn, 4 = giữ lâu, 2 = nhả.
                        final int prop = i.getIntExtra("prop", 0);
                        int clicks = i.getIntExtra("clicks", 1);
                        int hold = i.getIntExtra("hold", 80);
                        int gap = i.getIntExtra("gap", 120);
                        Handler h = new Handler(Looper.getMainLooper());
                        long at = 0;
                        for (int n = 0; n < clicks; n++) {
                            send(h, prop, 1, at);
                            if (hold > 600) send(h, prop, 4, at + 600);
                            send(h, prop, 2, at + hold);
                            at += hold + gap;
                        }
                    }

                    private void send(Handler h, final int prop, final int value, long at) {
                        h.postDelayed(new Runnable() {
                            @Override public void run() { PROPERTY.fire(prop, value); }
                        }, at);
                    }
                }, new IntentFilter("test.fakecar.KEY"));
                context.getApplicationContext().registerReceiver(new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent i) {
                        xegia.NhacXe.dat(i.getIntExtra("state", 0));
                    }
                }, new IntentFilter("test.fakecar.NHAC"));
                Log.i("FakeCar", "san sang nhan tin hieu nut");
            }
        }
    }

    public static Car createCar(Context c, ServiceConnection s, Handler h) {
        return new Car(c, s, h);
    }

    public static Car createCar(Context c, Handler h, long timeout, final CarServiceLifecycleListener l) {
        final Car car = new Car(c, null, h);
        car.handler.post(new Runnable() {
            @Override public void run() { l.onLifecycleChanged(car, true); }
        });
        return car;
    }

    public void connect() {
        handler.post(new Runnable() {
            @Override public void run() {
                connection.onServiceConnected(new ComponentName("fake", "car"), new Binder());
            }
        });
    }

    public boolean isConnected() { return true; }

    public Object getCarManager(String name) {
        if ("property".equals(name)) return PROPERTY;
        if ("audio".equals(name)) return new CarAudioManager();
        if ("sensor".equals(name)) return new CarSensorManager();
        return null;
    }
}
