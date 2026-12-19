package com.termux.shared.termux.data;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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

    @Test
    public void stripsCompilerLineSuffix() {
        assertEquals("src/x.c", TermuxUrlUtils.stripLineSuffix("src/x.c:42"));
        assertEquals("src/x.c", TermuxUrlUtils.stripLineSuffix("src/x.c:42:7"));
        assertEquals("/a/b.txt", TermuxUrlUtils.stripLineSuffix("/a/b.txt"));
    }

    @Test
    public void remoteBrowseDirectoryOpensParentFolder() {
        assertEquals("/var/log", TermuxUrlUtils.remoteBrowseDirectory("/var/log/syslog"));
        assertEquals("/", TermuxUrlUtils.remoteBrowseDirectory("/etc"));
        assertEquals("projects/amux", TermuxUrlUtils.remoteBrowseDirectory("~/projects/amux/README.md"));
        assertEquals("src", TermuxUrlUtils.remoteBrowseDirectory("./src/main.c"));
        assertEquals("", TermuxUrlUtils.remoteBrowseDirectory("README.md"));
        assertEquals("", TermuxUrlUtils.remoteBrowseDirectory("~"));
    }

    @Test
    public void findsPathWithLineSuffixAndUrlsInJoinedWrappedText() {
        String text = "error at src/x.c:42: boom https://example.org/very/long/path";
        List<int[]> links = TermuxUrlUtils.findLinks(text);
        assertEquals(2, links.size());
        assertEquals("src/x.c:42", text.substring(links.get(0)[0], links.get(0)[1]));
        assertEquals("https://example.org/very/long/path", text.substring(links.get(1)[0], links.get(1)[1]));
    }
}
