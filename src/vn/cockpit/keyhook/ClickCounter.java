package vn.cockpit.keyhook;

/**
 * Đếm số lần bấm liên tiếp của một nút (1, 2, 3 lần), và nhận ra lúc giữ nút.
 * Không dùng gì của Android để chạy thử được trên máy tính.
 */
final class ClickCounter {
    /** Giữ từ mức này trở lên là "giữ lâu": đúng mốc AutoKeyServer dùng cho nút MODE. */
    static final long LONG_HOLD_MS = 1200;
    /** Nút có gán việc cho "giữ" thì giữ chừng này là làm, không phải chờ lâu như trên. */
    static final long HOLD_MS = 700;

    interface Timer {
        void post(Runnable r, long delayMs);

        void cancel(Runnable r);
    }

    interface Listener {
        void onClicks(int count, boolean longHold);

        /** Giữ nút, chỉ gọi khi nút có gán việc cho "giữ". */
        void onHold();
    }

    private final Timer timer;
    private final Listener listener;
    private int count;
    private int max;
    private boolean holdable;
    /** Vừa bấm đủ số lần và đã làm. Bấm dư thêm ngay sau đó thì bỏ qua, kẻo lố tay một cái là dính thêm việc của ô khác. */
    private boolean full;

    /** Đã nhả nút và hết thời gian chờ lần bấm kế tiếp. */
    private final Runnable done = new Runnable() {
        @Override public void run() {
            finish(false);
        }
    };

    /** Vẫn đang giữ nút quá lâu (hoặc xe không báo nhả). */
    private final Runnable held = new Runnable() {
        @Override public void run() {
            if (mayBeHold()) {
                count = 0;
                listener.onHold();
            } else {
                finish(true);
            }
        }
    };

    /** Đã ngơi tay: lần bấm sau tính lại từ đầu. */
    private final Runnable rested = new Runnable() {
        @Override public void run() {
            full = false;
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
     * @param holdable nút có gán việc cho "giữ": lần nhấn đầu phải chờ nhả tay mới biết là bấm hay giữ
     */
    void press(int max, boolean holdable) {
        if (full) {
            rest(LONG_HOLD_MS);
            return;
        }
        timer.cancel(done);
        timer.cancel(held);
        this.max = max;
        this.holdable = holdable;
        count++;
        if (mayBeHold()) timer.post(held, HOLD_MS);
        else if (count >= max) finish(false);
        else timer.post(held, LONG_HOLD_MS);
    }

    /** Nút được nhả ra: đủ số lần thì làm ngay, chưa đủ thì chờ lần bấm kế tiếp. */
    void release(long windowMs) {
        if (full) {
            rest(windowMs);
            return;
        }
        if (count == 0) return;
        timer.cancel(held);
        timer.cancel(done);
        if (count >= max) finish(false);
        else timer.post(done, windowMs);
    }

    /** Đã bấm rồi mới giữ thì vẫn tính là bấm nhiều lần. */
    private boolean mayBeHold() {
        return holdable && count == 1;
    }

    private void finish(boolean longHold) {
        int n = count;
        count = 0;
        if (n > 1 && n >= max) {
            full = true;
            rest(LONG_HOLD_MS); // xe không báo nhả thì chừng này cũng coi là đã ngơi tay
        }
        if (n > 0) listener.onClicks(n, longHold);
    }

    private void rest(long ms) {
        timer.cancel(rested);
        timer.post(rested, ms);
    }
}
