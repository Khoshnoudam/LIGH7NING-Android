package com.ligh7ning.vpn;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int VPN_PERMISSION = 41;
    private static final int CYAN = Color.rgb(63, 215, 247);
    private static final int TEXT = Color.rgb(236, 244, 246);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 350);
        }
    };
    private ProfileStore profiles;
    private Spinner serverPicker;
    private TextView status;
    private Button power;
    private Button add;
    private Button delete;
    private long pendingId = -1;
    private TunnelService.State lastState;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        profiles = new ProfileStore(this);
        if (state != null) pendingId = state.getLong("pending-profile", -1);
        getWindow().setStatusBarColor(Color.rgb(9, 16, 23));
        getWindow().setNavigationBarColor(Color.rgb(9, 16, 23));
        getWindow().getDecorView().setSystemUiVisibility(0);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setBackgroundColor(Color.rgb(9, 16, 23));
        content.setPadding(dp(24), dp(28), dp(24), dp(24));
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(dp(24) + insets.getSystemWindowInsetLeft(), dp(28) + insets.getSystemWindowInsetTop(),
                dp(24) + insets.getSystemWindowInsetRight(), dp(24) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll.addView(content);
        setContentView(scroll);
        content.requestApplyInsets();

        TextView title = text("LIGH7NING", 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.14f);
        content.addView(title, block(42, 20));

        status = text("قطع است", 17);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status, block(64, 20));

        power = button("اتصال");
        power.setTextSize(21);
        power.setTextColor(Color.rgb(3, 20, 28));
        var ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(CYAN);
        ring.setStroke(dp(5), Color.rgb(18, 119, 142));
        power.setBackground(ring);
        var circle = new LinearLayout.LayoutParams(dp(144), dp(144));
        circle.bottomMargin = dp(30);
        content.addView(power, circle);
        power.setOnClickListener(view -> connectOrStop());

        content.addView(text("پروفایل اتصال", 14), block(26, 6));
        serverPicker = new Spinner(this);
        serverPicker.setContentDescription("انتخاب پروفایل اتصال");
        serverPicker.setBackgroundTintList(ColorStateList.valueOf(CYAN));
        content.addView(serverPicker, block(54, 10));

        add = button("افزودن کانفیگ");
        add.setOnClickListener(view -> importProfile());
        content.addView(add, block(52, 6));

        delete = button("حذف پروفایل");
        delete.setOnClickListener(view -> deleteProfile());
        content.addView(delete, block(52, 0));
        refreshProfiles(getPreferences(MODE_PRIVATE).getLong("selected", -1));
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(update);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(update);
        super.onPause();
    }

    @Override protected void onDestroy() {
        profiles.close();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("pending-profile", pendingId);
    }

    private void render() {
        TunnelService.State observed = TunnelService.status();
        if (observed.equals(lastState)) return;
        lastState = observed;
        status.setText(observed.text());
        boolean idle = observed.phase() == TunnelService.Phase.OFF || observed.phase() == TunnelService.Phase.FAILED;
        power.setText(idle ? "اتصال" : observed.phase() == TunnelService.Phase.STOPPING ? "در حال قطع" : "قطع اتصال");
        power.setEnabled(observed.phase() != TunnelService.Phase.STOPPING);
        add.setEnabled(idle);
        delete.setEnabled(idle && selected() != null);
        serverPicker.setEnabled(idle);
    }

    private void refreshProfiles(long id) {
        List<ProfileStore.Profile> saved = profiles.list();
        var adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, saved);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        serverPicker.setAdapter(adapter);
        for (int i = 0; i < saved.size(); i++) {
            if (saved.get(i).id() == id) {
                serverPicker.setSelection(i);
                break;
            }
        }
        lastState = null;
        render();
    }

    private ProfileStore.Profile selected() {
        return (ProfileStore.Profile) serverPicker.getSelectedItem();
    }

    private void connectOrStop() {
        var phase = TunnelService.status().phase();
        if (phase != TunnelService.Phase.OFF && phase != TunnelService.Phase.FAILED) {
            startService(new Intent(this, TunnelService.class).setAction(TunnelService.STOP));
            return;
        }
        ProfileStore.Profile profile = selected();
        if (profile == null) {
            importProfile();
            return;
        }
        pendingId = profile.id();
        Intent permission = VpnService.prepare(this);
        if (permission != null) startActivityForResult(permission, VPN_PERMISSION);
        else startWithPermission();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != VPN_PERMISSION) return;
        if (result == RESULT_OK) startWithPermission();
        else {
            pendingId = -1;
            Toast.makeText(this, "مجوز VPN داده نشد.", Toast.LENGTH_SHORT).show();
        }
    }

    private void startWithPermission() {
        long id = pendingId;
        pendingId = -1;
        if (id < 0) return;
        getPreferences(MODE_PRIVATE).edit().putLong("selected", id).apply();
        Intent connection = new Intent(this, TunnelService.class).setAction(TunnelService.START)
            .putExtra(TunnelService.PROFILE, id);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(connection);
        else startService(connection);
        var settings = getPreferences(MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33 && !settings.getBoolean("asked-notifications", false) &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            settings.edit().putBoolean("asked-notifications", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 42);
        }
    }

    private void importProfile() {
        EditText link = new EditText(this);
        link.setHint("aether://…");
        link.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        link.setTextDirection(View.TEXT_DIRECTION_LTR);
        link.setMaxLines(3);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("ورود کانفیگ").setView(link)
            .setNegativeButton("لغو", null)
            .setNeutralButton("چسباندن", null)
            .setPositiveButton("ذخیره", null).create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                var clipboard = getSystemService(ClipboardManager.class);
                var item = clipboard.getPrimaryClip();
                if (item != null && item.getItemCount() > 0) {
                    link.setText(item.getItemAt(0).getText());
                }
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                try {
                    long id = profiles.save(link.getText().toString());
                    refreshProfiles(id);
                    dialog.dismiss();
                } catch (IllegalArgumentException invalid) {
                    link.setError(invalid.getMessage());
                } catch (RuntimeException storageError) {
                    link.setError("ذخیرهٔ پروفایل انجام نشد.");
                }
            });
        });
        dialog.show();
    }

    private void deleteProfile() {
        ProfileStore.Profile profile = selected();
        if (profile == null) return;
        new AlertDialog.Builder(this).setTitle("حذف پروفایل")
            .setMessage(profile.name()).setNegativeButton("لغو", null)
            .setPositiveButton("حذف", (dialog, which) -> {
                profiles.delete(profile.id());
                refreshProfiles(-1);
            }).show();
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(TEXT);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private Button button(String label) {
        Button view = new Button(this);
        view.setText(label);
        view.setAllCaps(false);
        return view;
    }

    private LinearLayout.LayoutParams block(int height, int spacing) {
        var size = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(height));
        size.bottomMargin = dp(spacing);
        return size;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
