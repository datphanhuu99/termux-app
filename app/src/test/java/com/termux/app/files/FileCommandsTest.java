package com.termux.app.files;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class FileCommandsTest {
    @Test public void filtersByNameIgnoringCaseAndKeepingListingOrder() {
        FileCommands.Entry first = new FileCommands.Entry("Src", true, 0, 0);
        FileCommands.Entry second = new FileCommands.Entry("main.SRC", false, 12, 0);
        List<FileCommands.Entry> entries = Arrays.asList(first,
            new FileCommands.Entry("README", false, 4, 0), second);

        assertEquals(Arrays.asList(first, second), FileCommands.filterByName(entries, "sRc"));
        assertEquals(entries, FileCommands.filterByName(entries, ""));
        assertTrue(FileCommands.filterByName(entries, "missing").isEmpty());
        List<FileCommands.Entry> withDot = Arrays.asList(first, new FileCommands.Entry(".hidden", false, 0, 0));
        assertEquals(Arrays.asList(first), FileCommands.filter(withDot, "", false));
        assertEquals(withDot, FileCommands.filter(withDot, "", true));
    }

    @Test public void listHomeWhenEmpty() {
        assertTrue(FileCommands.list("").contains("; cd && printf"));
        assertTrue(FileCommands.list("/a b").contains("cd -- '/a b'"));
    }

    @Test public void parsesFindOutput() {
        FileCommands.Listing l = FileCommands.parse("/home/u\0d\t4096\t1700000000.5\tsrc\0f\t12\t1700000001.0\ta b.txt\0bad\0");
        assertEquals("/home/u", l.path);
        assertEquals(2, l.entries.size());
        assertTrue(l.entries.get(0).dir);
        assertEquals("a b.txt", l.entries.get(1).name);
        assertEquals(12, l.entries.get(1).size);
        assertEquals(1700000001L, l.entries.get(1).mtime);
    }

    @Test public void preservesWhitespaceAndNewlinesInPaths() {
        FileCommands.Listing listing = FileCommands.parse("/home/u\n \0f\t1\t0\tline\nf\t2\t0\tother\0");
        assertEquals("/home/u\n ", listing.path);
        assertEquals(1, listing.entries.size());
        assertEquals("line\nf\t2\t0\tother", listing.entries.get(0).name);
    }

    @Test public void sortsDirsFirst() {
        List<FileCommands.Entry> e = new ArrayList<>(Arrays.asList(
            new FileCommands.Entry("b", false, 5, 1), new FileCommands.Entry("z", true, 0, 0),
            new FileCommands.Entry("a", false, 9, 2)));
        FileCommands.sort(e, FileCommands.SORT_NAME);
        assertEquals("z", e.get(0).name);
        assertEquals("a", e.get(1).name);
        FileCommands.sort(e, FileCommands.SORT_SIZE);
        assertEquals("a", e.get(1).name);
    }

    @Test public void quotesPathsInCommands() {
        assertEquals("rm -rf -- '/x/it'\\''s' '/y'", FileCommands.delete(Arrays.asList("/x/it's", "/y")));
        assertEquals("cp -r -- '/a' '/dest/'", FileCommands.copy(Arrays.asList("/a"), "/dest"));
        assertEquals("mv -- '/a' '/dest/'", FileCommands.move(Arrays.asList("/a"), "/dest"));
    }

    @Test public void pathHelpers() {
        assertEquals("/a/b", FileCommands.child("/a", "b"));
        assertEquals("/b", FileCommands.child("/", "b"));
        assertEquals("/a", FileCommands.parent("/a/b"));
        assertEquals("/", FileCommands.parent("/a"));
    }

    @Test public void validatesNames() {
        assertTrue(FileCommands.validName("ok.txt"));
        assertFalse(FileCommands.validName("a/b"));
        assertFalse(FileCommands.validName(".."));
        assertFalse(FileCommands.validName("a\nb"));
    }

    @Test public void humanSizes() {
        assertEquals("512 B", FileCommands.humanSize(512));
        assertEquals("1.5 KB", FileCommands.humanSize(1536));
        assertEquals("20 MB", FileCommands.humanSize(20L * 1024 * 1024));
    }

    @Test public void pasteScriptUsesResolvedNames() {
        List<ConflictPlan.Item> items = ConflictPlan.resolve(Arrays.asList("/a/x.txt", "/a/y"),
            java.util.Collections.emptySet(), Arrays.asList("x.txt", "y"), "/t", false, ConflictPlan.Choice.KEEP_BOTH);
        String script = FileCommands.paste(items, "/t", false);
        assertTrue(script.contains("cp -r -- '/a/x.txt' '/t/x (1).txt'"));
        assertTrue(script.contains("cp -r -- '/a/y' '/t/y (1)'"));
        List<ConflictPlan.Item> over = ConflictPlan.resolve(Arrays.asList("/a/y"), java.util.Collections.emptySet(),
            Arrays.asList("y"), "/t", true, ConflictPlan.Choice.OVERWRITE);
        assertTrue(FileCommands.paste(over, "/t", true).contains("rm -rf -- '/t/y' && mv -- '/a/y' '/t/y'"));
    }
}
