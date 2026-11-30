package com.ligh7ning.vpn;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AetherNetworkInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        var result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        var profile = AetherProfile.parse("aether://?protocol=masque&transport=h2&psiphon=chain");
        try (var engine = AetherEngine.start(getTargetContext(), profile, new AtomicBoolean(),
                message -> result.putString("stage", message))) {
            long deadline = SystemClock.elapsedRealtime() + 90_000;
            while (engine.isAlive() && SystemClock.elapsedRealtime() < deadline) {
                if (engine.canProbe(profile) && SocksProbe.internet(engine.proxyPort)) {
                    code = Activity.RESULT_OK;
                    break;
                }
                SystemClock.sleep(500);
            }
            result.putString("stage", engine.stage());
        } catch (Exception failure) {
            String message = failure.getMessage();
            if (message != null && message.chars().anyMatch(c -> c >= 0x0600 && c <= 0x06ff)) {
                result.putString("stage", message);
            }
        }
        result.putString("live_check", code == Activity.RESULT_OK ? "validated" : "unverified");
        finish(code, result);
    }
}
