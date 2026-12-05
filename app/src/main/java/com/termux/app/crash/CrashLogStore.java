package com.termux.app.crash;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

final class CrashLogStore {
    private static final int LIMIT = 10;
    private final File directory;

    CrashLogStore(File directory) {
        this.directory = directory;
    }

    List<File> list() {
        File[] files = directory.listFiles(file -> file.getName().matches("crash-[0-9]{1,18}-[0-9]+\\.log")
            && file.isFile());
        if (files == null) return Collections.emptyList();
        Arrays.sort(files, (a, b) -> Long.compare(sequence(b), sequence(a)));
        return Arrays.asList(files);
    }

    private static long sequence(File file) {
        String name = file.getName();
        return Long.parseLong(name.substring(6, name.indexOf('-', 6)));
    }

    synchronized void write(long time, Thread thread, String context, Throwable error) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Cannot create crash log directory");
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        // Keep creation order across restarts and clock changes. The report still shows wall time.
        List<File> previous = list();
        long sequence = previous.isEmpty() ? Math.max(0, time)
            : Math.max(time, sequence(previous.get(0)) + 1);
        File pending = File.createTempFile("crash-" + sequence + "-", ".pending", directory);
        try {
            try (PrintWriter writer = new PrintWriter(new OutputStreamWriter(
                new FileOutputStream(pending), StandardCharsets.UTF_8))) {
                writer.println("Timestamp: " + format.format(new Date(time)));
                writer.println("Thread: " + thread.getName() + " (" + thread.getId() + ")");
                writer.println(context);
                writer.println();
                error.printStackTrace(writer);
                if (writer.checkError()) throw new IOException("Cannot write crash log");
            }
            File log = new File(directory, pending.getName().replace(".pending", ".log"));
            if (!pending.renameTo(log)) throw new IOException("Cannot publish crash log");
            List<File> logs = list();
            for (int i = LIMIT; i < logs.size(); i++) {
                if (!logs.get(i).delete()) throw new IOException("Cannot prune crash log");
            }
        } finally {
            pending.delete();
        }
    }
}
