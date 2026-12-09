package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.RandomAccessFile;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

/**
 * One place every line of output goes, per server: the console's log and {@code files/logs/<slug>.log}.
 * Lines are written from one thread, and listeners get them on whatever thread produced them.
 */
final class Log {
    private static final int KEEP = 1500;

    private static final Map<String, Deque<String>> LINES = new HashMap<>();
    private static final Map<String, Long> FIRST_SEQ = new HashMap<>();
    private static final Map<String, Long> NEXT_SEQ = new HashMap<>();
    private static final List<Sink> SINKS = new CopyOnWriteArrayList<>();
    private static final LinkedBlockingQueue<Line> QUEUE = new LinkedBlockingQueue<>();
    private static final Map<String, BufferedWriter> WRITERS = new HashMap<>();
    private static File logsDir;
    private static Thread writer;

    private Log() {}

    private static final class Line {
        final String slug;
        final String text;

        Line(String slug, String text) {
            this.slug = slug;
            this.text = text;
        }
    }

    private static final class Sink {
        final String slug;
        final Consumer<String> line;

        Sink(String slug, Consumer<String> line) {
            this.slug = slug;
            this.line = line;
        }
    }

    /** Called once, before any line is added. */
    static synchronized void init(Context c) {
        logsDir = Bin.logs(c);
        //noinspection ResultOfMethodCallIgnored
        logsDir.mkdirs();
        if (writer != null) return;
        writer = new Thread(Log::writeLoop, "log-writer");
        writer.setDaemon(true);
        writer.start();
    }

    private static void writeLoop() {
        List<Line> batch = new ArrayList<>();
        while (true) {
            try {
                Line first = QUEUE.take();
                batch.clear();
                batch.add(first);
                QUEUE.drainTo(batch, 255);
                synchronized (Log.class) {
                    for (Line line : batch) {
                        BufferedWriter out = WRITERS.get(line.slug);
                        if (out == null) {
                            if (logsDir == null) continue;
                            out = new BufferedWriter(new FileWriter(
                                    new File(logsDir, line.slug + ".log"), true));
                            WRITERS.put(line.slug, out);
                        }
                        out.write(line.text);
                        out.newLine();
                    }
                    for (BufferedWriter out : WRITERS.values()) out.flush();
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // Logging must never be why something fails.
            }
        }
    }

    static void add(String slug, String line) {
        String key = slug == null ? "app" : slug;
        synchronized (LINES) {
            Deque<String> lines = LINES.computeIfAbsent(key, k -> new ArrayDeque<>());
            long first = FIRST_SEQ.getOrDefault(key, 1L);
            long next = NEXT_SEQ.getOrDefault(key, 1L);
            lines.addLast(line);
            next++;
            while (lines.size() > KEEP) {
                lines.removeFirst();
                first++;
            }
            FIRST_SEQ.put(key, first);
            NEXT_SEQ.put(key, next);
        }
        QUEUE.offer(new Line(key, line));
        for (Sink sink : SINKS) {
            if (!sink.slug.equals(key)) continue;
            try {
                sink.line.accept(line);
            } catch (Exception ignored) {
                // A listener that throws must not stop the others.
            }
        }
    }

    static void listen(String slug, Consumer<String> listener) {
        SINKS.add(new Sink(slug, listener));
    }

    static void forget(Consumer<String> listener) {
        SINKS.removeIf(sink -> sink.line == listener);
    }

    /** A deleted server keeps no log: drop the memory, close the file and delete it. */
    static void remove(Context c, String slug) {
        synchronized (LINES) {
            LINES.remove(slug);
            FIRST_SEQ.remove(slug);
            NEXT_SEQ.remove(slug);
        }
        synchronized (Log.class) {
            BufferedWriter out = WRITERS.remove(slug);
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                    // A log file that will not close is still deleted below.
                }
            }
        }
        File file = Bin.logFile(c, slug);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    /** Reads the tail of a server's log file into memory, once. */
    static void load(Context c, String slug, int count) {
        synchronized (LINES) {
            Deque<String> lines = LINES.get(slug);
            if (lines != null && !lines.isEmpty()) return;
            Deque<String> loaded = new ArrayDeque<>();
            for (String line : readTail(Bin.logFile(c, slug), count)) loaded.addLast(line);
            LINES.put(slug, loaded);
            FIRST_SEQ.put(slug, 1L);
            NEXT_SEQ.put(slug, 1L + loaded.size());
        }
    }

    static JSONObject batch(String slug, long since) throws Exception {
        synchronized (LINES) {
            JSONObject out = new JSONObject();
            Deque<String> lines = LINES.get(slug);
            long first = FIRST_SEQ.getOrDefault(slug, 1L);
            long next = NEXT_SEQ.getOrDefault(slug, 1L);
            JSONArray kept = new JSONArray();
            if (lines != null) {
                long at = first;
                for (String line : lines) {
                    if (at >= since) {
                        kept.put(line);
                    }
                    at++;
                }
            }
            out.put("first", first);
            out.put("seq", next);
            out.put("lines", kept);
            return out;
        }
    }

    static List<String> snapshot(String slug, int count) {
        synchronized (LINES) {
            return last(LINES.computeIfAbsent(slug, k -> new ArrayDeque<>()), count);
        }
    }

    private static List<String> last(Deque<String> lines, int count) {
        List<String> out = new ArrayList<>();
        int skip = Math.max(0, lines.size() - count);
        int i = 0;
        for (String line : lines) {
            if (i++ >= skip) out.add(line);
        }
        return out;
    }

    /** The last `count` lines of a file, read from its end so a big log costs little. */
    static List<String> readTail(File file, int count) {
        ArrayDeque<String> lines = new ArrayDeque<>();
        if (file == null || !file.isFile() || count <= 0) return new ArrayList<>();
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            int chunk = 8192;
            long position = length;
            StringBuilder window = new StringBuilder();
            while (position > 0 && lines.size() < count) {
                int size = (int) Math.min(chunk, position);
                position -= size;
                byte[] bytes = new byte[size];
                in.seek(position);
                in.readFully(bytes);
                window.insert(0, new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
                String[] split = window.toString().split("\n", -1);
                window.setLength(0);
                window.append(split[0]);
                for (int i = split.length - 1; i >= 1; i--) {
                    String line = split[i];
                    if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                    if (!line.isEmpty()) lines.addFirst(line);
                    if (lines.size() >= count) break;
                }
            }
            if (window.length() > 0 && lines.size() < count) lines.addFirst(window.toString());
        } catch (Exception ignored) {
            // A missing or unreadable log is an empty console, not a failure.
        }
        return new ArrayList<>(lines);
    }
}
