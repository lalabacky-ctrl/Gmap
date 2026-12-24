package vn.cockpit.keyhook;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.res.Configuration;
import android.util.Log;
import android.view.Display;

import java.util.ArrayList;
import java.util.List;

/**
 * Các app đang mở trên màn hình giữa của xe, xếp từ trên xuống: app đang hiện đứng đầu.
 *
 * Hỏi bằng hàm ẩn của Android 9. Không hỏi được thì coi như không biết app nào đang hiện, nút vẫn mở app như thường.
 */
final class Tasks {
    private static final String TAG = "AutoKey";
    // Số trong android.app.WindowConfiguration.
    private static final int FULLSCREEN = 1, PINNED = 2;
    private static final int STANDARD = 1, HOME = 2;
    /** Màn hình chờ của Android lúc máy đang mở khóa bộ nhớ, màn hình chính thật sắp thay vào. */
    private static final String WAITING_HOME = "com.android.settings.FallbackHome";

    static final class Task {
        /** Số hiệu để gọi lên lại, và người dùng nào đang mở. */
        final int id, user;
        /** Màn hình chính, hoặc app thường đang toàn màn hình. */
        final boolean home, fullscreen;
        /** App chủ, và màn hình đang ở trên cùng của nó (có thể của app khác, ví dụ hộp đăng nhập). */
        final String app;
        final ComponentName top;

        Task(int id, int user, int type, int mode, String root, ComponentName top) {
            this.id = id;
            this.user = user;
            this.top = top;
            home = type == HOME;
            // 0 là chưa đặt, Android hiểu là toàn màn hình.
            fullscreen = type <= STANDARD && mode <= FULLSCREEN;
            ComponentName owner = root == null ? null : ComponentName.unflattenFromString(root);
            app = (owner == null ? top : owner).getPackageName();
        }

        boolean of(String packageName) {
            return app.equals(packageName) || top.getPackageName().equals(packageName);
        }
    }

    private final List<Task> all = new ArrayList<>();

    private Tasks() {
    }

    static Tasks now() {
        Tasks tasks = new Tasks();
        try {
            tasks.read();
        } catch (Throwable t) {
            Log.w(TAG, "không đọc được các app đang mở", t);
            tasks.all.clear();
        }
        return tasks;
    }

    private void read() throws ReflectiveOperationException {
        Object service = ActivityManager.class.getMethod("getService").invoke(null);
        List<?> stacks = (List<?>) Class.forName("android.app.IActivityManager").getMethod("getAllStackInfos")
                .invoke(service);
        if (stacks == null) return;
        Class<?> info = Class.forName("android.app.ActivityManager$StackInfo");
        for (Object stack : stacks) {
            int[] ids = (int[]) info.getField("taskIds").get(stack);
            ComponentName top = (ComponentName) info.getField("topActivity").get(stack);
            if (top == null || ids == null || ids.length == 0) continue;
            if (info.getField("displayId").getInt(stack) != Display.DEFAULT_DISPLAY) continue;
            Object window = Configuration.class.getField("windowConfiguration")
                    .get(info.getField("configuration").get(stack));
            int mode = (Integer) window.getClass().getMethod("getWindowingMode").invoke(window);
            if (mode == PINNED) continue; // cửa sổ nhỏ nổi trên góc, lúc nào cũng đứng đầu
            int last = ids.length - 1; // trong một chồng, cái cuối nằm trên cùng
            all.add(new Task(ids[last], ((int[]) info.getField("taskUserIds").get(stack))[last],
                    (Integer) window.getClass().getMethod("getActivityType").invoke(window), mode,
                    ((String[]) info.getField("taskNames").get(stack))[last], top));
        }
    }

    boolean showsHome() {
        return !all.isEmpty() && all.get(0).home;
    }

    /** Màn hình chính thật chưa lên. */
    boolean waitsForHome() {
        return !all.isEmpty() && WAITING_HOME.equals(all.get(0).top.getClassName());
    }

    /** App đang mở, đang hiện hay nằm phía sau đều tính. */
    boolean has(String packageName) {
        for (Task t : all) if (t.of(packageName)) return true;
        return false;
    }

    /**
     * App nằm ngay dưới app này, để quay về.
     *
     * @return null nếu app này không phải app đang hiện toàn màn hình, hoặc phía dưới không còn gì
     */
    Task under(String packageName, int user) {
        if (all.isEmpty() || !all.get(0).of(packageName) || !all.get(0).fullscreen) return null;
        for (Task t : all) {
            if (t.home || (t.fullscreen && t.user == user && !t.of(packageName))) return t;
        }
        return null;
    }

    /**
     * App xem ngay trước app đang hiện, bỏ qua màn hình chính. Đang ở màn hình chính thì là app xem gần nhất.
     *
     * @return màn hình chính nếu không còn app nào khác, null nếu cũng đang ở màn hình chính hoặc không biết
     */
    Task previous(int user) {
        Task home = null;
        for (Task t : all) {
            if (t.home) home = t;
            else if (t.fullscreen && t.user == user && !t.of(all.get(0).app)) return t;
        }
        return showsHome() ? null : home;
    }
}
