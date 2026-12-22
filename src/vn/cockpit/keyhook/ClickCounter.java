package vn.cockpit.keyhook;

/**
 * Đếm số lần bấm liên tiếp của một nút (1, 2, 3 lần).
 * Không dùng gì của Android để chạy thử được trên máy tính.
 */
final class ClickCounter {
    /** Giữ từ mức này trở lên là "giữ lâu": đúng mốc AutoKeyServer dùng cho nút MODE. */
    static final long LONG_HOLD_MS = 1200;

    interface Timer {
        void post(Runnable r, long delayMs);

        void cancel(Runnable r);
    }

    interface Listener {
        void onClicks(int count, boolean longHold);
    }

    private final Timer timer;
    private final Listener listener;
    private int count;

    /** Đã nhả nút và hết thời gian chờ lần bấm kế tiếp. */
    private final Runnable done = new Runnable() {
        @Override public void run() {
            finish(false);
        }
    };

    /** Vẫn đang giữ nút quá lâu (hoặc xe không báo nhả). */
    private final Runnable held = new Runnable() {
        @Override public void run() {
            finish(true);
        }
    };

    ClickCounter(Timer timer, Listener listener) {
        this.timer = timer;
        this.listener = listener;
    }

    /**
     * Nút được nhấn xuống.
     *
     * @param max số lần bấm lớn nhất đang được gán; đủ số này thì làm ngay, không chờ thêm
     */
    void press(int max) {
        timer.cancel(done);
        timer.cancel(held);
        count++;
        if (count >= max) finish(false);
        else timer.post(held, LONG_HOLD_MS);
    }

    /** Nút được nhả ra: bắt đầu chờ lần bấm kế tiếp. */
    void release(long windowMs) {
        if (count == 0) return;
        timer.cancel(held);
        timer.cancel(done);
        timer.post(done, windowMs);
    }

    private void finish(boolean longHold) {
        int n = count;
        count = 0;
        if (n > 0) listener.onClicks(n, longHold);
    }
}
