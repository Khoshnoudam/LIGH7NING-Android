package com.ligh7ning.vpn;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class AetherProfileTest {
    @Test public void importsMasqueWithChainedPsiphon() {
        var profile = AetherProfile.parse("aether://192.0.2.42:8443?protocol=masque&scan=balanced"
            + "&ip=v4&transport=h2&psiphon=chain&psiphon_mode=auto&region=US#USA%20-%20PC");
        assertEquals("USA - PC", profile.name());
        assertEquals("192.0.2.42:8443", profile.endpoint());
        assertEquals("US", profile.region());
        assertEquals(Arrays.asList("run", "--bind", "127.0.0.1:19080", "--peer", "192.0.2.42:8443",
            "--protocol", "masque", "--scan", "balanced", "--ip", "v4", "--quick-reconnect",
            "--log-level", "info", "--h2", "--psiphon", "--psiphon-bind", "127.0.0.1:19081",
            "--psiphon-mode", "auto", "--psiphon-region", "US"), profile.arguments(19080, 19081));
    }

    @Test public void refusesUnsupportedAndConflictingOptions() {
        for (String suffix : Arrays.asList("ip=v6", "psiphon=reverse", "protocol=wg&transport=h2",
                "transport=h2&transport=h3", "region=US", "unknown=1")) {
            assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42:8443?" + suffix));
        }
    }

    @Test public void rejectsNonAetherLinkAndMissingEndpoint() {
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("vless://example.org:443"));
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42"));
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42:70000"));
    }
}
