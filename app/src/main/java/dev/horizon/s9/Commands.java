package dev.horizon.s9;

import android.content.Context;

import java.util.List;

final class Commands {
    private Commands() {}

    static void send(Context c, String slug, String raw) throws Exception {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return;
        Status s = Status.read(c, slug);
        if (!s.acceptsCommands()) {
            String why = "The server is " + s.state.label + ". Start it from Overview first.";
            Log.add(slug, "!! " + why);
            throw new IllegalStateException(why);
        }
        Log.add(slug, "> " + text);
        List<String> words = Bin.words(text);
        String[] args = new String[words.size() + 1];
        args[0] = "cmd";
        for (int i = 0; i < words.size(); i++) args[i + 1] = words.get(i);
        ProcessBuilder pb = Bin.serverCommand(c, slug, args);
        StringBuilder builder = new StringBuilder();
        int code = Bin.run(pb, line -> builder.append(line).append('\n'));
        String out = builder.toString().trim();
        if (code != 0) {
            String msg = out.isEmpty() ? "the command failed (" + code + ")" : out;
            Log.add(slug, "!! " + msg);
            throw new IllegalStateException(msg);
        }
        if (!out.isEmpty()) {
            // The engine logs the answer too; give the pump a moment, then add only what
            // the console doesn't already show.
            Thread.sleep(250);
            List<String> recent = Log.snapshot(slug, 80);
            for (String line : out.split("\n")) {
                boolean seen = false;
                for (String existing : recent) {
                    if (existing.endsWith(line) || existing.contains(line)) {
                        seen = true;
                        break;
                    }
                }
                if (!seen) Log.add(slug, line);
            }
        }
    }
}
