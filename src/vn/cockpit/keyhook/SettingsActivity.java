package vn.cockpit.keyhook;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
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
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Màn hình gán nút vô lăng: bấm 1 / 2 / 3 lần để mở app hoặc camera 360. */
public class SettingsActivity extends Activity {
    private static final int BG_TOP = 0xFF0A0D13;
    private static final int BG_BOTTOM = 0xFF151C2A;
    private static final int PANEL = 0xFF171D2A;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFF8C96AB;
    private static final int FAINT = 0xFF737D93;
    private static final int LINE = 0x1AFFFFFF;
    private static final int OK = 0xFF4CD08A;
    private static final int BAD = 0xFFFF7A6B;
    /** Cỡ màn hình lúc thiết kế. Mọi kích thước nhân theo màn hình thật nên màn nào cũng cùng một bố cục. */
    private static final float DESIGN_WIDTH = 1280, DESIGN_HEIGHT = 680;

    /** Một ô "bấm mấy lần" trên màn hình. */
    private static final class Slot {
        String key;
        int clicks;
        TextView value;
        TextView arrow;
        ImageView icon;
    }

    /** Một app trong hộp chọn, đọc sẵn tên và icon để cuộn không khựng. */
    private static final class App {
        /** Tên màn hình + file APK: app được cập nhật thì file APK đổi, phải đọc lại. */
        String id;
        ComponentName name;
        String label;
        Drawable icon;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    /** Số điểm ảnh của một đơn vị thiết kế. */
    private float unit;
    private final List<Slot> slots = new ArrayList<>();
    private List<App> apps = Collections.emptyList();
    private TextView status;
    private TextView last;
    private TextView windowBtn;
    private WheelView wheel;
    private Boolean connected;
    private String lastLine;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            ping();
            showLastLine();
            // Chưa chạy thì hỏi liên tục để báo sớm, đang chạy thì hỏi thưa thôi.
            h.postDelayed(this, Boolean.TRUE.equals(connected) ? 5000 : 1000);
        }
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
                setConnected(getResultCode() == 1);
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
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f);
        middle.leftMargin = middle.rightMargin = px(16);
        wheel = new WheelView(this);
        row.addView(wheel, middle);
        buildKey(row, Config.MODE, WheelView.MODE_COLOR);

        TextView help = text(root, 14, 0xFF77819A);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        help.setText("Để nguyên thì nút chạy như xe   ·   Gán bấm 2–3 lần thì bấm 1 lần chậm hơn một nhịp"
                + "   ·   Số lùi với camera 360 toàn màn hình thì không mở app đè lên");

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

        windowBtn = ghost(bar, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Config.cycleWindow(SettingsActivity.this);
                updateWindow();
            }
        });
        updateWindow();
        ghost(bar, "Thử camera 360", new View.OnClickListener() {
            @Override public void onClick(View v) {
                sendBroadcast(command("avm"));
                if (!Boolean.TRUE.equals(connected)) toast("Phần xử lý phím chưa chạy");
            }
        });
        ghost(bar, "Nhật ký", new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(); }
        });
    }

    /** Một cột: tên nút và ba thẻ bấm 1 / 2 / 3 lần. */
    private void buildKey(LinearLayout row, final String key, int color) {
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

        for (int n = 1; n <= Config.MAX_CLICKS; n++) {
            final Slot slot = new Slot();
            slot.key = key;
            slot.clicks = n;

            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(ripple(rounded(0x0DFFFFFF, 18, LINE), 18));
            card.setPadding(px(16), px(12), px(20), px(12));
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    chooseAction(slot);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(10);
            box.addView(card, lp);

            TextView badge = new TextView(this);
            badge.setText(n + "×");
            badge.setTextColor(color);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
            badge.setTypeface(medium());
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(oval(color & 0x00FFFFFF | 0x1F000000));
            card.addView(badge, new LinearLayout.LayoutParams(px(46), px(46)));

            LinearLayout words = column();
            words.setPadding(px(16), 0, px(12), 0);
            card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            text(words, 13, MUTED).setText("Bấm " + n + " lần");
            slot.value = text(words, 21, TEXT);
            slot.value.setTypeface(medium());
            slot.value.setSingleLine();
            slot.value.setEllipsize(TextUtils.TruncateAt.END);

            slot.icon = new ImageView(this);
            card.addView(slot.icon, new LinearLayout.LayoutParams(px(40), px(40)));
            slot.arrow = text(card, 26, FAINT);
            slot.arrow.setText("›");
            slots.add(slot);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSlots();
        lastLine = null; // dòng đọc đầu tiên là chuyện cũ, không nháy nút
        getContentResolver().registerContentObserver(Config.logUri(), false, logWatch);
        h.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresh);
        getContentResolver().unregisterContentObserver(logWatch);
    }

    private void setConnected(boolean now) {
        if (connected != null && connected == now) return;
        connected = now;
        showStatus(now ? "Đang chạy" : "Chưa chạy — khởi động lại đầu máy", now ? OK : BAD);
    }

    private void showStatus(String s, int color) {
        status.setText("●  " + s);
        status.setTextColor(color);
        status.setBackground(rounded(color & 0x00FFFFFF | 0x1A000000, 20, 0));
    }

    /** Hiện lần bấm gần nhất. Có dòng mới thì nháy đúng nút đó trên hình vô lăng. */
    private void showLastLine() {
        String line = Config.lastLine(this);
        if (line.equals(lastLine)) return;
        if (lastLine != null) {
            for (String key : Config.KEYS) if (line.contains(Config.keyName(key))) wheel.flash(key);
        }
        lastLine = line;
        last.setText(line.isEmpty() ? "Bấm thử nút trên vô lăng để kiểm tra" : "Gần nhất  " + line);
    }

    /** Hiện việc đã gán. Tên và icon phải mở file của app khác nên đọc ở luồng phụ. */
    private void updateSlots() {
        AsyncTask.SERIAL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                for (final Slot slot : slots) {
                    final String action = Config.get(SettingsActivity.this, slot.key, slot.clicks);
                    final String label = Config.label(SettingsActivity.this, action);
                    final Drawable icon = appIcon(action);
                    h.post(new Runnable() {
                        @Override public void run() { showSlot(slot, action, label, icon); }
                    });
                }
            }
        });
    }

    private void showSlot(Slot slot, String action, String label, Drawable icon) {
        slot.value.setText(label);
        slot.value.setTextColor(Config.NONE.equals(action) ? FAINT : TEXT);
        slot.icon.setImageDrawable(icon);
        slot.icon.setVisibility(icon == null ? View.GONE : View.VISIBLE);
        slot.arrow.setVisibility(icon == null ? View.VISIBLE : View.GONE);
    }

    /** Icon của app được gán, hoặc null. */
    private Drawable appIcon(String action) {
        if (!action.startsWith(Config.APP_PREFIX)) return null;
        ComponentName cn = ComponentName.unflattenFromString(action.substring(Config.APP_PREFIX.length()));
        if (cn == null) return null;
        try {
            return getPackageManager().getActivityIcon(cn);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void updateWindow() {
        windowBtn.setText("Chờ " + Config.window(this) + " ms");
    }

    // ---------------- hộp chọn ----------------

    private void chooseAction(final Slot slot) {
        loadApps(); // đọc trước, lát nữa bấm "Mở ứng dụng…" là có sẵn
        final Dialog dialog = new Dialog(this);
        LinearLayout list = column();
        String current = Config.get(this, slot.key, slot.clicks);
        int accent = Config.MODE.equals(slot.key) ? WheelView.MODE_COLOR : WheelView.GELLY_COLOR;
        String[] actions = {Config.DEFAULT, Config.NONE, Config.CAMERA_360, Config.GO_HOME, null};
        for (final String action : actions) {
            boolean selected = action == null ? current.startsWith(Config.APP_PREFIX) : action.equals(current);
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(px(18), px(14), px(18), px(14));
            item.setBackground(ripple(rounded(selected ? accent & 0x00FFFFFF | 0x1F000000 : 0, 14, 0), 14));
            item.setClickable(true);
            item.setFocusable(true);
            list.addView(item);
            TextView label = text(item, 20, TEXT);
            label.setText(action == null ? "Mở ứng dụng…" : Config.label(this, action));
            label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView mark = text(item, 20, accent);
            mark.setText(selected ? "✓" : action == null ? "›" : "");
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (action == null) {
                        chooseApp(dialog, slot);
                    } else {
                        assign(slot, action);
                        dialog.dismiss();
                    }
                }
            });
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        show(dialog, Config.keyName(slot.key) + "  ·  bấm " + slot.clicks + " lần", scroll, 560, null);
    }

    private void assign(Slot slot, String action) {
        Config.set(this, slot.key, slot.clicks, action);
        updateSlots();
    }

    /** Đổi nội dung hộp đang mở sang danh sách app, không đóng rồi mở lại để khỏi chớp màn hình. */
    private void chooseApp(final Dialog dialog, final Slot slot) {
        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(px(140));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(rounded(0x22FFFFFF, 16, 0));
        grid.setAdapter(appCells);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                assign(slot, Config.APP_PREFIX + apps.get(position).name.flattenToString());
                dialog.dismiss();
            }
        });

        FrameLayout box = new FrameLayout(this);
        box.addView(grid);
        if (apps.isEmpty()) {
            TextView loading = new TextView(this);
            loading.setText("Đang đọc danh sách ứng dụng…");
            loading.setTextColor(MUTED);
            loading.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
            loading.setGravity(Gravity.CENTER);
            box.addView(loading);
            grid.setEmptyView(loading);
            box.setMinimumHeight(getResources().getDisplayMetrics().heightPixels); // để sẵn chỗ, khỏi nhảy cỡ
        }
        show(dialog, "Chọn ứng dụng", box, 920, null);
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
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<App> found = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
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

    private void showLog() {
        final String log = Config.readLog(this);
        TextView tv = new TextView(this);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14 * unit);
        tv.setText(log.isEmpty() ? "(chưa có)" : log);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(tv);
        LinearLayout actions = new LinearLayout(this);
        ghost(actions, "Sao chép", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("nhat ky", log));
                toast("Đã chép nhật ký");
            }
        });
        show(new Dialog(this), "Nhật ký", scroll, 820, actions);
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
        bottom.setGravity(Gravity.END);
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
        t.setTextColor(0xFFC6CEDD);
        t.setTypeface(medium());
        t.setPadding(px(18), px(10), px(18), px(10));
        t.setBackground(ripple(rounded(0, 22, 0x2EFFFFFF), 22));
        t.setClickable(true);
        t.setFocusable(true);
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

    private static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private int px(int v) {
        return Math.round(v * unit);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
