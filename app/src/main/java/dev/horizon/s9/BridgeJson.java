package dev.horizon.s9;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;

final class BridgeJson {
    private BridgeJson() {}

    static JSONObject appState(Context c) throws Exception {
        JSONObject value = new JSONObject();
        value.put("version", BuildConfig.VERSION_NAME);
        value.put("installed", Setup.installed(c));
        value.put("installing", Setup.installing());
        value.put("setupStatus", Setup.statusLine());
        value.put("setupError", Setup.error());
        value.put("setupProgress", Setup.progress());
        value.put("selectedVersion", Versions.selectedId(c));
        value.put("defaultMemoryMb", Memory.defaultMb(c));
        value.put("maxMemoryMb", Memory.maxMb(c));
        value.put("deviceTotalBytes", Memory.total(c));
        value.put("deviceFreeBytes", Memory.available(c));
        value.put("lanAddress", Net.lanAddress());
        value.put("anyServerRunning", ServerService.anyRunning());
        value.put("network", Net.networkKind());
        value.put("versions", versions());
        value.put("servers", servers(c));
        return value;
    }

    static JSONObject serverState(Context c, String slug) throws Exception {
        return status(Status.read(c, slug));
    }

    static JSONObject config(Context c, String slug) throws Exception {
        String toml = Toml.read(new File(Bin.serverDir(c, slug), "server.toml"));
        JSONObject value = new JSONObject();
        value.put("worldName", Toml.get(toml, "world", "name"));
        value.put("seed", Toml.get(toml, "world", "seed"));
        value.put("mode", Toml.get(toml, "world", "game_mode"));
        value.put("difficulty", Toml.get(toml, "world", "difficulty"));
        value.put("hardcore", Toml.getBool(toml, "world", "hardcore", false));
        value.put("motd", Toml.get(toml, "server", "motd"));
        value.put("port", Toml.getInt(toml, "server", "port", 25565));
        value.put("maxPlayers", Toml.getInt(toml, "server", "max_players", 20));
        value.put("onlineMode", Toml.getBool(toml, "server", "online_mode", false));
        value.put("whitelist", Toml.getBool(toml, "server", "whitelist", true));
        value.put("idleStopMinutes", Toml.getInt(toml, "server", "idle_stop_minutes", 0));
        value.put("viewDistance", Toml.getInt(toml, "server", "view_distance", 10));
        value.put("simulationDistance", Toml.getInt(toml, "server", "simulation_distance", 10));
        value.put("lowMemory", Toml.getBool(toml, "engine", "low_memory", false));
        int stored = Toml.getInt(toml, "engine", "memory_limit_mb", 0);
        value.put("memoryMb", stored <= 0 ? Memory.defaultMb(c) : stored);
        boolean packLocal = Packs.local(c, slug);
        value.put("packLocal", packLocal);
        value.put("packUrl", packLocal ? "" : Toml.get(toml, "properties", "resource-pack"));
        value.put("requirePack", Toml.getBool(toml, "properties", "require-resource-pack", false));
        Status status = Status.read(c, slug);
        value.put("running", status.up() || status.state == Status.State.STARTING
                || status.state == Status.State.STOPPING || ServerService.processAlive(slug));
        value.put("maxMemoryMb", Memory.maxMb(c));
        value.put("minMemoryMb", Memory.MIN_MB);
        value.put("memoryStepMb", Memory.STEP_MB);
        value.put("deviceFreeBytes", Memory.available(c));
        return value;
    }

    static JSONObject backups(Context c, String slug) throws Exception {
        JSONObject value = new JSONObject();
        value.put("entries", Backups.list(c, slug));
        return value;
    }

    static JSONObject installedMods(Context c, String slug) throws Exception {
        JSONObject value = new JSONObject();
        value.put("mods", Mods.installed(c, slug));
        return value;
    }

    static JSONObject searchMods(Context c, String slug, String query, String source, String kind,
                                 int offset) throws Exception {
        return Mods.search(c, slug, query, kind, source, offset);
    }

    static JSONObject registryMods(Context c, String slug, String query) throws Exception {
        return Mods.registry(c, slug, query);
    }

    static JSONObject files(Context c, String slug, String path) throws Exception {
        return FileOps.list(c, slug, path);
    }

    static JSONObject readFile(Context c, String slug, String path) throws Exception {
        return FileOps.read(c, slug, path);
    }

    static JSONObject metrics(Context c, String slug) throws Exception {        Metrics metrics = Metrics.parse(Api.metrics(Bin.serverDir(c, slug)));
        JSONObject value = new JSONObject();
        value.put("windowSeconds", metrics.windowSeconds());
        JSONArray samples = new JSONArray();
        for (int i = 0; i < metrics.count(); i++) {
            JSONObject sample = new JSONObject();
            sample.put("t", metrics.times[i]);
            putNumber(sample, "tps", metrics.tps[i]);
            putNumber(sample, "mspt", metrics.mspt[i]);
            putNumber(sample, "msptP95", metrics.msptP95[i]);
            putNumber(sample, "players", metrics.players[i]);
            sample.put("rss", (long) (metrics.ramMb[i] * 1048576f));
            putNumber(sample, "cpu", metrics.cpu[i]);
            samples.put(sample);
        }
        value.put("samples", samples);
        return value;
    }

    static JSONObject storage(Context c, String slug) throws Exception {
        Storage.Snapshot s = Storage.snapshot(c, slug);
        JSONObject value = new JSONObject();
        value.put("gameBytes", s.game);
        value.put("worldBytes", s.world);
        value.put("backupsBytes", s.backups);
        value.put("logsBytes", s.logs);
        value.put("otherBytes", s.rest);
        value.put("freeBytes", s.free);
        return value;
    }

    private static JSONArray versions() throws Exception {
        JSONArray out = new JSONArray();
        for (Versions.Entry entry : Versions.all()) {
            JSONObject obj = new JSONObject();
            obj.put("id", entry.id);
            obj.put("label", entry.label());
            obj.put("downloadBytes", entry.downloadBytes);
            out.put(obj);
        }
        return out;
    }

    private static JSONArray servers(Context c) throws Exception {
        JSONArray out = new JSONArray();
        for (String slug : Servers.slugs(c)) {
            Status s = Status.read(c, slug);
            JSONObject card = new JSONObject();
            card.put("slug", slug);
            card.put("name", Servers.displayName(c, slug));
            card.put("state", s.state.name());
            card.put("detail", s.detail);
            card.put("motd", s.motd);
            card.put("players", s.players);
            card.put("maxPlayers", s.maxPlayers);
            card.put("port", s.port);
            card.put("rss", s.rss);
            card.put("memoryLimitMb", s.memoryLimitMb);
            card.put("uptimeSeconds", s.uptimeSeconds);
            card.put("idleSecondsLeft", s.idleSecondsLeft);
            card.put("starting", s.state == Status.State.STARTING || ServerService.starting(slug));
            card.put("stopping", s.state == Status.State.STOPPING || ServerService.stopping(slug));
            card.put("installing", s.state == Status.State.INSTALLING
                    || Setup.installing() || Setup.initialising(slug));
            out.put(card);
        }
        return out;
    }

    private static JSONObject status(Status s) throws Exception {
        JSONObject value = new JSONObject();
        value.put("slug", s.slug);
        value.put("state", s.state.name());
        value.put("detail", s.detail);
        value.put("motd", s.motd);
        value.put("port", s.port);
        value.put("panelPort", s.panelPort);
        value.put("memoryLimitMb", s.memoryLimitMb);
        value.put("idleMinutes", s.idleMinutes);
        value.put("idleSecondsLeft", s.idleSecondsLeft);
        value.put("players", s.players);
        value.put("maxPlayers", s.maxPlayers);
        value.put("connections", s.connections);
        putNumber(value, "tps", s.tps);
        putNumber(value, "cpu", s.cpu);
        putNumber(value, "msptAvg", s.msptAvg);
        putNumber(value, "msptP95", s.msptP95);
        value.put("chunks", s.chunks);
        value.put("rss", s.rss);
        value.put("uptimeSeconds", s.uptimeSeconds);
        value.put("paused", s.paused);
        return value;
    }

    static void putNumber(JSONObject out, String key, double value) throws Exception {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            out.put(key, JSONObject.NULL);
        } else {
            out.put(key, value);
        }
    }
}
