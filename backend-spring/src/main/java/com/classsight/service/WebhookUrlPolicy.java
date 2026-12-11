package com.classsight.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class WebhookUrlPolicy {
    private final boolean production;
    private final Set<String> developmentAllowList;

    public WebhookUrlPolicy(
            @Value("${spring.profiles.active:}") String activeProfiles,
            @Value("${app.webhooks.dev-allowlist:localhost,127.0.0.1,::1}") String allowList) {
        this.production = Arrays.stream(activeProfiles.split(","))
                .anyMatch(profile -> "prod".equalsIgnoreCase(profile.trim()));
        this.developmentAllowList = Arrays.stream(allowList.split(","))
                .map(String::trim).map(value -> value.toLowerCase(Locale.ROOT))
                .filter(value -> !value.isBlank()).collect(Collectors.toUnmodifiableSet());
    }

    public void validate(String value) {
        final URI uri;
        try {
            uri = URI.create(value == null ? "" : value.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Webhook URL is invalid");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();
        if (!(scheme.equals("https") || scheme.equals("http")) || host == null || host.isBlank()
                || uri.getUserInfo() != null || uri.getFragment() != null
                || uri.getPort() < -1 || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Webhook URL must be an HTTP(S) URL without credentials or fragment");
        }

        String normalizedHost = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        normalizedHost = normalizedHost.toLowerCase(Locale.ROOT);
        if (!production && !developmentAllowList.contains(normalizedHost)) {
            throw new IllegalArgumentException("Webhook host is not on the development allow-list");
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(normalizedHost);
            if (addresses.length == 0) throw new IllegalArgumentException("Webhook host did not resolve");
            if (production && Arrays.stream(addresses).anyMatch(address -> !isPublicAddress(address))) {
                throw new IllegalArgumentException("Webhook host resolves to a non-public address");
            }
        } catch (java.net.UnknownHostException ex) {
            throw new IllegalArgumentException("Webhook host did not resolve");
        }
    }

    static boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet6Address) {
            boolean mappedV4 = bytes.length == 16;
            for (int i = 0; i < 10 && mappedV4; i++) mappedV4 = bytes[i] == 0;
            if (mappedV4 && bytes[10] == (byte) 0xff && bytes[11] == (byte) 0xff) {
                return isPublicIpv4(Arrays.copyOfRange(bytes, 12, 16));
            }
            if (bytes.length != 16 || (bytes[0] & 0xe0) != 0x20) return false;
            return !(bytes[0] == 0x20 && bytes[1] == 0x01
                    && bytes[2] == 0x0d && bytes[3] == (byte) 0xb8);
        }
        return isPublicIpv4(bytes);
    }

    private static boolean isPublicIpv4(byte[] bytes) {
        if (bytes.length != 4) return false;
        int a = bytes[0] & 0xff;
        int b = bytes[1] & 0xff;
        return a != 0 && a != 10 && a != 127 && a < 224
                && !(a == 100 && b >= 64 && b <= 127)
                && !(a == 169 && b == 254)
                && !(a == 172 && b >= 16 && b <= 31)
                && !(a == 192 && (b == 0 || b == 168))
                && !(a == 198 && (b == 18 || b == 19 || b == 51))
                && !(a == 203 && b == 0);
    }
}
