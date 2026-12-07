package com.termux.app.terminal;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the per-file meter printed by OpenSSH scp to its interactive terminal. */
final class ScpProgress {
    private static final Pattern METER = Pattern.compile(
        "(?:^| +)([0-9]{1,3})% +[0-9]+(?:[KMGT]B)? +[0-9]+[.,][0-9][KMGT]B/s",
        Pattern.MULTILINE);

    private ScpProgress() {}

    static int readPercent(String text) {
        Matcher meter = METER.matcher(text);
        int percent = -1;
        while (meter.find()) {
            int value = Integer.parseInt(meter.group(1));
            if (value <= 100) percent = value;
        }
        return percent;
    }
}
