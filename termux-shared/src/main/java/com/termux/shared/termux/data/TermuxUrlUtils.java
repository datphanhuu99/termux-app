package com.termux.shared.termux.data;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TermuxUrlUtils {

    public static Pattern URL_MATCH_REGEX;
    private static final String EXPLICIT_PATH = "(?:~?/|\\.{1,2}/)";
    private static final String PATH_CHAR = "[^\\s\\p{Cntrl}\"'<>|{}]";
    private static final Pattern FILE_PATH_REGEX = Pattern.compile(
        "(?<![\\p{L}\\p{N}_./~:%-])(?:\"(" + EXPLICIT_PATH + "[^\"\\r\\n]+)\"|'("
            + EXPLICIT_PATH + "[^'\\r\\n]+)'|(" + EXPLICIT_PATH + "(?!/)" + PATH_CHAR + "+|"
            + "[\\p{L}\\p{N}_-][\\p{L}\\p{N}_.-]*/" + PATH_CHAR + "+))");

    public static Pattern getUrlMatchRegex() {
        if (URL_MATCH_REGEX != null) return URL_MATCH_REGEX;

        StringBuilder regex_sb = new StringBuilder();

        regex_sb.append("(");                       // Begin first matching group.
        regex_sb.append("(?:");                     // Begin scheme group.
        regex_sb.append("dav|");                    // The DAV proto.
        regex_sb.append("dict|");                   // The DICT proto.
        regex_sb.append("dns|");                    // The DNS proto.
        regex_sb.append("file|");                   // File path.
        regex_sb.append("finger|");                 // The Finger proto.
        regex_sb.append("ftp(?:s?)|");              // The FTP proto.
        regex_sb.append("git|");                    // The Git proto.
        regex_sb.append("gemini|");                 // The Gemini proto.
        regex_sb.append("gopher|");                 // The Gopher proto.
        regex_sb.append("http(?:s?)|");             // The HTTP proto.
        regex_sb.append("imap(?:s?)|");             // The IMAP proto.
        regex_sb.append("irc(?:[6s]?)|");           // The IRC proto.
        regex_sb.append("ip[fn]s|");                // The IPFS proto.
        regex_sb.append("ldap(?:s?)|");             // The LDAP proto.
        regex_sb.append("pop3(?:s?)|");             // The POP3 proto.
        regex_sb.append("redis(?:s?)|");            // The Redis proto.
        regex_sb.append("rsync|");                  // The Rsync proto.
        regex_sb.append("rtsp(?:[su]?)|");          // The RTSP proto.
        regex_sb.append("sftp|");                   // The SFTP proto.
        regex_sb.append("smb(?:s?)|");              // The SAMBA proto.
        regex_sb.append("smtp(?:s?)|");             // The SMTP proto.
        regex_sb.append("svn(?:(?:\\+ssh)?)|");     // The Subversion proto.
        regex_sb.append("tcp|");                    // The TCP proto.
        regex_sb.append("telnet|");                 // The Telnet proto.
        regex_sb.append("tftp|");                   // The TFTP proto.
        regex_sb.append("udp|");                    // The UDP proto.
        regex_sb.append("vnc|");                    // The VNC proto.
        regex_sb.append("ws(?:s?)");                // The Websocket proto.
        regex_sb.append(")://");                    // End scheme group.
        regex_sb.append(")");                       // End first matching group.


        // Begin second matching group.
        regex_sb.append("(");

        // User name and/or password in format 'user:pass@'.
        regex_sb.append("(?:[a-z0-9._~!$&()*+,;=%-]+(?::[a-z0-9._~!$&()*+,;=:%-]*)?@)?");

        // Begin host group.
        regex_sb.append("(?:");

        // IP address (from http://www.regular-expressions.info/examples.html).
        regex_sb.append("(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)|");

        // Bracketed IPv6 address.
        regex_sb.append("\\[[0-9a-f:.]+(?:%[a-z0-9._~-]+)?\\]|");

        // Host name or domain.
        regex_sb.append("(?:(?:[a-z\\u00a1-\\uffff0-9]-*)*[a-z\\u00a1-\\uffff0-9]+)(?:(?:\\.(?:[a-z\\u00a1-\\uffff0-9]-*)*[a-z\\u00a1-\\uffff0-9]+)*(?:\\.(?:[a-z\\u00a1-\\uffff0-9]-*){1,}[a-z\\u00a1-\\uffff0-9]{1,}))?|");

        // A local file URI can start with a hidden or percent-encoded path component.
        regex_sb.append("/[a-zA-Z0-9%._~-]+");

        // End host group.
        regex_sb.append(")");

        // Port number.
        regex_sb.append("(?::\\d{1,5})?");

        // Resource path with optional query string.
        regex_sb.append("(?:[/?][a-zA-Z0-9:@%\\-._~!$&()*+,;=?/\\[\\]]*)?");

        // Fragment.
        regex_sb.append("(?:#[a-zA-Z0-9:@%\\-._~!$&()*+,;=?/\\[\\]]*)?");

        // End second matching group.
        regex_sb.append(")");

        URL_MATCH_REGEX = Pattern.compile(
            regex_sb.toString(),
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE | Pattern.DOTALL);

        return URL_MATCH_REGEX;
    }

    public static LinkedHashSet<CharSequence> extractUrls(String text) {
        LinkedHashSet<CharSequence> urlSet = new LinkedHashSet<>();
        for (int[] range : findUrls(text)) {
            urlSet.add(text.substring(range[0], range[1]));
        }
        return urlSet;
    }

    private static List<int[]> findUrls(String text) {
        List<int[]> urls = new ArrayList<>();
        Matcher matcher = getUrlMatchRegex().matcher(text);
        while (matcher.find()) {
            urls.add(new int[] {matcher.start(), trimTrailingPunctuation(text, matcher.start(), matcher.end())});
        }
        return urls;
    }

    /** Find URL and path ranges as UTF-16 start (inclusive) and end (exclusive) offsets. */
    public static List<int[]> findLinks(String text) {
        if (text.indexOf('/') < 0) return Collections.emptyList();
        List<int[]> links = findUrls(text);
        Matcher paths = FILE_PATH_REGEX.matcher(text);
        int urlIndex = 0;
        int urlCount = links.size();
        while (paths.find()) {
            while (urlIndex < urlCount && links.get(urlIndex)[1] <= paths.start()) {
                urlIndex++;
            }
            if (urlIndex < urlCount && links.get(urlIndex)[0] < paths.end()) continue;

            int group = paths.start(1) >= 0 ? 1 : paths.start(2) >= 0 ? 2 : 3;
            int start = paths.start(group);
            int end = group == 3 ? trimTrailingPunctuation(text, start, paths.end(group)) : paths.end(group);
            if (end > start && text.charAt(end - 1) != '/') {
                links.add(new int[] {start, end});
            }
        }
        Collections.sort(links, (first, second) -> Integer.compare(first[0], second[0]));
        return links;
    }

    private static int trimTrailingPunctuation(String text, int start, int end) {
        int parentheses = 0;
        int brackets = 0;
        BitSet unmatchedDelimiters = new BitSet();
        for (int i = start; i < end; i++) {
            switch (text.charAt(i)) {
                case '(':
                    parentheses++;
                    break;
                case '[':
                    brackets++;
                    break;
                case ')':
                    if (parentheses > 0) parentheses--;
                    else unmatchedDelimiters.set(i - start);
                    break;
                case ']':
                    if (brackets > 0) brackets--;
                    else unmatchedDelimiters.set(i - start);
                    break;
            }
        }
        while (end > start && (".,;:\"'".indexOf(text.charAt(end - 1)) >= 0
            || unmatchedDelimiters.get(end - 1 - start))) {
            end--;
        }
        return end;
    }
}
