package com.hotspotgate.chopindhcp;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Offline settings screen for managing DHCP reservations. */
public final class ModuleActivity extends Activity {
    private TextView status;
    private TextView message;
    private TextView reservations;
    private EditText mac;
    private EditText ip;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int padding = (int) (getResources().getDisplayMetrics().density * 20);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setTextSize(22);
        title.setText("HotspotGate DHCP 保留");
        page.addView(title);
        status = new TextView(this);
        page.addView(status);
        mac = input("设备 MAC，例如 aa:bb:cc:dd:ee:ff");
        page.addView(mac, matchWrap());
        ip = input("固定地址，例如 192.168.104.128");
        page.addView(ip, matchWrap());
        Button reserve = new Button(this);
        reserve.setText("保存地址保留");
        reserve.setOnClickListener(view -> call("reserve"));
        page.addView(reserve, matchWrap());
        Button remove = new Button(this);
        remove.setText("删除该设备保留");
        remove.setOnClickListener(view -> call("remove"));
        page.addView(remove, matchWrap());
        message = new TextView(this);
        page.addView(message, matchWrap());
        reservations = new TextView(this);
        page.addView(reservations, matchWrap());
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private EditText input(String hint) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        return field;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void call(String method) {
        try {
            Bundle input = new Bundle();
            input.putString(ReservationProvider.EXTRA_MAC, mac.getText().toString());
            input.putString(ReservationProvider.EXTRA_IP, ip.getText().toString());
            Bundle result = getContentResolver().call(ReservationProvider.URI, method, null, input);
            message.setText(result == null ? "操作失败" : result.getString("error", "已保存"));
        } catch (RuntimeException error) { message.setText("保存失败：" + error.getMessage()); }
        refresh();
    }

    private void refresh() {
        try {
            Bundle state = getContentResolver().call(ReservationProvider.URI, "status", null, Bundle.EMPTY);
            status.setText(state != null && state.getBoolean("hookStarted") ? "DHCP Hook 已加载" : "DHCP Hook 尚未加载或当前未运行热点");
            Bundle result = getContentResolver().call(ReservationProvider.URI, "list", null, Bundle.EMPTY);
            StringBuilder text = new StringBuilder("设备地址保留");
            java.util.ArrayList<Bundle> rows = result == null ? null : result.getParcelableArrayList(ReservationProvider.EXTRA_RESERVATIONS);
            if (rows != null) for (Bundle row : rows) text.append(System.lineSeparator()).append(row.getString(ReservationProvider.EXTRA_IP)).append("  ").append(row.getString(ReservationProvider.EXTRA_MAC))
                    .append(row.getBoolean(ReservationProvider.EXTRA_MANUAL) ? "  手动" : "  自动");
            reservations.setText(text);
        } catch (RuntimeException error) { status.setText("地址保留服务不可用：" + error.getMessage()); }
    }
}
