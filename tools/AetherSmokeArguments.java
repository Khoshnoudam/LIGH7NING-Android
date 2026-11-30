package com.ligh7ning.vpn;

final class AetherSmokeArguments {
    public static void main(String[] args) {
        AetherProfile.parse("aether://192.0.2.42:8443?protocol=masque&scan=balanced"
            + "&ip=v4&transport=h2&psiphon=chain&psiphon_mode=auto&region=US")
            .arguments(19080, 19081).forEach(System.out::println);
    }
}
