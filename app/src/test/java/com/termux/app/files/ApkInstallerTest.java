package com.termux.app.files;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ApkInstallerTest {
    @Test public void detectsApkCaseInsensitive() {
        assertTrue(ApkInstaller.isApk("app.apk"));
        assertTrue(ApkInstaller.isApk("/sdcard/Download/App-Debug.APK"));
        assertFalse(ApkInstaller.isApk(".apk"));
        assertFalse(ApkInstaller.isApk("app.apks"));
        assertFalse(ApkInstaller.isApk("apk.txt"));
        assertFalse(ApkInstaller.isApk(null));
    }

    @Test public void picksOnlySingleApk() {
        assertEquals("/d/a.apk", ApkInstaller.singleApk(Arrays.asList("/d/x.txt", "/d/a.apk")));
        assertNull(ApkInstaller.singleApk(Arrays.asList("/d/a.apk", "/d/b.apk")));
        assertNull(ApkInstaller.singleApk(Arrays.asList("/d/x.txt")));
    }
}
