package com.termux.shared.termux.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class TermuxUrlUtilsTest {
    @Test
    public void stripsSurroundingPunctuation() {
        assertEquals(Arrays.asList("https://superfile.dev/install.sh", "https://example.org/a"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "(https://superfile.dev/install.sh) [\"https://example.org/a)]\",;:.'")));
        assertEquals(Arrays.asList("https://example.org/path", "https://example.net/path"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "'https://example.org/path', https://example.net/path.;:")));
    }

    @Test
    public void preservesBalancedDelimitersAndEncodedPunctuation() {
        assertEquals(Arrays.asList("https://en.wikipedia.org/wiki/Foo_(bar_(baz))",
                "https://example.org/a[b]?x=%29#part", "https://example.org?x=%27"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "(https://en.wikipedia.org/wiki/Foo_(bar_(baz))) "
                    + "[https://example.org/a[b]?x=%29#part] https://example.org?x=%27.")));
    }

    @Test
    public void preservesApostrophesAndUnicodeInsideUrls() {
        assertEquals(Arrays.asList("https://example.org/wiki/O'Brien", "https://en.wikipedia.org/wiki/Café_(disambiguation)"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "'https://example.org/wiki/O'Brien' (https://en.wikipedia.org/wiki/Café_(disambiguation))")));
    }

    @Test
    public void findsPathAndUrlRangesWithoutTheirWrappers() {
        String line = "📄 (/sdcard/report.txt), \"./my notes.txt\" ../archive/log.txt "
            + "file:///sdcard/.notes.txt https://example.org/file.txt)";
        ArrayList<String> links = new ArrayList<>();
        for (int[] range : TermuxUrlUtils.findLinks(line)) {
            links.add(line.substring(range[0], range[1]));
        }
        assertEquals(Arrays.asList("/sdcard/report.txt", "./my notes.txt", "../archive/log.txt",
            "file:///sdcard/.notes.txt", "https://example.org/file.txt"), links);
    }

    @Test
    public void preservesQuotedRelativePaths() {
        String line = "cat \"notes/my report.txt\" '.config/settings backup.json'";
        ArrayList<String> links = new ArrayList<>();
        for (int[] range : TermuxUrlUtils.findLinks(line)) {
            links.add(line.substring(range[0], range[1]));
        }
        assertEquals(Arrays.asList("notes/my report.txt", ".config/settings backup.json"), links);
    }

    @Test
    public void extractsCompleteLocalFileUrisWithoutAcceptingHostlessWebUrls() {
        assertEquals(Arrays.asList("file:///Café/report.txt", "file:///(draft).txt"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "(file:///Café/report.txt) file:///(draft).txt, https:///tmp/report.txt")));
    }

    @Test
    public void extractsLongHostWithoutRecursiveMatching() {
        String url = "https://" + String.join("", Collections.nCopies(8192, "a")) + ".org/path";
        assertEquals(Collections.singletonList(url), new ArrayList<>(TermuxUrlUtils.extractUrls(url + ")")));
    }

    @Test
    public void deduplicatesInTranscriptOrder() {
        assertEquals(Arrays.asList("https://example.org/a", "https://example.org/b"),
            new ArrayList<>(TermuxUrlUtils.extractUrls(
                "https://example.org/a. https://example.org/b https://example.org/a")));
    }
}
