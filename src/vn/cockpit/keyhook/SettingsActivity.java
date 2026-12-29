package vn.cockpit.keyhook;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Màn hình gán nút vô lăng: bấm 1 / 2 / 3 lần hoặc giữ để mở app, camera 360. Chọn app tự mở lúc máy lên, xem bản mới. */
public class SettingsActivity extends Activity {
    private static final int BG_TOP = 0xFF0A0D13;
    private static final int BG_BOTTOM = 0xFF151C2A;
    private static final int PANEL = 0xFF171D2A;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFF8C96AB;
    private static final int FAINT = 0xFF737D93;
    private static final int GHOST = 0xFFC6CEDD;
    private static final int LINE = 0x1AFFFFFF;
    private static final int OK = 0xFF4CD08A;
    private static final int BAD = 0xFFFF7A6B;
    private static final int START_COLOR = 0xFFFFB454;
    /** Cỡ màn hình lúc thiết kế. Mọi kích thước nhân theo màn hình thật nên màn nào cũng cùng một bố cục. */
    private static final float DESIGN_WIDTH = 1280, DESIGN_HEIGHT = 680;
    /** Đã gọi phần xử lý phím dậy mà chừng này giây chưa thấy trả lời thì báo là chưa chạy. */
    private static final int START_SECONDS = 10;
    /** Hai cái của một lần chạm đúp cách nhau chưa tới chừng này. */
    private static final long DOUBLE_TAP_MS = 400;

    /** Thẻ tóm tắt cả bốn ô của một nút, chạm vào mới hiện từng ô. */
    private static final int SUMMARY = -1;

    /** Một ô để gán việc: nút nào, bấm mấy lần hay giữ. */
    private static final class Slot {
        /** null là ô "lúc máy lên", không thuộc nút nào. */
        final String key;
        /** Số lần bấm, Config.HOLD, hoặc SUMMARY. */
        final int clicks;
        TextView caption;
        TextView value;
        TextView arrow;
        ImageView icon;

        Slot(String key, int clicks) {
            this.key = key;
            this.clicks = clicks;
        }

        String name() {
            return key == null ? "Lúc máy lên" : clicks == Config.HOLD ? "Giữ nút" : "Bấm " + clicks + " lần";
        }

        /** Để trống ô này thì gọi là gì. Bấm 1 lần mà để trống là chặn luôn việc của xe. */
        String nothing(boolean choosing) {
            return key == null ? "Không mở gì" : clicks == 1 ? "Không làm gì" : choosing ? "Không gán" : "Chưa gán";
        }
    }

    /** Một app trong hộp chọn, đọc sẵn tên và icon để cuộn không khựng. */
    private static final class App {
        /** Tên màn hình + file APK: app được cập nhật thì file APK đổi, phải đọc lại. */
        String id;
        ComponentName name;
        String label;
        Drawable icon;
    }

    /** Hộp nổi trên màn hình này. */
    private final class Box extends Dialog {
        Box() {
            super(SettingsActivity.this);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            return covered(this) || tooSoon(e) || super.dispatchTouchEvent(e);
        }

        @Override public void dismiss() {
            super.dismiss();
            logView = null;
            changedAt = SystemClock.uptimeMillis();
        }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    /** Số điểm ảnh của một đơn vị thiết kế. */
    private float unit;
    private final List<Slot> slots = new ArrayList<>();
    private List<App> apps = Collections.emptyList();
    /** App đang gán cho ô vừa chạm (null là không có), và màu của ô đó. */
    private ComponentName chosen;
    private int chosenColor;
    /** Lưới app trong hộp chọn mở gần nhất. */
    private GridView grid;
    /** Màn hình vừa mở ra, chưa đọc danh sách app. */
    private boolean fresh;
    /** Hộp mở gần nhất, và lúc vừa mở, đổi nội dung hay đóng một hộp. */
    private Dialog shown;
    private long changedAt;
    private TextView status;
    private TextView last;
    private WheelView wheel;
    private boolean connected;
    /** Số lần hỏi liên tiếp mà phần xử lý phím không trả lời. */
    private int silentPings;
    private String lastLog;
    /** Chữ trong hộp nhật ký, null khi hộp không mở. */
    private TextView logView;
    private TextView updateBtn;
    /** Hộp cập nhật: tin chính, lời giải thích, nút làm tiếp. null khi chưa mở lần nào. */
    private TextView updateHead, updateBody, updateGo;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            ping();
            showLastLine();
            // Chưa chạy thì hỏi liên tục để báo sớm, đang chạy thì hỏi thưa thôi.
            h.postDelayed(this, connected ? 5000 : 1000);
        }
    };

    private final Runnable updateWatch = new Runnable() {
        @Override public void run() { showUpdateState(); }
    };

    private final ContentObserver logWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showLastLine(); }
    };

    private Intent command(String cmd) {
        return new Intent(KeyHook.COMMAND).setPackage(getPackageName())
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra("cmd", cmd);
    }

    /** Phần xử lý phím của AutoKeyServer có đang chạy không. */
    private void ping() {
        sendOrderedBroadcast(command("ping"), null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                setConnected(getResultCode() == 1, getResultData());
            }
        }, null, Activity.RESULT_CANCELED, null, null);
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(b);
        Configuration screen = getResources().getConfiguration();
        float density = getResources().getDisplayMetrics().density;
        unit = density * Math.min(screen.screenWidthDp / DESIGN_WIDTH, screen.screenHeightDp / DESIGN_HEIGHT);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG_TOP, BG_BOTTOM}));

        LinearLayout root = column();
        root.setPadding(px(32), px(16), px(32), px(14));
        root.setClipChildren(false); // quầng sáng sau vô lăng tỏa ra ngoài khung của nó
        root.setClipToPadding(false);

        buildTopBar(root);

        // Hai nút ở hai bên, vô lăng ở giữa.
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        root.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        buildKey(row, Config.HOME, WheelView.GELLY_COLOR);
        buildMiddle(row);
        buildKey(row, Config.MODE, WheelView.MODE_COLOR);

        TextView help = text(root, 16, MUTED);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        help.setText("Chạm một ô để chọn việc   ·   App đang hiện mà bấm lại nút đó thì về app trước   ·   "
                + "Nút  <  >  và con lăn điều khiển app nhạc đang phát");

        setContentView(root);
    }

    private void buildTopBar(LinearLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(bar);

        TextView title = text(bar, 28, TEXT);
        title.setText("AutoKey");
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setPadding(0, 0, px(20), 0);

        status = text(bar, 14, MUTED);
        status.setTypeface(medium());
        status.setPadding(px(14), px(6), px(14), px(6));
        showStatus("Đang kiểm tra…", MUTED);

        last = text(bar, 14, MUTED);
        last.setSingleLine();
        last.setEllipsize(TextUtils.TruncateAt.END);
        last.setPadding(px(16), 0, px(16), 0);
        last.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        updateBtn = ghost(bar, "Có bản mới", new View.OnClickListener() {
            @Override public void onClick(View v) { openUpdate(new Box()); }
        });
        updateBtn.setTextColor(OK);
        ghost(bar, "Cài đặt", new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(new Box()); }
        });
    }

    /** Cột giữa: vô lăng, dưới là ô của nút trò chuyện và ô chọn app tự mở lúc máy lên. */
    private void buildMiddle(LinearLayout row) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setClipChildren(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f);
        lp.leftMargin = lp.rightMargin = px(16);
        row.addView(box, lp);
        wheel = new WheelView(this);
        box.addView(wheel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        final Slot voice = new Slot(Config.VOICE, SUMMARY);
        middleCard(box, voice, WheelView.VOICE_COLOR, bubble(WheelView.VOICE_COLOR)).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVoice(); }
        });
        middleCard(box, new Slot(null, 0), START_COLOR, powerSign(START_COLOR));
    }

    private View middleCard(LinearLayout box, Slot slot, int color, Drawable sign) {
        View card = card(slot, "", color);
        ((LinearLayout) card).getChildAt(0).setForeground(sign);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(360), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(10);
        box.addView(card, lp);
        return card;
    }

    /** Hộp bốn ô của nút trò chuyện. Hai bên màn hình đã hết chỗ cho cột thứ ba. */
    private void showVoice() {
        Dialog dialog = new Box();
        LinearLayout list = column();
        final List<Slot> mine = addCards(list, Config.VOICE, WheelView.VOICE_COLOR);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { slots.removeAll(mine); }
        });
        updateSlots();
        show(dialog, Config.keyName(Config.VOICE), scrolling(list), 560, null);
    }

    /** Một cột: tên nút, ba thẻ bấm 1 / 2 / 3 lần và thẻ giữ nút. */
    private void buildKey(LinearLayout row, String key, int color) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(6), 0, 0, px(4));
        box.addView(head);
        View dot = new View(this);
        dot.setBackground(oval(color));
        head.addView(dot, new LinearLayout.LayoutParams(px(9), px(9)));
        TextView title = text(head, 20, TEXT);
        title.setText(Config.keyName(key));
        title.setTypeface(medium());
        title.setPadding(px(12), 0, 0, 0);
        addCards(box, key, color);
    }

    /** Ba thẻ bấm 1 / 2 / 3 lần và thẻ giữ nút. */
    private List<Slot> addCards(LinearLayout box, String key, int color) {
        List<Slot> added = new ArrayList<>();
        for (int n : Config.SLOTS) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(10);
            Slot slot = new Slot(key, n);
            box.addView(card(slot, n == Config.HOLD ? "Giữ" : n + "×", color), lp);
            added.add(slot);
        }
        return added;
    }

    /** Thẻ của một ô: huy hiệu tròn, tên ô, việc đang gán. Chạm vào để chọn việc khác. */
    private View card(final Slot slot, String badge, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(ripple(rounded(0x0DFFFFFF, 18, LINE), 18));
        card.setPadding(px(16), px(12), px(20), px(12));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseAction(slot); }
        });

        TextView mark = new TextView(this);
        mark.setText(badge);
        mark.setTextColor(color);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        mark.setTypeface(medium());
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(oval(color & 0x00FFFFFF | 0x1F000000));
        card.addView(mark, new LinearLayout.LayoutParams(px(46), px(46)));

        LinearLayout words = column();
        words.setPadding(px(16), 0, px(12), 0);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        slot.caption = text(words, 14, MUTED);
        slot.caption.setText(slot.name());
        slot.value = text(words, 21, TEXT);
        slot.value.setTypeface(medium());
        slot.value.setSingleLine();
        slot.value.setEllipsize(TextUtils.TruncateAt.END);

        slot.icon = new ImageView(this);
        card.addView(slot.icon, new LinearLayout.LayoutParams(px(40), px(40)));
        slot.arrow = text(card, 26, FAINT);
        slot.arrow.setText("›");
        slots.add(slot);
        return card;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSlots();
        lastLog = null; // lần đọc đầu tiên là chuyện cũ, không nháy nút
        silentPings = 0;
        fresh = true;
        getContentResolver().registerContentObserver(Config.logUri(), false, logWatch);
        h.post(refresh);
        Update.watcher = updateWatch;
        Update.look(getApplicationContext());
        showUpdateState();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) { // màn hình đã hiện ra xong
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        Update.sayUpdated(getApplicationContext());
        if (fresh) loadApps(); // đọc trước, chạm ô nào là có sẵn để chọn
        fresh = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresh);
        getContentResolver().unregisterContentObserver(logWatch);
        Update.watcher = null;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return covered(null) || tooSoon(e) || super.dispatchTouchEvent(e);
    }

    /** Có hộp khác vừa mở đè lên mà máy chậm chưa vẽ kịp. */
    private boolean covered(Dialog by) {
        return shown != null && shown != by && shown.isShowing();
    }

    /** Cái thứ hai của chạm đúp: cái đầu đã mở, đổi hay đóng một hộp, nên nó rơi trúng thứ khác. Phải bỏ qua. */
    private boolean tooSoon(MotionEvent e) {
        return e.getDownTime() - changedAt < DOUBLE_TAP_MS;
    }

    /** @param startedAt phần xử lý phím bắt đầu chạy khi máy đã mở được bao lâu (ms) */
    private void setConnected(boolean now, String startedAt) {
        connected = now;
        if (now) {
            silentPings = 0;
            showStatus("Đang chạy từ " + clock(Long.parseLong(startedAt)), OK);
            return;
        }
        if (!KeyHook.onCar()) {
            showStatus("Máy này không phải xe, nút không chạy", BAD);
            return;
        }
        if (silentPings == 0) KeyHook.wake(this);
        boolean starting = silentPings++ < START_SECONDS;
        showStatus(starting ? "Đang khởi động…" : "Chưa chạy — khởi động lại đầu máy", starting ? MUTED : BAD);
    }

    /** Đổi mốc "máy đã mở được bao lâu" sang giờ trên đồng hồ. Quá một ngày thì ghi ngày. */
    private static String clock(long uptime) {
        long ago = SystemClock.elapsedRealtime() - uptime;
        return new SimpleDateFormat(ago < 24 * 3600_000L ? "HH:mm" : "dd/MM", Locale.ROOT)
                .format(new Date(System.currentTimeMillis() - ago));
    }

    private void showStatus(String s, int color) {
        String text = "●  " + s;
        if (text.contentEquals(status.getText())) return; // không đổi thì khỏi vẽ lại
        status.setText(text);
        status.setTextColor(color);
        status.setBackground(rounded(color & 0x00FFFFFF | 0x1A000000, 20, 0));
    }

    /** Hiện lần bấm gần nhất. Có dòng mới thì nháy đúng nút đó trên hình vô lăng. */
    private void showLastLine() {
        String log = Config.readLog(this);
        if (log.equals(lastLog)) return;
        if (lastLog != null) {
            String line = Config.lastLine(log);
            for (String key : Config.KEYS) if (line.contains(Config.keyName(key))) wheel.flash(key);
        }
        lastLog = log;
        String result = Config.lastResult(log);
        last.setText(result.isEmpty() ? "Bấm thử nút trên vô lăng để kiểm tra" : "Gần nhất  " + result);
        if (logView != null) logView.setText(colored(log));
    }

    /** Hiện việc đã gán. Tên và icon phải mở file của app khác nên đọc ở luồng phụ. */
    private void updateSlots() {
        final List<Slot> now = new ArrayList<>(slots); // hộp nút trò chuyện thêm bớt ô giữa chừng
        AsyncTask.SERIAL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                for (final Slot slot : now) {
                    if (slot.clicks == SUMMARY) {
                        readSummary(slot);
                        continue;
                    }
                    final String action = action(slot);
                    final String label = Config.label(SettingsActivity.this, action);
                    final Drawable icon = appIcon(action);
                    h.post(new Runnable() {
                        @Override public void run() { showSlot(slot, action, label, icon); }
                    });
                }
            }
        });
    }

    /** Thẻ tóm tắt hiện ô đầu tiên có gán việc, và còn mấy ô nữa. */
    private void readSummary(final Slot card) {
        Slot first = null;
        int more = 0;
        for (int n : Config.SLOTS) {
            Slot slot = new Slot(card.key, n);
            if (action(slot).equals(n == 1 ? Config.DEFAULT : Config.NONE)) continue;
            if (first == null) first = slot;
            else more++;
        }
        final Slot slot = first != null ? first : new Slot(card.key, 1);
        final String caption = Config.keyName(card.key) + "  ·  "
                + (first == null ? "như xe" : slot.name().toLowerCase(Locale.ROOT) + (more == 0 ? "" : ", và " + more + " ô nữa"));
        final String action = action(slot);
        final String label = Config.label(this, action);
        final Drawable icon = appIcon(action);
        h.post(new Runnable() {
            @Override public void run() {
                showSlot(card, action, label, icon);
                card.caption.setText(caption);
                if (Config.NONE.equals(action)) card.value.setText(slot.nothing(false));
            }
        });
    }

    private String action(Slot slot) {
        return slot.key == null ? Config.startApp(this) : Config.get(this, slot.key, slot.clicks);
    }

    private void showSlot(Slot slot, String action, String label, Drawable icon) {
        boolean factory = Config.DEFAULT.equals(action);
        boolean none = Config.NONE.equals(action);
        slot.caption.setText(slot.name() + (factory && slot.clicks == 1 ? "  ·  như xe" : ""));
        slot.value.setText(factory ? Config.factoryJob(slot.key) : none ? slot.nothing(false) : label);
        boolean gone = icon == null && action.startsWith(Config.APP_PREFIX);
        slot.value.setTextColor(none ? FAINT : gone ? BAD : TEXT);
        slot.icon.setImageDrawable(icon);
        slot.icon.setVisibility(icon == null ? View.GONE : View.VISIBLE);
        slot.arrow.setVisibility(icon == null ? View.VISIBLE : View.GONE);
    }

    /** Icon của app được gán, hoặc null. */
    private Drawable appIcon(String action) {
        if (!action.startsWith(Config.APP_PREFIX)) return null;
        PackageManager pm = getPackageManager();
        ActivityInfo entry = Config.entry(pm, action);
        return entry == null ? null : entry.loadIcon(pm);
    }

    // ---------------- hộp chọn ----------------

    /** Bên trái là các việc, bên phải là các app: chạm một cái là xong. */
    private void chooseAction(final Slot slot) {
        final Dialog dialog = new Box();
        String current = action(slot);
        boolean gelly = Config.HOME.equals(slot.key);
        chosenColor = slot.key == null ? START_COLOR : gelly ? WheelView.GELLY_COLOR
                : Config.VOICE.equals(slot.key) ? WheelView.VOICE_COLOR : WheelView.MODE_COLOR;
        // Nút GELLY theo xe đã là về màn hình chính, không hiện hai dòng giống nhau.
        if (gelly && Config.GO_HOME.equals(current)) current = Config.DEFAULT;
        String[] actions = slot.key == null ? new String[]{Config.NONE}
                : gelly ? new String[]{Config.LAST_APP, Config.CAMERA_360, Config.DEFAULT, Config.NONE}
                : new String[]{Config.LAST_APP, Config.CAMERA_360, Config.GO_HOME, Config.DEFAULT, Config.NONE};
        LinearLayout list = column();
        for (final String action : actions) {
            boolean selected = action.equals(current);
            String name = Config.DEFAULT.equals(action)
                            ? Config.factoryJob(slot.key) + (slot.clicks == 1 ? " (như xe)" : "")
                    : Config.NONE.equals(action) ? slot.nothing(true)
                    : Config.label(this, action);
            choice(list, name, selected ? "✓" : "", selected, chosenColor, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    assign(slot, action);
                    dialog.dismiss();
                }
            });
        }

        String hint = slot.key == null ? "Màn hình chính hiện vài giây là mở. Đang lùi thì lùi xong mới mở."
                : slot.clicks == Config.HOLD ? "Giữ 0,7 giây. Gán ô này thì bấm 1 lần phải nhả tay ra mới làm."
                : slot.clicks > 1 ? "Gán ô này thì bấm 1 lần sẽ chậm hơn một nhịp." : "";
        TextView note = text(list, 15, MUTED);
        note.setText(hint);
        note.setPadding(px(18), px(12), px(18), 0);

        LinearLayout panes = new LinearLayout(this);
        panes.addView(scrolling(list), new LinearLayout.LayoutParams(px(330), ViewGroup.LayoutParams.WRAP_CONTENT));
        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, px(1)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = lp.rightMargin = px(12);
        panes.addView(line, lp);
        panes.addView(appGrid(dialog, slot, current),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        show(dialog, slot.key == null ? slot.name() : Config.keyName(slot.key) + "  ·  "
                + slot.name().toLowerCase(Locale.ROOT), panes, 1080, null);
    }

    /** Hộp các mục ít khi đụng tới, để thanh trên chỉ còn một nút. */
    private void showSettings(final Dialog dialog) {
        LinearLayout list = column();
        choice(list, "Nhịp bấm", Config.windowName(Config.window(this)) + "  ›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseWindow(dialog); }
        });
        choice(list, "Cập nhật", (Update.release == null ? "Bản " + Config.version(this) : "Có bản mới") + "  ›", false,
                Update.release == null ? GHOST : OK, new View.OnClickListener() {
            @Override public void onClick(View v) { openUpdate(dialog); }
        });
        choice(list, "Nhật ký", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(dialog); }
        });
        choice(list, "Thử mở / tắt camera 360", "", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sendBroadcast(command("avm"));
                if (!connected) KeyHook.say(getApplicationContext(), "Phần xử lý phím chưa chạy");
            }
        });
        choice(list, "Thông tin", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showAbout(dialog); }
        });
        show(dialog, "Cài đặt", scrolling(list), 560, null);
    }

    /** App của ai, hỏi han ở đâu. */
    private void showAbout(Dialog dialog) {
        LinearLayout box = column();
        fact(box, "Chủ sở hữu và phát triển", "Tống Thanh Tâm + Lê Trung Lực");
        fact(box, "Nhóm Zalo", "Hội chủ xe Coolray Geely Culy hội");
        fact(box, "Phiên bản", String.valueOf(Config.version(this)));
        show(dialog, "Thông tin", scrolling(box), 560, null);
    }

    private void fact(LinearLayout box, String name, String value) {
        TextView above = text(box, 15, MUTED), below = text(box, 22, TEXT);
        above.setText(name);
        above.setPadding(px(18), px(4), px(18), px(3));
        below.setText(value);
        below.setPadding(px(18), 0, px(18), px(16));
    }

    private void chooseWindow(final Dialog dialog) {
        LinearLayout list = column();
        int current = Config.window(this);
        for (final int ms : Config.WINDOWS) {
            boolean selected = ms == current;
            choice(list, Config.windowName(ms) + "  ·  chờ 0," + ms / 100 + " giây", selected ? "✓" : "", selected,
                    WheelView.MODE_COLOR, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Config.setWindow(SettingsActivity.this, ms);
                    showSettings(dialog);
                }
            });
        }
        show(dialog, "Nhịp bấm 2–3 lần", scrolling(list), 560,
                hint("Bấm 2–3 lần mà hay bị tính thành 1 lần thì chọn chậm hơn."));
    }

    /** Một dòng để chọn. Dòng đang dùng có nền màu. */
    private void choice(LinearLayout list, String name, String mark, boolean selected, int accent, View.OnClickListener l) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(px(18), px(14), px(18), px(14));
        item.setBackground(ripple(rounded(selected ? accent & 0x00FFFFFF | 0x1F000000 : 0, 14, 0), 14));
        item.setOnClickListener(l);
        list.addView(item);
        TextView label = text(item, 20, TEXT);
        label.setText(name);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        text(item, 20, accent).setText(mark);
    }

    private ScrollView scrolling(View content) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
    }

    /** Hàng dưới cùng của hộp: lời giải thích nằm bên trái nút Đóng. */
    private LinearLayout hint(String s) {
        LinearLayout row = new LinearLayout(this);
        TextView t = text(row, 15, MUTED);
        t.setText(s);
        t.setPadding(px(18), 0, px(12), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private void assign(Slot slot, String action) {
        if (slot.key == null) Config.setStartApp(this, action);
        else Config.set(this, slot.key, slot.clicks, action);
        updateSlots();
        if (slot.key != null && action.startsWith(Config.APP_PREFIX)) {
            Preloader.start(getApplicationContext(), Collections.singleton(action));
        }
    }

    /** Lưới app trong hộp chọn. App đang gán thì có nền màu, nằm khuất thì cuộn tới. */
    private View appGrid(final Dialog dialog, final Slot slot, String current) {
        ActivityInfo entry = current.startsWith(Config.APP_PREFIX) ? Config.entry(getPackageManager(), current) : null;
        chosen = entry == null ? null : new ComponentName(entry.packageName, entry.name);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(px(130));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(rounded(0x22FFFFFF, 16, 0));
        grid.setAdapter(appCells);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                assign(slot, Config.APP_PREFIX + apps.get(position).name.flattenToString());
                dialog.dismiss();
            }
        });
        showChosen();
        if (!apps.isEmpty()) return grid;

        TextView loading = new TextView(this);
        loading.setText("Đang đọc danh sách ứng dụng…");
        loading.setTextColor(MUTED);
        loading.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        loading.setGravity(Gravity.CENTER);
        grid.setEmptyView(loading);
        FrameLayout box = new FrameLayout(this);
        box.addView(grid);
        box.addView(loading);
        box.setMinimumHeight(getResources().getDisplayMetrics().heightPixels); // để sẵn chỗ, khỏi nhảy cỡ
        return box;
    }

    private void showChosen() {
        for (int i = 0; i < apps.size(); i++) if (apps.get(i).name.equals(chosen)) grid.setSelection(i);
    }

    private final BaseAdapter appCells = new BaseAdapter() {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            TextView cell = (TextView) reuse;
            if (cell == null) {
                cell = new TextView(SettingsActivity.this);
                cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * unit);
                cell.setTextColor(TEXT);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setLines(2);
                cell.setEllipsize(TextUtils.TruncateAt.END);
                cell.setCompoundDrawablePadding(px(8));
                cell.setPadding(px(6), px(12), px(6), px(8));
            }
            App app = apps.get(position);
            cell.setText(app.label);
            cell.setCompoundDrawablesWithIntrinsicBounds(null, app.icon, null, null);
            cell.setBackground(app.name.equals(chosen) ? rounded(chosenColor & 0x00FFFFFF | 0x33000000, 16, 0) : null);
            return cell;
        }
    };

    private void loadApps() {
        final List<App> known = apps;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final List<App> found = readApps(known);
                h.post(new Runnable() {
                    @Override public void run() {
                        apps = found;
                        appCells.notifyDataSetChanged();
                        if (known.isEmpty() && grid != null) showChosen(); // mở hộp chọn trước khi đọc xong
                    }
                });
            }
        });
    }

    /** Các app có icon ngoài màn hình chính, xếp theo tên. App đã đọc rồi (known) thì dùng lại. */
    private List<App> readApps(List<App> known) {
        Map<String, App> old = new HashMap<>();
        for (App app : known) old.put(app.id, app);
        PackageManager pm = getPackageManager();
        List<App> found = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(Config.launcher(), Config.ANY_APP)) {
            ComponentName name = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
            String id = name.flattenToString() + " " + r.activityInfo.applicationInfo.sourceDir;
            App app = old.get(id);
            if (app == null) {
                app = new App();
                app.id = id;
                app.name = name;
                app.label = r.loadLabel(pm).toString();
                app.icon = flatten(r.loadIcon(pm), px(56));
            }
            found.add(app);
        }
        final Collator abc = Collator.getInstance(new Locale("vi"));
        Collections.sort(found, new Comparator<App>() {
            @Override public int compare(App a, App b) { return abc.compare(a.label, b.label); }
        });
        return found;
    }

    /** Vẽ sẵn icon thành ảnh vuông đúng cỡ hiển thị, giữ nguyên tỉ lệ. */
    private Drawable flatten(Drawable icon, int size) {
        Bitmap bitmap = Bitmap.createBitmap(getResources().getDisplayMetrics(), size, size, Bitmap.Config.ARGB_8888);
        int width = Math.max(1, icon.getIntrinsicWidth());
        int height = Math.max(1, icon.getIntrinsicHeight());
        float scale = (float) size / Math.max(width, height);
        int dx = Math.round((size - width * scale) / 2);
        int dy = Math.round((size - height * scale) / 2);
        icon.setBounds(dx, dy, size - dx, size - dy);
        icon.draw(new Canvas(bitmap));
        return new BitmapDrawable(getResources(), bitmap);
    }

    private void showLog(Dialog dialog) {
        logView = new TextView(this);
        logView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * unit);
        logView.setLineSpacing(px(4), 1);
        logView.setPadding(px(18), 0, px(18), 0);
        logView.setMinHeight(px(300)); // đang mở mà bấm nút thì có thêm dòng, để sẵn chỗ
        logView.setText(colored(Config.readLog(this)));
        show(dialog, "Nhật ký", scrolling(logView), 820, hint("Bấm nút trên vô lăng là hiện thêm ngay ở đây."));
    }

    /** Dòng mới nhất nằm trên cùng. Dòng có kết quả thì sáng, dòng nhấn / nhả thì mờ. */
    private static CharSequence colored(String log) {
        if (log.isEmpty()) return "Chưa có gì.";
        SpannableStringBuilder all = new SpannableStringBuilder();
        String[] lines = log.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            int start = all.length();
            all.append(lines[i]).append('\n');
            all.setSpan(new ForegroundColorSpan(Config.isRaw(lines[i]) ? FAINT : TEXT), start, all.length(), 0);
        }
        return all;
    }

    private void openUpdate(Dialog dialog) {
        showUpdate(dialog);
        Update.check(getApplicationContext(), null);
    }

    private void showUpdate(final Dialog dialog) {
        LinearLayout box = column();
        updateHead = text(box, 22, TEXT);
        updateHead.setPadding(px(18), px(4), px(18), px(8));
        updateBody = text(box, 17, MUTED);
        updateBody.setPadding(px(18), 0, px(18), px(18));
        updateBody.setLineSpacing(px(3), 1);
        updateBody.setMinLines(4); // tải xong thì thêm chữ, để sẵn chỗ
        final boolean auto = Config.autoUpdate(this);
        if (Update.possible()) {
            choice(box, "Tự cập nhật", auto ? "✓" : "Đang tắt", auto, auto ? OK : MUTED, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Update.setAuto(getApplicationContext(), !auto);
                    showUpdate(dialog);
                }
            });
        }
        LinearLayout actions = hint(!Update.possible() ? "Bản giả lập phải cài tay. Bản trên xe thì tự cập nhật."
                : auto ? "Có mạng là tự tải về, lần máy lên sau tự cài." : "Bật lên thì có bản mới là tự tải, tự cài.");
        updateGo = ghost(actions, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Update.release != null && Update.possible()) Update.installNow(getApplicationContext());
                else Update.check(getApplicationContext(), null);
            }
        });
        showUpdateState();
        show(dialog, "Cập nhật", scrolling(box), 660, actions);
    }

    /** Có bản mới chưa, đang làm tới đâu: hiện lên nút ở góc và trong hộp cập nhật. */
    private void showUpdateState() {
        Update.Release found = Update.release;
        Update.Step step = Update.step;
        updateBtn.setVisibility(found == null ? View.GONE : View.VISIBLE);
        if (updateHead == null) return;

        String head, body = found == null ? running() : found.news, go = "Kiểm tra lại";
        switch (step) {
            case ASKING: head = "Đang xem có bản mới không…"; go = null; break;
            case NEWEST: head = "Đang dùng bản mới nhất"; break;
            case LOADING: head = "Đang tải bản mới  ·  " + Update.percent + "%"; go = null; break;
            case INSTALLING:
                head = "Đang cài bản mới…";
                body = "Nút vô lăng ngưng chừng 20 giây. Màn hình này tắt đi, cài xong tự mở lại, máy chậm thì chừng một phút.";
                go = null;
                break;
            case UNKNOWN: head = "Chưa biết có bản mới hay không"; break;
            default:
                head = "Có bản mới " + (found == null ? "" : found.version);
                if (!Update.possible()) break;
                go = step == Update.Step.READY ? "Cài ngay" : "Cập nhật ngay";
                body += "\n" + (step == Update.Step.READY ? "Đã tải sẵn. " : "")
                        + "Cài thì nút vô lăng ngưng chừng 20 giây, nên bấm lúc đang đỗ.";
        }
        updateHead.setText(head);
        updateBody.setText(Update.problem == null ? body : Update.problem);
        updateGo.setText(go);
        updateGo.setTextColor(found == null ? GHOST : OK);
        updateGo.setVisibility(go == null ? View.GONE : View.VISIBLE);
    }

    private String running() {
        PackageInfo me = Config.installed(this);
        return "Đang chạy bản " + me.versionCode + ", cài lúc "
                + new SimpleDateFormat("HH:mm 'ngày' dd/MM/yyyy", Locale.ROOT).format(new Date(me.lastUpdateTime)) + ".";
    }

    /** Hộp nổi bo góc: tiêu đề, nội dung, hàng nút dưới cùng. Hộp đang mở thì thay nội dung. */
    private void show(final Dialog dialog, String title, View content, int maxWidth, LinearLayout actions) {
        Window window = dialog.getWindow();
        if (!dialog.isShowing()) window.requestFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = column();
        panel.setBackground(rounded(PANEL, 24, 0x24FFFFFF));
        panel.setPadding(px(20), px(20), px(20), px(16));

        TextView head = text(panel, 22, TEXT);
        head.setText(title);
        head.setTypeface(medium());
        head.setPadding(px(6), 0, 0, px(12));
        panel.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout bottom = actions != null ? actions : new LinearLayout(this);
        bottom.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, px(12), 0, 0);
        ghost(bottom, "Đóng", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        panel.addView(bottom);
        dialog.setContentView(panel);

        // Tính cỡ trước khi hiện, chừa lề quanh hộp dù nội dung dài.
        View screen = findViewById(android.R.id.content);
        int width = Math.min(px(maxWidth), screen.getWidth() - px(48));
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screen.getHeight() - px(40), View.MeasureSpec.AT_MOST));
        window.setLayout(width, panel.getMeasuredHeight());
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0.7f);
        dialog.show();
        shown = dialog;
        changedAt = SystemClock.uptimeMillis();
    }

    // ---------------- dựng giao diện ----------------

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(LinearLayout root, int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
        t.setTextColor(color);
        root.addView(t);
        return t;
    }

    /** Nút phụ: chỉ có viền mảnh. */
    private TextView ghost(LinearLayout bar, String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * unit);
        t.setTextColor(GHOST);
        t.setTypeface(medium());
        t.setPadding(px(18), px(10), px(18), px(10));
        t.setBackground(ripple(rounded(0, 22, 0x2EFFFFFF), 22));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(10);
        bar.addView(t, lp);
        return t;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radius));
        if (stroke != 0) d.setStroke(Math.max(1, px(1)), stroke);
        return d;
    }

    private static GradientDrawable oval(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    private RippleDrawable ripple(Drawable content, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), content, rounded(Color.WHITE, radius, 0));
    }

    /** Hình nút nguồn. Vẽ lấy vì font trên xe có thể không có ký hiệu này. */
    private Drawable powerSign(int color) {
        Path path = new Path();
        path.addArc(14.5f, 15.5f, 31.5f, 32.5f, -55, 290);
        path.moveTo(23, 12.5f);
        path.lineTo(23, 22);
        return sign(path, color);
    }

    /** Hình bóng nói. */
    private Drawable bubble(int color) {
        Path path = new Path();
        path.addRoundRect(13, 14, 33, 28.5f, 5, 5, Path.Direction.CW);
        path.moveTo(18.5f, 28.5f);
        path.lineTo(18.5f, 33);
        path.lineTo(23.5f, 28.5f);
        path.moveTo(18.5f, 21.25f);
        path.lineTo(27.5f, 21.25f);
        return sign(path, color);
    }

    private static Drawable sign(Path path, int color) {
        ShapeDrawable sign = new ShapeDrawable(new PathShape(path, 46, 46));
        Paint paint = sign.getPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(color);
        return sign;
    }

    private static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private int px(int v) {
        return Math.round(v * unit);
    }
}
