package xegia;

import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Trung tâm nhạc GIẢ của xe, cắm vào AutoKeyServer thay cho cái thật.
 * Ghi lại lệnh nhận được: 0 dừng, 1 phát, 4 / 5 tua, 9 bài trước, 10 bài kế.
 */
public final class NhacXe implements InvocationHandler {
    private static final String SESSION = "ecarx.xsf.mediacenter.session.";
    private static int state;

    /** Đặt trạng thái: 1 đang phát, 0 đang dừng. */
    public static void dat(int now) {
        try {
            state = now;
            Class<?> wrapper = Class.forName("com.flyme.auto.keyserver.manager.MediaCenterWrapper");
            Class<?> controller = Class.forName(SESSION + "EasMediaController");
            Class<?> controls = Class.forName(SESSION + "EasMediaController$TransportControls");
            Object fake = Proxy.newProxyInstance(NhacXe.class.getClassLoader(),
                    new Class<?>[]{controller, controls}, new NhacXe());
            Object center = wrapper.getField("INSTANCE").get(null);
            wrapper.getMethod("setMEasMediaController", controller).invoke(center, fake);
            wrapper.getMethod("setMTransportController", controls).invoke(center, fake);
            baoTin();
            Log.i("FakeCar", "nhac xe: trang thai " + state);
        } catch (Exception e) {
            Log.e("FakeCar", "khong cam duoc trung tam nhac gia", e);
        }
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Exception {
        String name = method.getName();
        if (name.equals("getPlaybackState")) return trangThai();
        if (name.equals("transportControl")) {
            int lenh = (Integer) args[0];
            Log.i("FakeCar", "nhac xe nhan lenh " + lenh);
            if (lenh <= 1) {
                state = lenh;
                baoTin();
            }
        }
        if (method.getReturnType() == boolean.class) return false;
        return method.getReturnType() == int.class ? 0 : null;
    }

    private static Object trangThai() throws Exception {
        Class<?> builder = Class.forName(SESSION + "PlaybackState$Builder");
        Object b = builder.getMethod("state", int.class).invoke(builder.getConstructor().newInstance(), state);
        return builder.getMethod("build").invoke(b);
    }

    /** Trung tâm nhạc thật báo mỗi lần đổi trạng thái qua lớp này. */
    private static void baoTin() throws Exception {
        Class<?> callback = Class.forName("com.flyme.auto.keyserver.entity.AutoMediaControlCallback");
        callback.getMethod("onPlaybackStateChanged", Class.forName(SESSION + "PlaybackState"))
                .invoke(callback.getConstructor().newInstance(), trangThai());
    }
}
