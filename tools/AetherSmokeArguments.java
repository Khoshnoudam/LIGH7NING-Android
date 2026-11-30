package com.ligh7ning.vpn;

final class AetherSmokeArguments {
    public static void main(String[] args) {
        var profile = AetherProfile.parse("aether://192.0.2.42:8443?protocol=masque&scan=balanced"
            + "&ip=v4&transport=h2&psiphon=chain&psiphon_mode=auto&region=US");
        boolean registration = "register".equals(args[0]);
        boolean legacy = Boolean.parseBoolean(args[1]);
        (registration ? profile.registrationArguments(legacy, true, 19081)
            : profile.arguments(19080, 19081, 19082, legacy)).forEach(System.out::println);
    }
}
