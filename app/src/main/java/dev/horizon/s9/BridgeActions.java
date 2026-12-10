package dev.horizon.s9;

import android.content.Context;

import org.json.JSONObject;

final class BridgeActions {
    private BridgeActions() {}

    static Object run(Context c, String method, JSONObject args) throws Exception {
        switch (method) {
            case "createServer": {
                String name = args.getString("name");
                int port = args.optInt("port", Servers.suggestedPort(c));
                int memory = args.optInt("memoryMb", Memory.defaultMb(c));
                String world = args.optString("world", "world");
                JSONObject config = args.optJSONObject("config");
                String slug = Servers.unique(c, Servers.slugify(name));
                Setup.createServer(c, slug, name, port, Servers.suggestedPanelPort(c), world, memory);
                if (config != null) {
                    try {
                        config.put("port", port);
                        config.put("memoryMb", memory);
                        ConfigWriter.save(c, slug, config);
                    } catch (Exception e) {
                        Servers.delete(c, slug);
                        throw e;
                    }
                }
                return json("slug", slug);
            }
            case "renameServer":
                Servers.setDisplayName(c, args.getString("slug"), args.getString("name"));
                return null;
            case "deleteServer":
                Servers.delete(c, args.getString("slug"));
                return null;
            case "start":
                ServerService.start(c, args.getString("slug"));
                return null;
            case "stop":
                ServerService.stop(c, args.getString("slug"));
                return null;
            case "restart":
                ServerService.restart(c, args.getString("slug"));
                return null;
            case "sendCommand":
                Commands.send(c, args.getString("slug"), args.getString("command"));
                return null;
            case "saveConfig":
                ConfigWriter.save(c, args.getString("slug"), args.getJSONObject("config"));
                return null;
            case "downloadGameFiles":
                Versions.select(c, args.getString("version"));
                Setup.downloadNow(c);
                return null;
            case "selectVersion":
                Versions.select(c, args.getString("version"));
                return null;
            case "retrySetup":
                Setup.retry(c);
                return null;
            case "cancelSetup":
                Setup.cancel();
                return null;
            case "openUrl":
                Open.url(c, args.getString("url"));
                return null;
            case "getTheme":
                return c.getSharedPreferences("horizon-ui", Context.MODE_PRIVATE)
                        .getInt("theme", 0);
            case "setTheme":
                c.getSharedPreferences("horizon-ui", Context.MODE_PRIVATE)
                        .edit()
                        .putInt("theme", args.optInt("mode", 0))
                        .commit();
                return null;
            case "createBackup":
                Backups.create(c, args.getString("slug"));
                return null;
            case "restoreBackup":
                Backups.restore(c, args.getString("slug"), args.getString("name"));
                return null;
            case "deleteBackup":
                Backups.delete(c, args.getString("slug"), args.getString("name"));
                return null;
            case "deletePath":
                FileOps.delete(c, args.getString("slug"), args.getString("path"));
                return null;
            case "renamePath":
                FileOps.rename(c, args.getString("slug"), args.getString("path"),
                        args.getString("name"));
                return null;
            case "importFile":
                FileOps.importInto(c, args.getString("slug"), args.getString("path"),
                        args.optString("dir", ""));
                return null;
            case "installMod":
                Mods.install(c, args.getString("slug"), args.getJSONObject("project"));
                return null;
            case "removeMod":
                Mods.remove(c, args.getString("slug"), args.getString("id"),
                        args.optString("source", ""));
                return null;
            case "importMod":
                Mods.importFile(c, args.getString("slug"), args.getString("path"));
                return null;
            case "importPack":
                Packs.importFile(c, args.getString("slug"), args.getString("path"));
                return null;
            case "clearPack":
                Packs.clear(c, args.getString("slug"));
                return null;
            default:
                throw new IllegalArgumentException("unknown method: " + method);
        }
    }

    static JSONObject json(String key, Object value) throws Exception {
        JSONObject out = new JSONObject();
        out.put(key, value);
        return out;
    }
}
