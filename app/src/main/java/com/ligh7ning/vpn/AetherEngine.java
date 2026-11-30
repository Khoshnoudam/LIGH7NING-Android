package com.ligh7ning.vpn;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class AetherEngine implements AutoCloseable {
    private final Process process;
    private final File groupFile;
    private volatile boolean psiphonReady;
    private volatile String stage = "در حال راه‌اندازی موتور Aether";
    final int proxyPort;

    static AetherEngine start(Context context, AetherProfile profile) throws IOException {
        File home = new File(context.getFilesDir(), "aether");
        if (!home.isDirectory() && !home.mkdirs()) throw new IOException("Engine directory");
        File libraries = new File(context.getApplicationInfo().nativeLibraryDir);
        File aether = new File(libraries, "libaether.so");
        File psiphon = new File(libraries, "libpsiphon.so");
        if (!aether.canExecute() || (profile.psiphon() && !psiphon.canExecute())) {
            throw new IOException("کتابخانهٔ اجرایی این دستگاه قابل اجرا نیست.");
        }
        File group = File.createTempFile("engine-group-", ".pid", context.getCacheDir());
        try {
            return launch(context, profile, home, group, aether, psiphon);
        } catch (IOException | RuntimeException error) {
            group.delete();
            throw error;
        }
    }

    private static AetherEngine launch(Context context, AetherProfile profile, File home, File group,
                                      File aether, File psiphon) throws IOException {
        int carrierPort;
        int exitPort;
        try (ServerSocket carrier = listen(); ServerSocket exit = listen()) {
            carrierPort = carrier.getLocalPort();
            exitPort = exit.getLocalPort();
        }
        // A private process group lets Stop tear down the engine and its child together.
        var command = new ArrayList<>(Arrays.asList("/system/bin/toybox", "setsid", "/system/bin/sh", "-c",
            "printf '%s\\n' \"$$\" > \"$1\"; shift; exec \"$@\"", "ligh7ning", group.getAbsolutePath(),
            aether.getAbsolutePath()));
        command.addAll(profile.arguments(carrierPort, exitPort));
        var builder = new ProcessBuilder(command).directory(home).redirectErrorStream(true);
        var env = builder.environment();
        env.put("HOME", home.getAbsolutePath());
        env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
        env.put("AETHER_CONFIG", new File(home, "settings.toml").getAbsolutePath());
        env.put("AETHER_MASQUE_CONFIG", new File(home, "masque.toml").getAbsolutePath());
        env.put("AETHER_WG_CONFIG", new File(home, "wireguard.toml").getAbsolutePath());
        if (profile.psiphon()) {
            File entries = new File(home, "psiphon-servers.txt");
            try (var input = context.getAssets().open("psiphon-servers.txt")) {
                Files.copy(input, entries.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            File state = new File(home, "psiphon");
            if (!state.isDirectory() && !state.mkdirs()) throw new IOException("Psiphon directory");
            env.put("AETHER_PSIPHON_BIN", psiphon.getAbsolutePath());
            env.put("AETHER_PSIPHON_DIR", state.getAbsolutePath());
            env.put("AETHER_PSIPHON_SERVER_ENTRIES", entries.getAbsolutePath());
            env.put("SSL_CERT_DIR", "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts");
        }
        return new AetherEngine(builder.start(), group, profile.psiphon() ? exitPort : carrierPort);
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
                if (lower.contains("psiphon is ready")) psiphonReady = true;
                else if (lower.contains("starting psiphon")) stage = "در انتظار آماده شدن Psiphon";
                else if (lower.contains("register") || lower.contains("identity")) stage = "در حال آماده‌سازی هویت WARP";
                else if (lower.contains("handshake")) stage = "در حال مذاکره با درگاه Aether";
                else if (lower.contains("certificate")) stage = "خطا یا تأخیر در بررسی گواهی اتصال";
            }
        } catch (IOException ignored) {
            // The process may already have closed its output.
        }
    }

    boolean isAlive() { return process.isAlive(); }
    boolean canProbe(boolean needsPsiphon) { return !needsPsiphon || psiphonReady; }
    String stage() { return stage; }

    @Override public void close() {
        Integer group = null;
        try {
            group = Integer.valueOf(new String(Files.readAllBytes(groupFile.toPath()), StandardCharsets.US_ASCII).trim());
            if (group > 1) Os.kill(-group, OsConstants.SIGTERM);
        } catch (IOException | NumberFormatException | ErrnoException ignored) {
            process.destroy();
        }
        try {
            if (!process.waitFor(1200, TimeUnit.MILLISECONDS)) process.destroyForcibly();
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        } finally {
            if (group != null && group > 1) {
                try { Os.kill(-group, OsConstants.SIGKILL); } catch (ErrnoException ignored) { }
            }
            groupFile.delete();
        }
    }
}
