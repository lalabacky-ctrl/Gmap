package vn.cockpit.keyhook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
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
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Button> slots = new ArrayList<>();
    private TextView status;
    private Button windowBtn;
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
        setTheme(android.R.style.Theme_DeviceDefault);
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView appTitle = text(root, 24);
        appTitle.setText("AutoKey");
        appTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appTitle.setPadding(0, 0, 0, dp(12));

        status = text(root, 16);
        status.setLineSpacing(0, 1.2f);

        for (final String key : Config.KEYS) {
            TextView title = text(root, 18);
            title.setText(Config.keyName(key));
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setPadding(0, dp(18), 0, dp(6));
            for (int n = 1; n <= Config.MAX_CLICKS; n++) {
                final int clicks = n;
                Button slot = button(root, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        chooseAction(key, clicks);
                    }
                });
                slot.setTag(new Object[]{key, clicks});
                slots.add(slot);
            }
        }
        updateSlots();

        TextView gap = text(root, 16);
        gap.setPadding(0, dp(12), 0, 0);
        windowBtn = button(root, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Config.cycleWindow(SettingsActivity.this);
                updateWindow();
            }
        });
        updateWindow();

        button(root, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sendBroadcast(command("avm"));
                if (!Boolean.TRUE.equals(connected)) toast("Phần xử lý phím chưa chạy");
            }
        }).setText("Thử mở / tắt camera 360");

        button(root, new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(); }
        }).setText("Nhật ký");

        TextView help = text(root, 14);
        help.setPadding(0, dp(16), 0, 0);
        help.setText("Lưu ý:\n"
                + "• Nút nào để nguyên (1 lần: Như xe, 2 và 3 lần: Không làm gì) thì xe xử lý như cũ.\n"
                + "• Đã gán bấm 2 hoặc 3 lần thì bấm 1 lần chậm hơn một chút, vì app chờ xem bạn có bấm tiếp không.\n"
                + "• Đang số lùi và camera 360 đang toàn màn hình thì không mở app khác.");

        setContentView(scroll);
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
        StringBuilder sb = new StringBuilder("• Phần xử lý phím: ");
        sb.append(connected == null ? "đang kiểm tra…"
                : connected ? "ĐANG CHẠY" : "CHƯA CHẠY (khởi động lại đầu máy)");
        String[] lines = Config.readLog(this).split("\n");
        String last = lines[lines.length - 1];
        sb.append("\n• Gần nhất: ").append(last.isEmpty() ? "—" : last);
        status.setText(sb.toString());
    }

    private void updateSlots() {
        for (Button slot : slots) {
            Object[] tag = (Object[]) slot.getTag();
            String key = (String) tag[0];
            int clicks = (Integer) tag[1];
            slot.setText("Bấm " + clicks + " lần: " + Config.label(this, Config.get(this, key, clicks)));
        }
    }

    private void updateWindow() {
        windowBtn.setText("Thời gian chờ lần bấm kế tiếp: " + Config.window(this) + " ms (bấm để đổi)");
    }

    private void chooseAction(final String key, final int clicks) {
        final String[] actions = {Config.DEFAULT, Config.NONE, Config.CAMERA_360, Config.GO_HOME, null};
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) {
            labels[i] = actions[i] == null ? "Mở ứng dụng…" : Config.label(this, actions[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(Config.keyName(key) + " — bấm " + clicks + " lần")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (actions[which] == null) {
                            chooseApp(key, clicks);
                        } else {
                            Config.set(SettingsActivity.this, key, clicks, actions[which]);
                            updateSlots();
                        }
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void chooseApp(final String key, final int clicks) {
        final PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> apps = pm.queryIntentActivities(launcher, 0);
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString());
            }
        });
        String[] labels = new String[apps.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = apps.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this)
                .setTitle("Chọn ứng dụng")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        ResolveInfo r = apps.get(which);
                        ComponentName cn = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
                        Config.set(SettingsActivity.this, key, clicks, Config.APP_PREFIX + cn.flattenToString());
                        updateSlots();
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void showLog() {
        final String text = Config.readLog(this);
        TextView tv = new TextView(this);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(dp(16), dp(12), dp(16), dp(12));
        tv.setText(text.isEmpty() ? "(chưa có)" : text);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("Nhật ký")
                .setView(sv)
                .setPositiveButton("Sao chép", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("nhat ky", text));
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    // ---------------- dựng giao diện ----------------

    private TextView text(LinearLayout root, int sp) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        root.addView(t);
        return t;
    }

    private Button button(LinearLayout root, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setOnClickListener(l);
        root.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
