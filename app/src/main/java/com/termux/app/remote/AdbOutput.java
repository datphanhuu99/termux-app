package com.termux.app.remote;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Validation and parsing for the ADB CLI. No Android dependencies or network lookups. */
final class AdbOutput {
    enum State { CONNECTED, UNAUTHORIZED, OFFLINE, DISCONNECTED, UNAVAILABLE }

    private static final Pattern LABEL = Pattern.compile("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    private static final Pattern PAIRED = Pattern.compile(
        "(?m)^(?:Enter pairing code: ?)?Successfully paired to .+$");

    private AdbOutput() {}

    static String endpoint(String input) {
        String value = input.trim().toLowerCase(Locale.ROOT);
        int separator = value.lastIndexOf(':');
        if (separator <= 0) return null;
        String host = value.substring(0, separator);
        String port = value.substring(separator + 1);
        if (!port.matches("[0-9]{1,5}")) return null;
        int number = Integer.parseInt(port);
        if (number == 0 || number > 65535 || !validHost(host)) return null;
        return host + ":" + number;
    }

    private static boolean validHost(String host) {
        if (host.startsWith("[")) {
            // Restrict getByName to numeric IPv6 literals so validation never queries DNS.
            if (!host.matches("\\[[0-9a-f:.]+\\]") || host.indexOf(':') < 0) return false;
            try {
                InetAddress.getByName(host);
                return true;
            } catch (UnknownHostException e) {
                return false;
            }
        }
        String hostname = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        if (hostname.length() > 253) return false;
        String[] labels = hostname.split("\\.", -1);
        if (hostname.matches("[0-9.]+")) {
            if (labels.length != 4 || host.endsWith(".")) return false;
            for (String label : labels) {
                if (!label.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(label) > 255) return false;
            }
            return true;
        }
        for (String label : labels) {
            if (!LABEL.matcher(label).matches()) return false;
        }
        return true;
    }

    static Map<String, State> devices(String output) {
        Map<String, State> states = new LinkedHashMap<>();
        boolean listing = false;
        for (String line : output.split("\n")) {
            if (line.trim().equals("List of devices attached")) {
                listing = true;
                continue;
            }
            if (!listing || !line.contains("\t")) continue;
            String[] fields = line.split("\t", 2);
            String address = endpoint(fields[0]);
            if (address != null) states.put(address, state(fields[1].trim().split("\\s+", 2)[0]));
        }
        return states;
    }

    static State state(String output) {
        for (String line : output.split("\n")) {
            String value = line.trim();
            if (value.equals("device")) return State.CONNECTED;
            if (value.equals("unauthorized") || value.contains("device unauthorized")
                || value.contains("failed to authenticate")) return State.UNAUTHORIZED;
            if (value.equals("offline") || value.contains("device offline")) return State.OFFLINE;
        }
        return State.DISCONNECTED;
    }

    static boolean paired(String output) {
        return PAIRED.matcher(output).find();
    }
}
