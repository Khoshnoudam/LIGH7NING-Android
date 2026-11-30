package com.ligh7ning.vpn;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Arrays;
import java.util.Collections;

record AetherProfile(String name, String endpoint, String protocol, String scan,
                     String transport, Carrier psiphon, String mode, String region,
                     Carrier tor, String inner, String ip, String apiAddress) {
    enum Carrier { OFF, CHAIN, REVERSE, ONLY }

    private static final List<String> KEYS = Arrays.asList(
        "protocol", "scan", "ip", "transport", "psiphon", "psiphon_mode", "region",
        "tor", "outer", "inner", "api_address"
    );

    static AetherProfile parse(String input) {
        if (input == null || input.length() > 4096) throw invalid("لینک کانفیگ نامعتبر است.");
        URI uri;
        try {
            uri = URI.create(input.trim());
        } catch (IllegalArgumentException exception) {
            throw invalid("ساختار لینک کانفیگ نامعتبر است.");
        }
        if (!"aether".equalsIgnoreCase(uri.getScheme())) {
            throw invalid("این نسخه از لینک aether:// پشتیبانی می‌کند.");
        }
        if (uri.getRawPath() != null && !uri.getRawPath().isEmpty()) {
            throw invalid("آدرس کانفیگ نامعتبر است.");
        }
        Map<String, String> options = new LinkedHashMap<>();
        if (uri.getRawQuery() != null) {
            for (String field : uri.getRawQuery().split("&", -1)) {
                int separator = field.indexOf('=');
                if (separator < 1) throw invalid("یکی از گزینه‌های کانفیگ نامعتبر است.");
                String key = decode(field.substring(0, separator));
                if (!KEYS.contains(key)) throw invalid("یکی از گزینه‌های کانفیگ هنوز پشتیبانی نمی‌شود.");
                if (options.putIfAbsent(key, decode(field.substring(separator + 1))) != null) {
                    throw invalid("یکی از گزینه‌های کانفیگ تکراری است.");
                }
            }
        }
        String ip = option(options, "ip", "v4", Arrays.asList("v4", "v6", "both"));
        String protocol = option(options, "protocol", "masque",
            Arrays.asList("masque", "wg", "mim", "gool", "wg-over-masque"));
        String scan = option(options, "scan", "balanced", Arrays.asList("turbo", "balanced", "thorough", "verified", "ironclad"));
        String transport = option(options, "transport", "h3", Arrays.asList("h2", "h3"));
        boolean usesMasque = !protocol.equals("wg") && !protocol.equals("gool");
        if (!usesMasque && options.containsKey("transport")) {
            throw invalid("انتخاب HTTP/2 یا HTTP/3 فقط برای MASQUE معتبر است.");
        }
        Carrier psiphon = carrier(options, "psiphon");
        Carrier tor = carrier(options, "tor");
        if ((psiphon == Carrier.ONLY && tor != Carrier.OFF) ||
                (tor == Carrier.ONLY && psiphon != Carrier.OFF) ||
                (psiphon != Carrier.OFF && psiphon == tor)) {
            throw invalid("ترکیب انتخاب‌شدهٔ Tor و Psiphon قابل استفاده نیست.");
        }
        if ((psiphon == Carrier.REVERSE || tor == Carrier.REVERSE) &&
                (!usesMasque || (options.containsKey("transport") && !transport.equals("h2")))) {
            throw invalid("حالت معکوس به یک تونل MASQUE با HTTP/2 نیاز دارد.");
        }
        String mode = option(options, "psiphon_mode", "auto", Arrays.asList("auto", "cdn", "direct"));
        String region = options.getOrDefault("region", "").toUpperCase(Locale.ROOT);
        if (!region.isEmpty() && !region.matches("[A-Z]{2}")) throw invalid("کد منطقه نامعتبر است.");
        if (psiphon == Carrier.OFF && (options.containsKey("psiphon_mode") || !region.isEmpty())) {
            throw invalid("برای تنظیم حالت یا منطقه، Psiphon باید فعال باشد.");
        }
        String endpoint = uri.getRawAuthority() == null ? "" : checkedAddress(uri.getRawAuthority(), false);
        String outer = optionalAddress(options, "outer", false);
        String inner = optionalAddress(options, "inner", false);
        if ((protocol.equals("masque") || protocol.equals("wg")) && (!outer.isEmpty() || !inner.isEmpty())) {
            throw invalid("آدرس‌های outer و inner فقط برای تونل دومرحله‌ای هستند.");
        }
        if (!outer.isEmpty()) {
            if (!endpoint.isEmpty() && !endpoint.equals(outer)) throw invalid("دو آدرس متفاوت برای درگاه اول داده شده است.");
            endpoint = outer;
        }
        if (!endpoint.isEmpty() && !inner.isEmpty() &&
                URI.create("aether://" + endpoint).getHost().equalsIgnoreCase(URI.create("aether://" + inner).getHost())) {
            throw invalid("آدرس دو درگاه باید متفاوت باشد.");
        }
        String api = optionalAddress(options, "api_address", true);
        String name = uri.getRawFragment() == null ? "Aether" : decode(uri.getRawFragment()).trim();
        if (name.length() > 80 || name.chars().anyMatch(Character::isISOControl)) {
            throw invalid("نام پروفایل نامعتبر است.");
        }
        return new AetherProfile(name.isEmpty() ? "Aether" : name, endpoint, protocol, scan, transport,
            psiphon, mode, region, tor, inner, ip, api);
    }

    private static Carrier carrier(Map<String, String> options, String key) {
        return Carrier.valueOf(option(options, key, "off", Arrays.asList("off", "chain", "reverse", "only"))
            .toUpperCase(Locale.ROOT));
    }

    private static String optionalAddress(Map<String, String> options, String key, boolean api) {
        String value = options.getOrDefault(key, "");
        return value.isEmpty() ? "" : checkedAddress(value, api);
    }

    private static String checkedAddress(String value, boolean api) {
        try {
            URI address = URI.create("aether://" + value);
            String host = address.getHost();
            int port = address.getPort();
            if (host == null || !value.equals(address.getRawAuthority()) ||
                    address.getRawUserInfo() != null || value.endsWith(":") ||
                    !(port > 0 && port <= 65535 || api && port == -1)) throw new IllegalArgumentException();
            if (host.startsWith("[") && host.indexOf('%') == -1) return value;
            if (host.matches("[0-9]+(?:\\.[0-9]+){3}")) {
                for (String part : host.split("\\.")) {
                    if (part.length() > 3 || Integer.parseInt(part) > 255) throw new IllegalArgumentException();
                }
                return value;
            }
            if (api && host.matches("[A-Za-z0-9.-]+")) return value;
        } catch (IllegalArgumentException ignored) { }
        throw invalid(api ? "آدرس سرویس WARP نامعتبر است." : "آدرس IP و درگاه کانفیگ را بررسی کن.");
    }

    boolean canRegisterThroughCarrier() {
        return psiphon != Carrier.OFF || tor != Carrier.OFF;
    }

    String registrationCarrier() {
        if (psiphon == Carrier.REVERSE || (psiphon == Carrier.CHAIN && tor != Carrier.REVERSE)) return "Psiphon";
        return "Tor";
    }

    List<String> identityFiles(boolean legacy) {
        if (psiphon == Carrier.ONLY || tor == Carrier.ONLY) return Collections.emptyList();
        return switch (protocol) {
            case "wg" -> Collections.singletonList("wireguard.toml");
            case "gool" -> Arrays.asList("wireguard.toml", "wireguard-secondary.toml");
            case "mim" -> Arrays.asList("masque.toml", "masque-secondary.toml");
            case "wg-over-masque" -> legacy ? Collections.singletonList("masque.toml")
                : Arrays.asList("masque.toml", "masque-gool.toml");
            default -> Collections.singletonList("masque.toml");
        };
    }

    List<String> registrationArguments(boolean legacy, boolean throughCarrier, int proxyPort) {
        String kind = switch (protocol) {
            case "gool" -> legacy ? "gool" : "gool-classic";
            case "wg-over-masque" -> legacy ? "masque" : "gool";
            default -> protocol;
        };
        List<String> args = new ArrayList<>(Arrays.asList("--register", kind, "--log-level", "info"));
        addApiAddress(args, legacy);
        if (throughCarrier) {
            if (registrationCarrier().equals("Psiphon")) {
                args.addAll(Arrays.asList("--psiphon-reverse", "--psiphon-bind", loopback(proxyPort),
                    "--psiphon-mode", mode));
            } else {
                args.addAll(Arrays.asList("--tor-reverse", "--tor-bind", loopback(proxyPort)));
            }
        }
        return args;
    }

    List<String> arguments(int mainPort, int psiphonPort, int torPort, boolean legacy) {
        List<String> args = new ArrayList<>(Arrays.asList("--bind", loopback(mainPort)));
        if (psiphon != Carrier.ONLY && tor != Carrier.ONLY) {
            if (!endpoint.isEmpty() && (protocol.equals("masque") || protocol.equals("wg") ||
                    protocol.equals("wg-over-masque"))) args.addAll(Arrays.asList("--peer", endpoint));
            args.addAll(Arrays.asList("--protocol", protocol.equals("wg-over-masque") ? "gool" : protocol,
                "--scan", scan, "--ip", ip, "--quick-reconnect", "--log-level", "info"));
            addApiAddress(args, legacy);
            switch (protocol) {
                case "mim" -> addHops(args, "mim");
                case "gool" -> {
                    args.add("--gool-classic");
                    addHops(args, "wiw");
                }
                case "wg-over-masque" -> {
                    if (!inner.isEmpty()) args.addAll(Arrays.asList("--gool-peer", inner));
                }
                default -> { }
            }
            if (!protocol.equals("wg") && !protocol.equals("gool")) {
                args.add(psiphon == Carrier.REVERSE || tor == Carrier.REVERSE ? "--h2" : "--" + transport);
            }
        }
        if (psiphon != Carrier.OFF) {
            addCarrier(args, "psiphon", psiphon, psiphonPort);
            args.addAll(Arrays.asList("--psiphon-mode", mode));
            if (!region.isEmpty()) args.addAll(Arrays.asList("--psiphon-region", region));
        }
        if (tor != Carrier.OFF) addCarrier(args, "tor", tor, torPort);
        return args;
    }

    private static String loopback(int port) { return "127.0.0.1:" + port; }

    private void addApiAddress(List<String> args, boolean legacy) {
        if (!apiAddress.isEmpty()) args.addAll(Arrays.asList(legacy ? "--enroll-address" : "--api-address", apiAddress));
    }

    private void addHops(List<String> args, String flag) {
        if (!endpoint.isEmpty()) args.addAll(Arrays.asList("--" + flag + "-outer", endpoint));
        if (!inner.isEmpty()) args.addAll(Arrays.asList("--" + flag + "-inner", inner));
    }

    private static void addCarrier(List<String> args, String name, Carrier carrier, int port) {
        String suffix = switch (carrier) {
            case REVERSE -> "-reverse";
            case ONLY -> "-only";
            default -> "";
        };
        args.add("--" + name + suffix);
        if (carrier != Carrier.ONLY) args.addAll(Arrays.asList("--" + name + "-bind", loopback(port)));
    }

    private static String option(Map<String, String> fields, String key, String fallback, List<String> allowed) {
        String value = fields.getOrDefault(key, fallback);
        if (!allowed.contains(value)) throw invalid("مقدار گزینهٔ " + key + " پشتیبانی نمی‌شود.");
        return value;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
        } catch (Exception exception) {
            throw invalid("کدگذاری لینک نامعتبر است.");
        }
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }
}
