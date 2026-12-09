package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** One honest snapshot of one server: exactly one of the eight states, and the numbers behind it. */
final class Status {
    enum State {
        INSTALLING("Installing"),
        STARTING("Starting"),
        ONLINE("Online"),
        PAUSED("Paused"),
        STOPPING("Stopping"),
        OFFLINE("Offline"),
        CRASHED("Crashed"),
        ERROR("Error");

        final String label;

        State(String label) {
            this.label = label;
        }
    }

    final String slug;
    State state = State.OFFLINE;
    String detail = "";
    String motd = "";
    int port = 25565;
    int panelPort = -1;
    int memoryLimitMb;
    int idleMinutes;
    long idleSecondsLeft = -1;
    int players = -1;
    int maxPlayers;
    int connections;
    double tps = Double.NaN;
    double cpu = Double.NaN;
    double msptAvg = Double.NaN;
    double msptP95 = Double.NaN;
    int chunks = -1;
    long rss;
    long uptimeSeconds;
    boolean paused;

    Status(String slug) {
        this.slug = slug;
    }

    boolean up() {
        return state == State.ONLINE || state == State.PAUSED;
    }

    /** Anything the engine may answer a console command in. */
    boolean acceptsCommands() {
        return up();
    }

    int colour() {
        switch (state) {
            case ONLINE:
                return Ui.OK;
            case PAUSED:
                return Ui.PAUSED;
            case STARTING:
            case STOPPING:
            case INSTALLING:
                return Ui.WARN;
            case CRASHED:
            case ERROR:
                return Ui.BAD;
            case OFFLINE:
            default:
                return Ui.MUTED;
        }
    }

    boolean needsAttention() {
        return state == State.CRASHED || state == State.ERROR;
    }

    static String reason(State state, String detail) {
        if (detail != null && !detail.isEmpty()) return detail;
        switch (state) {
            case CRASHED:
                return "The server stopped unexpectedly. Open the console for the last lines.";
            case ERROR:
                return "The server could not run. Open the console for the reason.";
            default:
                return "";
        }
    }

    static Status read(Context c, String slug) {
        Status s = new Status(slug);
        File dir = Bin.serverDir(c, slug);
        String toml = Toml.read(new File(dir, "server.toml"));
        s.port = Toml.getInt(toml, "server", "port", 25565);
        s.motd = Toml.get(toml, "server", "motd");
        s.memoryLimitMb = Toml.getInt(toml, "engine", "memory_limit_mb", 0);
        s.idleMinutes = Toml.getInt(toml, "server", "idle_stop_minutes", 0);
        s.panelPort = Api.port(Toml.get(toml, "panel", "bind"));

        // A supervisor that answers is the truth, even while another server installs.
        JSONObject status = Api.status(dir);
        if (status != null) {
            paint(s, status);
            return s;
        }
        // Installing is a global, first-run state; a server being created is installing too.
        if (Setup.installing()) {
            s.state = State.INSTALLING;
            s.detail = Setup.statusLine();
            return s;
        }
        if (Setup.initialising(slug)) {
            s.state = State.INSTALLING;
            s.detail = "Creating this server";
            return s;
        }
        if (ServerService.stopping(slug)) {
            s.state = State.STOPPING;
            s.detail = "Saving and cleaning up";
            return s;
        }
        if (ServerService.starting(slug)) {
            s.state = State.STARTING;
            s.detail = "Waiting for the supervisor";
            return s;
        }
        lastExit(s, dir);
        return s;
    }

    private static void paint(Status s, JSONObject status) {
        String phase = status.optString("phase", "");
        JSONObject sample = status.optJSONObject("sample");
        if (sample != null) {
            s.rss = sample.optLong("rss_bytes", 0);
            s.cpu = sample.optDouble("cpu_percent", Double.NaN);
            JSONObject game = sample.optJSONObject("game");
            if (game != null) {
                s.paused = game.optBoolean("paused", false);
                JSONArray online = game.optJSONArray("players");
                s.players = online == null ? 0 : online.length();
                s.maxPlayers = game.optInt("max_players", 0);
                s.tps = game.optDouble("tps", Double.NaN);
                s.chunks = game.optInt("chunks", -1);
                JSONObject mspt = game.optJSONObject("mspt");
                if (mspt != null) {
                    s.msptAvg = mspt.optDouble("average", Double.NaN);
                    s.msptP95 = mspt.optDouble("p95", Double.NaN);
                }
                s.connections = game.optInt("connections", s.players);
                if (s.paused && s.players == 0 && s.connections == 0) {
                    s.detail = "Nobody online; the engine is paused";
                } else if (s.players == 0 && s.connections > 0) {
                    s.detail = "A player is connecting";
                }
            }
        }
        s.uptimeSeconds = status.optLong("engine_uptime_seconds",
                status.optLong("uptime_seconds", 0));
        JSONObject idle = status.optJSONObject("idle_stop");
        if (idle != null) {
            s.idleMinutes = idle.optInt("minutes", 0);
            s.idleSecondsLeft = idle.isNull("seconds_left") ? -1 : idle.optLong("seconds_left", -1);
        }
        switch (phase) {
            case "running":
                if (sample == null || sample.optJSONObject("game") == null) {
                    s.state = State.STARTING;
                    s.detail = "Loading the world";
                } else if (s.paused && s.players == 0 && s.connections == 0) {
                    s.state = State.PAUSED;
                } else {
                    s.state = State.ONLINE;
                }
                break;
            case "starting":
                s.state = State.STARTING;
                s.detail = "Starting the engine";
                break;
            case "restarting":
                s.state = State.STARTING;
                s.detail = "Restarting";
                break;
            case "stopping":
                s.state = State.STOPPING;
                s.detail = "Saving the world";
                break;
            case "offline":
                s.state = State.OFFLINE;
                break;
            default:
                s.state = State.STARTING;
                s.detail = phase;
        }
    }

    /** When the API is gone: the supervisor's last word, if it left one. */
    private static void lastExit(Status s, File dir) {
        String text = Toml.read(new File(dir, ".horizon/last-exit.json"));
        if (text.isEmpty()) {
            s.state = State.OFFLINE;
            return;
        }
        try {
            JSONObject exit = new JSONObject(text);
            String phase = exit.optString("phase", "offline");
            String reason = exit.optString("reason", "");
            if (phase.equals("crashed")) {
                s.state = State.CRASHED;
                s.detail = reason;
            } else if (phase.equals("error")) {
                s.state = State.ERROR;
                s.detail = reason;
            } else {
                s.state = State.OFFLINE;
            }
        } catch (Exception e) {
            s.state = State.OFFLINE;
        }
    }

    /** "stops in 4 min", or "" when no idle stop is armed. */
    String idleCountdown() {
        if (idleSecondsLeft < 0 || idleMinutes <= 0) return "";
        long seconds = idleSecondsLeft;
        if (seconds <= 0) return "stops now";
        if (seconds < 60) return "stops in " + seconds + " s";
        long minutes = (seconds + 59) / 60;
        return "stops in " + minutes + " min";
    }

    static String duration(long seconds) {
        if (seconds <= 0) return "\u2014";
        long d = seconds / 86400;
        long h = (seconds % 86400) / 3600;
        long m = (seconds % 3600) / 60;
        if (d > 0) return d + "d " + h + "h";
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }

    /** Every server's snapshot, for the list: read in parallel by the caller if it wants. */
    static List<Status> readAll(Context c, List<String> slugs) {
        List<Status> all = new ArrayList<>();
        for (String slug : slugs) all.add(read(c, slug));
        return all;
    }
}
