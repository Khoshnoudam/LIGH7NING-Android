package com.ligh7ning.vpn;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import hev.htproxy.TProxyService;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TunnelService extends VpnService {
    static final String START = "com.ligh7ning.vpn.START";
    static final String STOP = "com.ligh7ning.vpn.STOP";
    static final String PROFILE = "profile";
    private static final String CHANNEL = "vpn";
    private static final int NOTIFICATION = 97;

    enum Phase { OFF, STARTING, CONNECTED, CHECKING, STOPPING, FAILED }
    record State(Phase phase, String text) {}
    private static volatile State current = new State(Phase.OFF, "قطع است");
    static State status() { return current; }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private AtomicBoolean stop;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            requestStop();
            return START_NOT_STICKY;
        }
        if (!START.equals(intent.getAction()) || stop != null) return START_NOT_STICKY;
        var manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "اتصال VPN",
                NotificationManager.IMPORTANCE_LOW));
        }
        current = new State(Phase.STARTING, "در حال خواندن پروفایل");
        startForeground(NOTIFICATION, notification(current.text()));
        stop = new AtomicBoolean();
        AtomicBoolean cancel = stop;
        long profile = intent.getLongExtra(PROFILE, -1);
        WORKER.execute(() -> runSession(profile, cancel));
        return START_NOT_STICKY;
    }

    private void runSession(long id, AtomicBoolean cancel) {
        String error = null;
        AetherEngine engine = null;
        ParcelFileDescriptor tun = null;
        File config = null;
        boolean tunStarted = false;
        try (var store = new ProfileStore(this)) {
            ProfileStore.Profile stored = store.find(id);
            if (stored == null) throw new IOException("پروفایل پیدا نشد.");
            AetherProfile profile = AetherProfile.parse(stored.link());
            if (cancel.get()) return;
            engine = AetherEngine.start(this, profile, cancel, message -> publish(cancel, Phase.STARTING, message));
            if (engine == null || !awaitInternet(engine, profile, cancel)) return;
            if (cancel.get()) return;
            publish(cancel, Phase.STARTING, "در حال فعال‌سازی VPN اندروید");
            tun = new Builder().setSession("LIGH7NING").setMtu(1400)
                .addAddress("198.18.0.1", 30).addRoute("0.0.0.0", 0)
                .addDnsServer("198.18.0.2").addDisallowedApplication(getPackageName())
                .establish();
            if (tun == null) throw new IOException("اندروید مجوز ساخت VPN را نداد.");
            config = File.createTempFile("tun-", ".yml", getCacheDir());
            try (var output = new FileOutputStream(config)) {
                output.write(tunConfig(engine.proxyPort).getBytes(StandardCharsets.UTF_8));
            }
            tunStarted = TProxyService.TProxyStartService(config.getAbsolutePath(), tun.getFd());
            if (!tunStarted) throw new IOException("انتقال ترافیک اندروید شروع نشد.");
            SystemClock.sleep(350);
            if (!TProxyService.TProxyIsRunning() || !engine.isAlive()) {
                throw new IOException("موتور انتقال ترافیک متوقف شد.");
            }
            if (cancel.get()) return;
            publish(cancel, Phase.CONNECTED, "متصل است");
            monitor(engine, cancel);
        } catch (Exception | LinkageError failure) {
            String message = failure.getMessage();
            error = message != null && message.chars().anyMatch(c -> c >= 0x0600 && c <= 0x06ff)
                ? message : "راه‌اندازی VPN کامل نشد. نوع کانفیگ و دسترسی شبکه را بررسی کن.";
        } finally {
            if (tunStarted) {
                try { TProxyService.TProxyStopService(); } catch (RuntimeException | LinkageError ignored) { }
            }
            if (tun != null) {
                try { tun.close(); } catch (IOException ignored) { }
            }
            if (engine != null) engine.close();
            if (config != null) config.delete();
            String failure = error;
            ui.post(() -> {
                if (stop != cancel) return;
                current = cancel.get() || failure == null ? new State(Phase.OFF, "قطع است")
                    : new State(Phase.FAILED, failure);
                stop = null;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            });
        }
    }

    private boolean awaitInternet(AetherEngine engine, AetherProfile profile, AtomicBoolean cancel) throws IOException {
        // A carrier may need additional time after its underlying connection opens.
        long deadline = SystemClock.elapsedRealtime() + (profile.canRegisterThroughCarrier() ? 240_000 : 120_000);
        while (!cancel.get() && SystemClock.elapsedRealtime() < deadline) {
            if (!engine.isAlive()) throw new IOException("موتور Aether متوقف شد. " + engine.stage());
            publish(cancel, Phase.STARTING, engine.stage());
            if (engine.canProbe(profile) && SocksProbe.internet(engine.proxyPort) && engine.isAlive()) return true;
            SystemClock.sleep(650);
        }
        if (cancel.get()) return false;
        throw new IOException("اینترنت از مسیر کانفیگ تأیید نشد. " + engine.stage());
    }

    private void monitor(AetherEngine engine, AtomicBoolean cancel) throws IOException {
        int failures = 0;
        int ticks = 0;
        while (!cancel.get()) {
            if (!engine.isAlive() || !TProxyService.TProxyIsRunning()) {
                throw new IOException("مسیر VPN متوقف شد. دوباره تلاش کن.");
            }
            if (++ticks == 30) {
                ticks = 0;
                if (SocksProbe.internet(engine.proxyPort)) {
                    if (failures != 0) publish(cancel, Phase.CONNECTED, "متصل است");
                    failures = 0;
                } else if (++failures == 3) {
                    throw new IOException("سه بررسی پیاپی پاسخی از مسیر VPN نگرفت.");
                } else {
                    publish(cancel, Phase.CHECKING, "در حال بررسی بازیابی مسیر");
                }
            }
            SystemClock.sleep(1000);
        }
    }

    static String tunConfig(int port) {
        return String.format(java.util.Locale.ROOT, """
            tunnel:
              mtu: 1400
              ipv4: 198.18.0.1
            socks5:
              address: 127.0.0.1
              port: %d
            mapdns:
              address: 198.18.0.2
              port: 53
              network: 198.19.0.0
              netmask: 255.255.0.0
              cache-size: 10000
            misc:
              connect-timeout: 10000
              log-level: error
            """, port);
    }

    private void publish(AtomicBoolean cancel, Phase phase, String message) {
        ui.post(() -> {
            if (stop != cancel || cancel.get()) return;
            State next = new State(phase, message);
            if (next.equals(current)) return;
            current = next;
            if (Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(message));
            }
        });
    }

    @SuppressWarnings("deprecation")
    private Notification notification(String message) {
        int immutable = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        var open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), immutable);
        var disconnect = PendingIntent.getService(this, 2, new Intent(this, TunnelService.class).setAction(STOP), immutable);
        var builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("LIGH7NING").setContentText(message).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "قطع اتصال", disconnect).build()).build();
    }

    private void requestStop() {
        if (stop == null) {
            stopSelf();
        } else {
            stop.set(true);
            current = new State(Phase.STOPPING, "در حال قطع اتصال");
        }
    }

    @Override public void onRevoke() { ui.post(this::requestStop); }
    @Override public void onDestroy() {
        if (stop != null) stop.set(true);
        stop = null;
        current = current.phase() == Phase.FAILED ? current : new State(Phase.OFF, "قطع است");
        super.onDestroy();
    }
}
