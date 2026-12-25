import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Mắt và tay để thử màn hình trên máy ảo: đọc chữ đang hiện, chạm vào chữ. Nối với Android một lần rồi dùng hoài, nên nhanh
 * và chắc hơn gọi "uiautomator dump" từng lần. kich-ban-man-hinh.sh dựng và chạy nó bằng app_process.
 *
 * Mỗi dòng gửi vào là một lệnh, trả lời "co" hay "khong":
 *   thay|1|chữ     chờ tới khi thấy đủ chừng này chỗ có chữ đó
 *   cham|2|chữ     chờ như trên rồi chạm vào chỗ thứ mấy
 *   lai            chạm lại đúng chỗ vừa rồi, dù đang có gì phủ lên
 */
public final class Tay {
    private static final long WAIT_MS = 15_000;
    /** Android có khi nối xong mà không đưa màn hình ra. Quá chừng này thì nối lại. */
    private static final long BLIND_MS = 1500;

    private static Object connection;
    private static UiAutomation ui;

    public static void main(String[] args) throws Exception {
        connect();
        System.out.println("san sang");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        Rect last = null;
        for (String line; (line = in.readLine()) != null; ) {
            String[] part = line.split("\\|", 3);
            Rect place = part[0].equals("lai") ? last : find(Pattern.compile(part[2], Pattern.DOTALL), Integer.parseInt(part[1]));
            if (place != null && !part[0].equals("thay")) tap(last = place);
            System.out.println(place != null ? "co" : "khong");
        }
        System.exit(0);
    }

    private static void connect() throws ReflectiveOperationException {
        Class<?> shell = Class.forName("com.android.uiautomator.core.UiAutomationShellWrapper");
        if (connection != null) shell.getMethod("disconnect").invoke(connection);
        connection = shell.getConstructor().newInstance();
        shell.getMethod("connect").invoke(connection);
        ui = (UiAutomation) shell.getMethod("getUiAutomation").invoke(connection);
        // Xin xem được mọi cửa sổ: thiếu cờ này thì hộp vừa đóng, Android có khi chục giây chưa biết màn hình nào đang ở trên.
        AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
    }

    /** Cửa sổ đang nhận chạm, null nếu Android chưa đưa ra. */
    private static AccessibilityNodeInfo root() {
        ui.setServiceInfo(ui.getServiceInfo()); // quên hết những gì đã nhớ, kẻo đọc trúng chữ cũ
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            AccessibilityNodeInfo root = window.isFocused() ? window.getRoot() : null;
            if (root != null) return root;
        }
        return ui.getRootInActiveWindow();
    }

    /** Chỗ thứ mấy trên màn hình có chữ này, chờ một lúc mà không thấy thì null. */
    private static Rect find(Pattern words, int count) throws ReflectiveOperationException {
        long start = SystemClock.uptimeMillis(), seen = start;
        for (long now = start; now - start < WAIT_MS; now = SystemClock.uptimeMillis()) {
            AccessibilityNodeInfo root = root();
            if (root != null) {
                seen = now;
                List<Rect> found = new ArrayList<>();
                collect(root, words, found);
                if (found.size() >= count) return found.get(count - 1);
            } else if (now - seen > BLIND_MS) {
                connect();
                seen = SystemClock.uptimeMillis();
            }
            SystemClock.sleep(150);
        }
        return null;
    }

    private static void collect(AccessibilityNodeInfo node, Pattern words, List<Rect> found) {
        if (node == null || !node.isVisibleToUser()) return;
        if (node.getText() != null && words.matcher(node.getText()).matches()) {
            Rect place = new Rect();
            node.getBoundsInScreen(place);
            found.add(place);
        }
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), words, found);
    }

    private static void tap(Rect place) {
        SystemClock.sleep(450); // app cố ý bỏ qua cái chạm ngay sau khi vừa mở hay đóng hộp
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, place.centerX(), place.centerY(), 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            ui.injectInputEvent(e, true);
            SystemClock.sleep(60);
        }
    }
}
