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
        assertEquals(Arrays.asList("--bind", "127.0.0.1:19080", "--peer", "192.0.2.42:8443",
            "--protocol", "masque", "--scan", "balanced", "--ip", "v4", "--quick-reconnect",
            "--log-level", "info", "--h2", "--psiphon", "--psiphon-bind", "127.0.0.1:19081",
            "--psiphon-mode", "auto", "--psiphon-region", "US"), profile.arguments(19080, 19081, 19082, false));
        assertEquals(Arrays.asList("--register", "masque", "--log-level", "info"),
            profile.registrationArguments(false, false, 0));
        assertEquals(Arrays.asList("--register", "masque", "--log-level", "info", "--psiphon-reverse",
            "--psiphon-bind", "127.0.0.1:19083", "--psiphon-mode", "auto"),
            profile.registrationArguments(false, true, 19083));
    }

    @Test public void refusesUnsupportedAndConflictingOptions() {
        for (String suffix : Arrays.asList("protocol=wg&psiphon=reverse", "transport=h3&psiphon=reverse",
                "protocol=wg&transport=h2", "transport=h2&transport=h3", "region=US", "unknown=1",
                "tor=chain&psiphon=chain", "api_address=--protocol", "protocol=mim&inner=192.0.2.42:443")) {
            assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42:8443?" + suffix));
        }
    }

    @Test public void checksSchemeAndPortAndAllowsAutomaticGateway() {
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("vless://example.org:443"));
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42"));
        assertThrows(IllegalArgumentException.class, () -> AetherProfile.parse("aether://192.0.2.42:70000"));
        assertFalse(AetherProfile.parse("aether://?protocol=masque").arguments(10, 11, 12, false).contains("--peer"));
    }

    @Test public void usesVersionSpecificRegistrationFlagsAndKeyFiles() {
        var profile = AetherProfile.parse("aether://?protocol=gool&outer=192.0.2.42:443"
            + "&inner=192.0.2.43:443&api_address=api.cloudflareclient.com");
        assertTrue(profile.arguments(10, 11, 12, false).contains("--wiw-inner"));
        assertEquals("gool-classic", profile.registrationArguments(false, false, 0).get(1));
        assertEquals("gool", profile.registrationArguments(true, false, 0).get(1));
        assertTrue(profile.registrationArguments(true, false, 0).contains("--enroll-address"));
        assertTrue(profile.registrationArguments(false, false, 0).contains("--api-address"));
        assertEquals(Arrays.asList("wireguard.toml", "wireguard-secondary.toml"), profile.identityFiles(false));
        var modern = AetherProfile.parse("aether://?protocol=wg-over-masque");
        assertEquals("masque", modern.registrationArguments(true, false, 0).get(1));
        assertEquals("gool", modern.registrationArguments(false, false, 0).get(1));
    }

    @Test public void letsStandaloneCarrierStartWithoutWarpIdentity() {
        var tor = AetherProfile.parse("aether://?tor=only");
        assertTrue(tor.identityFiles(false).isEmpty());
        assertEquals(Arrays.asList("--bind", "127.0.0.1:10", "--tor-only"), tor.arguments(10, 11, 12, false));
    }
}
