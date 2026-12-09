package dev.horizon.s9;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;

final class ConfigWriter {
    private ConfigWriter() {}

    static void save(Context c, String slug, JSONObject cfg) throws Exception {
        String worldName = cfg.optString("worldName", "world").trim();
        if (worldName.isEmpty()) {
            throw new IllegalArgumentException("World folder: use a folder name, like world.");
        }
        if (worldName.contains("/") || worldName.contains("\\") || worldName.equals("..")) {
            throw new IllegalArgumentException("World folder: a name cannot contain slashes or be '..'.");
        }

        int portNumber = cfg.optInt("port", -1);
        if (portNumber < 1 || portNumber > 65535) {
            throw new IllegalArgumentException("Port: use a number from 1 to 65535.");
        }
        for (String other : Servers.slugs(c)) {
            if (other.equals(slug)) continue;
            if (Servers.serverPort(c, other) == portNumber) {
                throw new IllegalArgumentException("Port " + portNumber + " is already used by "
                        + Servers.displayName(c, other) + ".");
            }
        }

        int maxPlayers = cfg.optInt("maxPlayers", 20);
        if (maxPlayers < 1 || maxPlayers > 100) {
            throw new IllegalArgumentException("Max players: type a whole number from 1 to 100.");
        }

        int idleMinutes = cfg.optInt("idleStopMinutes", 0);
        if (idleMinutes < 0 || idleMinutes > 10080) {
            throw new IllegalArgumentException("Idle stop: use minutes, 0 to 10080 (0 never stops).");
        }

        int viewDistance = cfg.optInt("viewDistance", 10);
        if (viewDistance < 2 || viewDistance > 32) {
            throw new IllegalArgumentException("View distance: use 2 to 32.");
        }

        int simulationDistance = cfg.optInt("simulationDistance", 10);
        if (simulationDistance < 2 || simulationDistance > 32) {
            throw new IllegalArgumentException("Simulation distance: use 2 to 32.");
        }

        int max = Memory.maxMb(c);
        int memoryMb = cfg.optInt("memoryMb", Memory.defaultMb(c));
        if (memoryMb < Memory.MIN_MB || memoryMb > max) {
            throw new IllegalArgumentException("Memory: use " + Memory.MIN_MB + " MB to " + max
                    + " MB on this device.");
        }

        File toml = new File(Bin.serverDir(c, slug), "server.toml");
        String text = Toml.read(toml);

        Status status = Status.read(c, slug);
        boolean running = status.up() || status.state == Status.State.STARTING
                || status.state == Status.State.STOPPING || ServerService.processAlive(slug);
        int previousMemory = Toml.getInt(text, "engine", "memory_limit_mb", 0);
        if (running && previousMemory > 0 && memoryMb != previousMemory) {
            throw new IllegalStateException("Stop the server before changing the memory budget.");
        }

        String packUrl = cfg.optString("packUrl", "").trim();
        boolean packLocal = cfg.has("packLocal")
                ? cfg.optBoolean("packLocal")
                : (Packs.local(c, slug) && packUrl.isEmpty());
        boolean requirePack = cfg.optBoolean("requirePack", false);
        if (packLocal && !Packs.file(c, slug).isFile()) {
            throw new IllegalArgumentException("Texture pack: the file is gone. Choose it again, or remove the pack.");
        }
        if (packLocal && Packs.url(slug) == null) {
            throw new IllegalArgumentException("Texture pack: this phone has no LAN address right now. Join Wi-Fi so players can download it, or use a URL instead.");
        }

        text = Toml.set(text, "world", "name", Toml.quote(worldName));
        text = Toml.set(text, "world", "seed", Toml.quote(cfg.optString("seed", "").trim()));
        text = Toml.set(text, "world", "game_mode", Toml.quote(cfg.optString("mode", "survival")));
        text = Toml.set(text, "world", "difficulty", Toml.quote(cfg.optString("difficulty", "normal")));
        text = Toml.set(text, "world", "hardcore", String.valueOf(cfg.optBoolean("hardcore", false)));
        text = Toml.set(text, "server", "motd", Toml.quote(cfg.optString("motd", "").trim()));
        text = Toml.set(text, "server", "port", String.valueOf(portNumber));
        text = Toml.set(text, "server", "max_players", String.valueOf(maxPlayers));
        text = Toml.set(text, "server", "online_mode", String.valueOf(cfg.optBoolean("onlineMode", false)));
        text = Toml.set(text, "server", "whitelist", String.valueOf(cfg.optBoolean("whitelist", false)));
        text = Toml.set(text, "server", "view_distance", String.valueOf(viewDistance));
        text = Toml.set(text, "server", "simulation_distance", String.valueOf(simulationDistance));
        text = Toml.set(text, "server", "idle_stop_minutes", String.valueOf(idleMinutes));
        text = Toml.set(text, "engine", "low_memory", String.valueOf(cfg.optBoolean("lowMemory", false)));
        text = Toml.set(text, "engine", "memory_limit_mb", String.valueOf(memoryMb));
        text = Packs.write(c, slug, text, packLocal, packUrl, requirePack);
        Toml.write(toml, text);
        Log.add(slug, "-- settings saved");
    }
}
