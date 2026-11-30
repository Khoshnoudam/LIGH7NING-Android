package com.ligh7ning.vpn;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

final class AetherEngine implements AutoCloseable {
    private final Process process;
    private final File groupFile;
    private volatile boolean psiphonReady;
    private volatile boolean torReady;
    private volatile String stage = "در حال راه‌اندازی موتور Aether";
    final int proxyPort;

    static AetherEngine start(Context context, AetherProfile profile, AtomicBoolean cancel,
                              Consumer<String> status) throws IOException {
        boolean legacy = Build.VERSION.SDK_INT < 29;
        if (legacy && profile.protocol().equals("wg-over-masque") &&
                (profile.psiphon() == AetherProfile.Carrier.REVERSE || profile.tor() == AetherProfile.Carrier.REVERSE)) {
            throw new IOException("این ترکیب WireGuard روی MASQUE به اندروید ۱۰ یا بالاتر نیاز دارد.");
        }
        File home = new File(context.getFilesDir(), legacy ? "aether-legacy" : "aether");
        if (!home.isDirectory() && !home.mkdirs()) throw new IOException("Engine directory");
        File libraries = new File(context.getApplicationInfo().nativeLibraryDir);
        File aether = new File(libraries, legacy ? "libaether_legacy.so" : "libaether.so");
        File psiphon = new File(libraries, legacy ? "libpsiphon_legacy.so" : "libpsiphon.so");
        File tor = new File(libraries, legacy ? "liblyrebird_legacy.so" : "liblyrebird.so");
        if (!aether.canExecute() || (profile.psiphon() != AetherProfile.Carrier.OFF && !psiphon.canExecute()) ||
                (profile.tor() != AetherProfile.Carrier.OFF && !tor.canExecute())) {
            throw new IOException("کتابخانهٔ اجرایی این دستگاه قابل اجرا نیست.");
        }
        if (profile.psiphon() != AetherProfile.Carrier.OFF) preparePsiphon(context, home);
        if (!ensureIdentity(context, profile, home, aether, psiphon, tor, legacy, cancel, status)) return null;
        status.accept("در حال اتصال به درگاه کانفیگ");
        int mainPort;
        int psiphonPort;
        int bridgePort;
        try (ServerSocket main = listen(); ServerSocket carrier = listen(); ServerSocket torPort = listen()) {
            mainPort = main.getLocalPort();
            psiphonPort = carrier.getLocalPort();
            bridgePort = torPort.getLocalPort();
        }
        int proxyPort = profile.psiphon() == AetherProfile.Carrier.CHAIN ? psiphonPort
            : profile.tor() == AetherProfile.Carrier.CHAIN ? bridgePort : mainPort;
        return launch(context, home, aether, psiphon, tor,
            profile.arguments(mainPort, psiphonPort, bridgePort, legacy), proxyPort);
    }

    private static boolean ensureIdentity(Context context, AetherProfile profile, File home, File aether,
                                          File psiphon, File tor, boolean legacy,
                                          AtomicBoolean cancel, Consumer<String> status) throws IOException {
        if (hasIdentity(home, profile, legacy)) return !cancel.get();
        boolean reverse = profile.psiphon() == AetherProfile.Carrier.REVERSE ||
            profile.tor() == AetherProfile.Carrier.REVERSE;
        if (!reverse && !cancel.get()) {
            status.accept("در حال ثبت هویت WARP");
            var args = profile.registrationArguments(legacy, false, 0);
            long timeout = profile.canRegisterThroughCarrier() ? 20_000 : 90_000;
            if (register(context, home, aether, psiphon, tor, args, timeout, cancel)
                    && hasIdentity(home, profile, legacy)) return !cancel.get();
        }
        if (cancel.get()) return false;
        if (profile.canRegisterThroughCarrier()) {
            String carrier = profile.registrationCarrier();
            status.accept("در حال ثبت هویت WARP از مسیر " + carrier);
            int registrationPort;
            try (ServerSocket port = listen()) {
                registrationPort = port.getLocalPort();
            }
            var args = profile.registrationArguments(legacy, true, registrationPort);
            long timeout = carrier.equals("Tor") ? 270_000 : 150_000;
            if (register(context, home, aether, psiphon, tor, args, timeout, cancel)
                    && hasIdentity(home, profile, legacy)) return !cancel.get();
            if (cancel.get()) return false;
            throw new IOException("ثبت هویت WARP از مسیر " + carrier + " کامل نشد.");
        }
        throw new IOException("ارتباط با سرویس ثبت هویت WARP برقرار نشد.");
    }

    private static boolean hasIdentity(File home, AetherProfile profile, boolean legacy) {
        for (String name : profile.identityFiles(legacy)) {
            File identity = new File(home, name);
            if (!identity.isFile() || identity.length() == 0) return false;
        }
        return true;
    }

    private static boolean register(Context context, File home, File aether, File psiphon, File tor,
                                    List<String> args, long timeout, AtomicBoolean cancel) throws IOException {
        try (AetherEngine attempt = launch(context, home, aether, psiphon, tor, args, 0)) {
            long deadline = SystemClock.elapsedRealtime() + timeout;
            while (!cancel.get() && SystemClock.elapsedRealtime() < deadline) {
                if (!attempt.isAlive()) return attempt.process.exitValue() == 0;
                SystemClock.sleep(100);
            }
            return false;
        }
    }

    private static AetherEngine launch(Context context, File home, File aether, File psiphon, File tor,
                                      List<String> args, int proxyPort) throws IOException {
        File group = File.createTempFile("engine-group-", ".pid", context.getCacheDir());
        try {
            return launchInGroup(context, home, group, aether, psiphon, tor, args, proxyPort);
        } catch (IOException | RuntimeException error) {
            group.delete();
            throw error;
        }
    }

    private static AetherEngine launchInGroup(Context context, File home, File group, File aether,
                                             File psiphon, File tor, List<String> args, int proxyPort)
            throws IOException {
        // Keep the native engine and its helpers in one process group so Stop can close them together.
        var command = new ArrayList<>(Arrays.asList("/system/bin/toybox", "setsid", "/system/bin/sh", "-c",
            "printf '%s\\n' \"$$\" > \"$1\"; shift; exec \"$@\"", "ligh7ning", group.getAbsolutePath(),
            aether.getAbsolutePath()));
        command.addAll(args);
        var builder = new ProcessBuilder(command).directory(home).redirectErrorStream(true);
        var env = builder.environment();
        env.put("HOME", home.getAbsolutePath());
        env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
        env.put("AETHER_CONFIG", new File(home, "settings.toml").getAbsolutePath());
        env.put("AETHER_MASQUE_CONFIG", new File(home, "masque.toml").getAbsolutePath());
        env.put("AETHER_WG_CONFIG", new File(home, "wireguard.toml").getAbsolutePath());
        env.put("AETHER_PSIPHON_BIN", psiphon.getAbsolutePath());
        env.put("AETHER_PSIPHON_DIR", new File(home, "psiphon").getAbsolutePath());
        env.put("AETHER_PSIPHON_SERVER_ENTRIES", new File(home, "psiphon-servers.txt").getAbsolutePath());
        env.put("AETHER_PSIPHON_CONFIG", new File(home, "psiphon-dns.json").getAbsolutePath());
        if (proxyPort == 0) env.put("AETHER_PSIPHON_READY_SECS", "90");
        env.put("AETHER_TOR_DIR", new File(home, "tor").getAbsolutePath());
        String transport = tor.getAbsolutePath();
        env.put("AETHER_TOR_PT", "obfs4=" + transport + ";obfs4proxy=" + transport + ";snowflake=" + transport
            + ";conjure=" + transport + ";meek=" + transport + ";webtunnel=" + transport);
        env.put("SSL_CERT_DIR", "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts");
        return new AetherEngine(builder.start(), group, proxyPort);
    }

    private static void preparePsiphon(Context context, File home) throws IOException {
        File entries = new File(home, "psiphon-servers.txt");
        try (var input = context.getAssets().open("psiphon-servers.txt");
             var output = new FileOutputStream(entries)) {
            byte[] buffer = new byte[8192];
            for (int size; (size = input.read(buffer)) != -1;) output.write(buffer, 0, size);
        }
        try (var output = new FileOutputStream(new File(home, "psiphon-dns.json"))) {
            output.write("{\"DNSResolverAlternateServers\":[\"1.1.1.1\",\"1.0.0.1\",\"8.8.8.8\",\"8.8.4.4\"]}"
                .getBytes(StandardCharsets.UTF_8));
        }
    }

    private AetherEngine(Process process, File groupFile, int proxyPort) {
        this.process = process;
        this.groupFile = groupFile;
        this.proxyPort = proxyPort;
        Thread reader = new Thread(this::drain, "aether-output");
        reader.setDaemon(true);
        reader.start();
    }

    private static ServerSocket listen() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.bind(new InetSocketAddress("127.0.0.1", 0));
        return socket;
    }

    private void drain() {
        try (var output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) {
                String lower = line.toLowerCase(Locale.ROOT);
                if (lower.contains("unknown option")) {
                    stage = "موتور Aether یکی از گزینه‌های اتصال را نپذیرفت.";
                } else if (lower.contains("registration:") && lower.contains("error:")) {
                    stage = "ارتباط با سرویس ثبت هویت WARP برقرار نشد.";
                } else if (lower.contains("psiphon is ready")) psiphonReady = true;
                else if (lower.contains("tor is ready")) torReady = true;
                else if (lower.contains("starting psiphon")) stage = "در انتظار آماده شدن Psiphon";
                else if (lower.contains("starting tor")) stage = "در انتظار آماده شدن Tor";
                else if (lower.contains("register") || lower.contains("registration") || lower.contains("identity")) {
                    stage = "در حال آماده‌سازی هویت WARP";
                }
                else if (lower.contains("handshake")) stage = "در حال مذاکره با درگاه Aether";
                else if (lower.contains("certificate")) stage = "خطا یا تأخیر در بررسی گواهی اتصال";
            }
        } catch (IOException ignored) {
            // The process may already have closed its output.
        }
    }

    boolean isAlive() {
        try {
            process.exitValue();
            return false;
        } catch (IllegalThreadStateException running) {
            return true;
        }
    }
    boolean canProbe(AetherProfile profile) {
        return (profile.psiphon() == AetherProfile.Carrier.OFF || psiphonReady) &&
            (profile.tor() == AetherProfile.Carrier.OFF || torReady);
    }
    String stage() { return stage; }

    @Override public void close() {
        Integer group = null;
        try (var reader = new BufferedReader(new FileReader(groupFile))) {
            group = Integer.valueOf(reader.readLine());
            if (group > 1) Os.kill(-group, OsConstants.SIGTERM);
        } catch (IOException | NumberFormatException | ErrnoException ignored) {
            process.destroy();
        }
        long deadline = SystemClock.elapsedRealtime() + 1200;
        while (isAlive() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25);
        if (group != null && group > 1) {
            try { Os.kill(-group, OsConstants.SIGKILL); } catch (ErrnoException ignored) { }
        }
        if (isAlive()) {
            if (Build.VERSION.SDK_INT >= 26) process.destroyForcibly();
            else process.destroy();
        }
        groupFile.delete();
    }
}
