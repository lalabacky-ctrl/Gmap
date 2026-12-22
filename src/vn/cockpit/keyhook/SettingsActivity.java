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
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Màn hình gán nút vô lăng: bấm 1 / 2 / 3 lần để mở app hoặc camera 360. */
public class SettingsActivity extends Activity {
    private static final int BG_TOP = 0xFF0A0D13;
    private static final int BG_BOTTOM = 0xFF151C2A;
    private static final int PANEL = 0xFF171D2A;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFF8C96AB;
    private static final int FAINT = 0xFF565F73;
    private static final int LINE = 0x1AFFFFFF;
    private static final int OK = 0xFF4CD08A;
    private static final int BAD = 0xFFFF7A6B;

    /** Một ô "bấm mấy lần" trên màn hình. */
    private static final class Slot {
        String key;
        int clicks;
        TextView value;
        TextView arrow;
        ImageView icon;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Slot> slots = new ArrayList<>();
    private TextView status;
    private TextView last;
    private TextView windowBtn;
    private Boolean connected;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            ping();
            updateStatus();
            h.postDelayed(this, 1000);
        }
    };

    private Intent command(String cmd) {
        return new Intent(KeyHook.COMMAND).setPackage(getPackageName())
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra("cmd", cmd);
    }

    /** Phần xử lý phím của AutoKeyServer có đang chạy không. */
    private void ping() {
        sendOrderedBroadcast(command("ping"), null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                connected = getResultCode() == 1;
                updateStatus();
            }
        }, null, Activity.RESULT_CANCELED, null, null);
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(b);
        getWindow().setStatusBarColor(BG_TOP);
        getWindow().setNavigationBarColor(BG_BOTTOM);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG_TOP, BG_BOTTOM}));
        LinearLayout root = column();
        root.setPadding(dp(32), dp(16), dp(32), dp(14));
        root.setClipChildren(false);
        scroll.addView(root);

        buildTopBar(root);

        // Hai nút ở hai bên, vô lăng ở giữa.
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        root.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        buildKey(row, Config.HOME, WheelView.GELLY_COLOR);
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f);
        middle.leftMargin = middle.rightMargin = dp(16);
        row.addView(new WheelView(this), middle);
        buildKey(row, Config.MODE, WheelView.MODE_COLOR);

        TextView help = text(root, 14, 0xFF77819A);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        help.setText("Để nguyên thì nút chạy như xe   ·   Gán bấm 2–3 lần thì bấm 1 lần chậm hơn một nhịp"
                + "   ·   Số lùi với camera 360 toàn màn hình thì không mở app đè lên");

        setContentView(scroll);
        updateSlots();
    }

    private void buildTopBar(LinearLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(bar);

        TextView title = text(bar, 28, TEXT);
        title.setText("AutoKey");
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setPadding(0, 0, dp(20), 0);

        status = text(bar, 14, MUTED);
        status.setTypeface(medium());
        status.setPadding(dp(14), dp(6), dp(14), dp(6));

        last = text(bar, 14, MUTED);
        last.setSingleLine();
        last.setEllipsize(TextUtils.TruncateAt.END);
        last.setPadding(dp(16), 0, dp(16), 0);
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
        head.setPadding(dp(6), 0, 0, dp(4));
        box.addView(head);
        View dot = new View(this);
        dot.setBackground(oval(color));
        head.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        TextView title = text(head, 20, TEXT);
        title.setText(Config.keyName(key));
        title.setTypeface(medium());
        title.setPadding(dp(12), 0, 0, 0);

        for (int n = 1; n <= Config.MAX_CLICKS; n++) {
            final Slot slot = new Slot();
            slot.key = key;
            slot.clicks = n;

            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(ripple(rounded(0x0DFFFFFF, 18, LINE), 18));
            card.setPadding(dp(16), dp(12), dp(20), dp(12));
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    chooseAction(slot);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(10);
            box.addView(card, lp);

            TextView badge = new TextView(this);
            badge.setText(n + "×");
            badge.setTextColor(color);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            badge.setTypeface(medium());
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(oval(color & 0x00FFFFFF | 0x1F000000));
            card.addView(badge, new LinearLayout.LayoutParams(dp(46), dp(46)));

            LinearLayout words = column();
            words.setPadding(dp(16), 0, dp(12), 0);
            card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            text(words, 13, MUTED).setText("Bấm " + n + " lần");
            slot.value = text(words, 21, TEXT);
            slot.value.setTypeface(medium());
            slot.value.setSingleLine();
            slot.value.setEllipsize(TextUtils.TruncateAt.END);

            slot.icon = new ImageView(this);
            card.addView(slot.icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
            slot.arrow = text(card, 26, FAINT);
            slot.arrow.setText("›");
            slots.add(slot);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSlots();
        h.post(refresh);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresh);
    }

    private void updateStatus() {
        int color = connected == null ? MUTED : connected ? OK : BAD;
        status.setText(connected == null ? "●  Đang kiểm tra…"
                : connected ? "●  Đang chạy" : "●  Chưa chạy — khởi động lại đầu máy");
        status.setTextColor(color);
        status.setBackground(rounded(color & 0x00FFFFFF | 0x1A000000, 20, 0));
        String[] lines = Config.readLog(this).split("\n");
        String line = lines[lines.length - 1];
        last.setText(line.isEmpty() ? "Bấm thử nút trên vô lăng để kiểm tra" : "Gần nhất  " + line);
    }

    private void updateSlots() {
        for (Slot slot : slots) {
            String action = Config.get(this, slot.key, slot.clicks);
            slot.value.setText(Config.label(this, action));
            slot.value.setTextColor(Config.NONE.equals(action) ? FAINT : TEXT);
            Drawable icon = appIcon(action);
            slot.icon.setImageDrawable(icon);
            slot.icon.setVisibility(icon == null ? View.GONE : View.VISIBLE);
            slot.arrow.setVisibility(icon == null ? View.VISIBLE : View.GONE);
        }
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
        final Dialog dialog = new Dialog(this);
        LinearLayout list = column();
        String current = Config.get(this, slot.key, slot.clicks);
        int accent = Config.MODE.equals(slot.key) ? WheelView.MODE_COLOR : WheelView.GELLY_COLOR;
        String[] actions = {Config.DEFAULT, Config.NONE, Config.CAMERA_360, Config.GO_HOME, null};
        for (final String action : actions) {
            boolean selected = action == null ? current.startsWith(Config.APP_PREFIX) : action.equals(current);
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(18), dp(14), dp(18), dp(14));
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
                    dialog.dismiss();
                    if (action == null) {
                        chooseApp(slot);
                    } else {
                        Config.set(SettingsActivity.this, slot.key, slot.clicks, action);
                        updateSlots();
                    }
                }
            });
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        show(dialog, Config.keyName(slot.key) + "  ·  bấm " + slot.clicks + " lần", scroll, 560, null);
    }

    private void chooseApp(final Slot slot) {
        final PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> apps = pm.queryIntentActivities(launcher, 0);
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString());
            }
        });

        final Dialog dialog = new Dialog(this);
        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(140));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(8));
        grid.setSelector(rounded(0x22FFFFFF, 16, 0));
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return apps.size(); }
            @Override public Object getItem(int position) { return apps.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View reuse, ViewGroup parent) {
                LinearLayout cell = column();
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(6), dp(12), dp(6), dp(12));
                ImageView icon = new ImageView(SettingsActivity.this);
                icon.setImageDrawable(apps.get(position).loadIcon(pm));
                cell.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
                TextView name = text(cell, 15, TEXT);
                name.setText(apps.get(position).loadLabel(pm));
                name.setGravity(Gravity.CENTER_HORIZONTAL);
                name.setLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setPadding(0, dp(8), 0, 0);
                return cell;
            }
        });
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                ResolveInfo r = apps.get(position);
                ComponentName cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
                Config.set(SettingsActivity.this, slot.key, slot.clicks, Config.APP_PREFIX + cn.flattenToString());
                updateSlots();
                dialog.dismiss();
            }
        });
        show(dialog, "Chọn ứng dụng", grid, 920, null);
    }

    private void showLog() {
        final String log = Config.readLog(this);
        TextView tv = new TextView(this);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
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

    /** Hộp nổi bo góc: tiêu đề, nội dung, hàng nút dưới cùng. */
    private void show(final Dialog dialog, String title, View content, int widthDp, LinearLayout actions) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = column();
        panel.setBackground(rounded(PANEL, 24, 0x24FFFFFF));
        panel.setPadding(dp(20), dp(20), dp(20), dp(16));

        TextView head = text(panel, 22, TEXT);
        head.setText(title);
        head.setTypeface(medium());
        head.setPadding(dp(6), 0, 0, dp(12));
        panel.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout bottom = actions != null ? actions : new LinearLayout(this);
        bottom.setGravity(Gravity.END);
        bottom.setPadding(0, dp(12), 0, 0);
        ghost(bottom, "Đóng", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        panel.addView(bottom);

        dialog.setContentView(panel);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0.7f);
        dialog.show();
        int screen = getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(dp(widthDp), screen - dp(48)), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ---------------- dựng giao diện ----------------

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(LinearLayout root, int sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        root.addView(t);
        return t;
    }

    /** Nút phụ: chỉ có viền mảnh. */
    private TextView ghost(LinearLayout bar, String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTextColor(0xFFC6CEDD);
        t.setTypeface(medium());
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        t.setBackground(ripple(rounded(0, 22, 0x2EFFFFFF), 22));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(10);
        bar.addView(t, lp);
        return t;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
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

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
