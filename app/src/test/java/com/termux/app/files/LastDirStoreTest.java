package com.termux.app.files;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class LastDirStoreTest {
    private final Map<String, String> map = new HashMap<>();
    private final LastDirStore store = new LastDirStore(new LastDirStore.Kv() {
        @Override public String get(String key) { return map.get(key); }
        @Override public void put(String key, String value) { if (value == null) map.remove(key); else map.put(key, value); }
    });

    @Test public void remembersPathAndScrollPerHost() {
        store.remember("u@a:22", "enc-a", "/srv/www", 12);
        store.remember(LastDirStore.LOCAL, null, "/sdcard/Download", 3);
        assertEquals("/srv/www", store.path("u@a:22"));
        assertEquals(12, store.scroll("u@a:22", "/srv/www"));
        assertEquals("/sdcard/Download", store.path(LastDirStore.LOCAL));
        assertEquals(3, store.scroll(LastDirStore.LOCAL, "/sdcard/Download"));
        assertNull(store.path("u@b:22"));
    }

    @Test public void tracksLastBrowsedHost() {
        store.remember("u@a:22", "enc-a", "/srv", 0);
        assertEquals("u@a:22", store.lastKey());
        assertEquals("enc-a", store.lastHost());
        store.remember(LastDirStore.LOCAL, null, "/sdcard", 0);
        assertEquals(LastDirStore.LOCAL, store.lastKey());
        assertNull(store.lastHost());
    }

    @Test public void scrollOnlyAppliesToSamePath() {
        store.remember("h", null, "/a", 7);
        assertEquals(0, store.scroll("h", "/b"));
        map.put("pos:h", "garbage");
        assertEquals(0, store.scroll("h", "/a"));
    }

    @Test public void ignoresRelativeOrEmptyPathsAndForgets() {
        store.remember("h", null, "", 1);
        store.remember("h", null, "rel/dir", 1);
        assertNull(store.path("h"));
        store.remember("h", null, "/x", 1);
        store.forget("h");
        assertNull(store.path("h"));
        assertEquals(0, store.scroll("h", "/x"));
    }

    @Test public void fallbackGoesToParentThenHome() {
        assertEquals("/srv/www", LastDirStore.fallback("/srv/www/old", "/srv/www/old"));
        assertEquals("", LastDirStore.fallback("/srv/www/old", "/srv/www"));
        assertNull(LastDirStore.fallback("/srv/www/old", ""));
        assertEquals("", LastDirStore.fallback("/top", "/top"));
        assertNull(LastDirStore.fallback("/a", null));
    }

    @Test public void lastHostMatchesSavedHostByKey() {
        java.util.List<String> saved = java.util.Arrays.asList("a", "b");
        assertEquals("b", LastDirStore.lastHost("b", saved, s -> s));
        assertNull(LastDirStore.lastHost(LastDirStore.LOCAL, saved, s -> s));
        assertNull(LastDirStore.lastHost("deleted", saved, s -> s));
        assertNull(LastDirStore.lastHost(null, saved, s -> s));
    }
}
