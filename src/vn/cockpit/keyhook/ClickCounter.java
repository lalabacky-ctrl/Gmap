package vn.cockpit.keyhook;

/**
 * Đếm số lần bấm liên tiếp của một nút (1, 2, 3 lần).
 * Không dùng gì của Android để chạy thử được trên máy tính.
 */
final class ClickCounter {
    interface Timer {
        void post(Runnable r, long delayMs);

        void cancel(Runnable r);
    }

    interface Listener {
        void onClicks(int count);
    }

    private final Timer timer;
    private final Listener listener;
    private int count;

    private final Runnable done = new Runnable() {
        @Override public void run() {
            int n = count;
            count = 0;
            if (n > 0) listener.onClicks(n);
        }
    };

    ClickCounter(Timer timer, Listener listener) {
        this.timer = timer;
        this.listener = listener;
    }

    /**
     * Nút được nhấn xuống.
     *
     * @param max      số lần bấm lớn nhất đang được gán; đủ số này thì làm ngay, không chờ thêm
     * @param windowMs thời gian chờ lần bấm kế tiếp
     */
    void press(int max, long windowMs) {
        timer.cancel(done);
        count++;
        if (count >= max) done.run();
        else timer.post(done, windowMs);
    }

    /** Nút được nhả ra: tính thời gian chờ lại từ lúc nhả. */
    void release(long windowMs) {
        if (count == 0) return;
        timer.cancel(done);
        timer.post(done, windowMs);
    }
}
