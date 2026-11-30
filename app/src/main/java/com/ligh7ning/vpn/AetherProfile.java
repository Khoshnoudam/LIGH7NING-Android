package com.ligh7ning.vpn;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Arrays;

record AetherProfile(String name, String endpoint, String protocol, String scan,
                     String transport, boolean psiphon, String mode, String region) {
    private static final List<String> KEYS = Arrays.asList(
        "protocol", "scan", "ip", "transport", "psiphon", "psiphon_mode", "region"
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
        String host = uri.getHost();
        if (host == null || !host.matches("[0-9]+(?:\\.[0-9]+){3}") ||
                uri.getPort() < 1 || uri.getPort() > 65535 || uri.getUserInfo() != null ||
                (uri.getRawPath() != null && !uri.getRawPath().isEmpty())) {
            throw invalid("آدرس IPv4 و درگاه کانفیگ را بررسی کن.");
        }
        for (String part : host.split("\\.")) {
            if (part.length() > 3 || Integer.parseInt(part) > 255) {
                throw invalid("آدرس IPv4 نامعتبر است.");
            }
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
        option(options, "ip", "v4", Arrays.asList("v4"));
        String protocol = option(options, "protocol", "masque", Arrays.asList("masque", "wg"));
        String scan = option(options, "scan", "balanced", Arrays.asList("turbo", "balanced", "thorough", "verified", "ironclad"));
        String transport = option(options, "transport", "h3", Arrays.asList("h2", "h3"));
        if (protocol.equals("wg") && options.containsKey("transport")) {
            throw invalid("انتخاب HTTP/2 یا HTTP/3 فقط برای MASQUE معتبر است.");
        }
        boolean psiphon = option(options, "psiphon", "off", Arrays.asList("off", "chain")).equals("chain");
        String mode = option(options, "psiphon_mode", "auto", Arrays.asList("auto", "cdn", "direct"));
        String region = options.getOrDefault("region", "").toUpperCase(Locale.ROOT);
        if (!region.isEmpty() && !region.matches("[A-Z]{2}")) throw invalid("کد منطقه نامعتبر است.");
        if (!psiphon && (options.containsKey("psiphon_mode") || !region.isEmpty())) {
            throw invalid("حالت و منطقهٔ Psiphon فقط با psiphon=chain قابل استفاده‌اند.");
        }
        String name = uri.getRawFragment() == null ? "Aether" : decode(uri.getRawFragment()).trim();
        if (name.length() > 80 || name.chars().anyMatch(Character::isISOControl)) {
            throw invalid("نام پروفایل نامعتبر است.");
        }
        return new AetherProfile(name.isEmpty() ? "Aether" : name, host + ":" + uri.getPort(),
                                 protocol, scan, transport, psiphon, mode, region);
    }

    List<String> arguments(int carrierPort, int exitPort) {
        List<String> args = new ArrayList<>(Arrays.asList("run", "--bind", "127.0.0.1:" + carrierPort,
            "--peer", endpoint, "--protocol", protocol, "--scan", scan, "--ip", "v4",
            "--quick-reconnect", "--log-level", "info"));
        if (protocol.equals("masque")) args.add("--" + transport);
        if (psiphon) {
            args.addAll(Arrays.asList("--psiphon", "--psiphon-bind", "127.0.0.1:" + exitPort, "--psiphon-mode", mode));
            if (!region.isEmpty()) args.addAll(Arrays.asList("--psiphon-region", region));
        }
        return args;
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
