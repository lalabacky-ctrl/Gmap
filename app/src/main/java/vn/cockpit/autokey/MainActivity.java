package vn.cockpit.autokey;

import android.app.Activity;
import android.app.AlertDialog;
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
public class MainActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Button> slots = new ArrayList<>();
    private TextView status;
    private Button windowBtn;
    private Boolean connected;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            KeyServer.ping(MainActivity.this, new KeyServer.PingResult() {
                @Override public void done(boolean ok) {
                    connected = ok;
                    updateStatus();
                }
            });
            updateStatus();
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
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

        for (final String key : KeyMap.KEYS) {
            TextView title = text(root, 18);
            title.setText(KeyMap.keyName(key));
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setPadding(0, dp(18), 0, dp(6));
            for (int n = 1; n <= KeyMap.MAX_CLICKS; n++) {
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
                KeyMap.cycleWindow(MainActivity.this);
                updateWindow();
            }
        });
        updateWindow();

        button(root, new View.OnClickListener() {
            @Override public void onClick(View v) {
                KeyServer.run(MainActivity.this, KeyMap.MODE, KeyMap.CAMERA_360);
                if (!Boolean.TRUE.equals(connected)) toast("Chưa kết nối AutoKeyServer");
            }
        }).setText("Thử mở / tắt camera 360");

        button(root, new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(); }
        }).setText("Nhật ký");

        TextView help = text(root, 14);
        help.setPadding(0, dp(16), 0, 0);
        help.setText("Lưu ý:\n"
                + "• Cần cài AutoKeyServer bản vá (file AutoKeyServer-va.apk) rồi khởi động lại đầu máy.\n"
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
        StringBuilder sb = new StringBuilder("• AutoKeyServer bản vá: ");
        sb.append(connected == null ? "đang kiểm tra…" : connected ? "ĐÃ KẾT NỐI" : "CHƯA KẾT NỐI");
        sb.append("\n• Phím gần nhất: ").append(KeyReceiver.sLast.isEmpty() ? "—" : KeyReceiver.sLast);
        status.setText(sb.toString());
    }

    private void updateSlots() {
        for (Button slot : slots) {
            Object[] tag = (Object[]) slot.getTag();
            String key = (String) tag[0];
            int clicks = (Integer) tag[1];
            slot.setText("Bấm " + clicks + " lần: " + KeyMap.label(this, KeyMap.get(this, key, clicks)));
        }
    }

    private void updateWindow() {
        windowBtn.setText("Thời gian chờ lần bấm kế tiếp: " + KeyMap.window(this) + " ms (bấm để đổi)");
    }

    private void chooseAction(final String key, final int clicks) {
        final String[] actions = {KeyMap.DEFAULT, KeyMap.NONE, KeyMap.CAMERA_360, KeyMap.GO_HOME, null};
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) {
            labels[i] = actions[i] == null ? "Mở ứng dụng…" : KeyMap.label(this, actions[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle(KeyMap.keyName(key) + " — bấm " + clicks + " lần")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (actions[which] == null) {
                            chooseApp(key, clicks);
                        } else {
                            KeyMap.set(MainActivity.this, key, clicks, actions[which]);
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
                        KeyMap.set(MainActivity.this, key, clicks, KeyMap.APP_PREFIX + cn.flattenToString());
                        updateSlots();
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void showLog() {
        final String text = AppLog.dump();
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
