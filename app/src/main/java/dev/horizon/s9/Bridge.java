package dev.horizon.s9;

import android.content.Context;

import org.json.JSONObject;

public final class Bridge {
    private static Context context;

    private Bridge() {}

    public static void install(Context appContext) {
        context = appContext;
        Log.init(appContext);
        Servers.migrate(appContext);
    }

    public static void startSetup() {
        Context appContext = context();
        new Thread(() -> Setup.ensure(appContext), "setup").start();
    }

    static Context context() {
        if (context == null) {
            throw new IllegalStateException("Bridge.install was not called");
        }
        return context;
    }

    public static String appState() {
        return envelope(() -> BridgeJson.appState(context()));
    }

    public static String serverState(String slug) {
        return envelope(() -> BridgeJson.serverState(context(), slug));
    }

    public static String config(String slug) {
        return envelope(() -> BridgeJson.config(context(), slug));
    }

    public static String backups(String slug) {
        return envelope(() -> BridgeJson.backups(context(), slug));
    }

    public static String files(String slug, String path) {
        return envelope(() -> BridgeJson.files(context(), slug, path));
    }

    public static String readFile(String slug, String path) {
        return envelope(() -> BridgeJson.readFile(context(), slug, path));
    }

    public static String installedMods(String slug) {
        return envelope(() -> BridgeJson.installedMods(context(), slug));
    }

    public static String searchMods(String slug, String query, String source, String kind, int offset) {
        return envelope(() -> BridgeJson.searchMods(context(), slug, query, source, kind, offset));
    }

    public static String registryMods(String slug, String query) {
        return envelope(() -> BridgeJson.registryMods(context(), slug, query));
    }

    public static String logs(String slug, long since) {
        return envelope(() -> {
            Log.load(context(), slug, 1500);
            return Log.batch(slug, since);
        });
    }

    public static String metrics(String slug) {
        return envelope(() -> BridgeJson.metrics(context(), slug));
    }

    public static String storage(String slug) {
        return envelope(() -> BridgeJson.storage(context(), slug));
    }

    public static String call(String method, String argsJson) {
        return envelope(() -> BridgeActions.run(
                context(), method, new JSONObject(argsJson == null ? "{}" : argsJson)));
    }

    static String envelope(Payload payload) {
        JSONObject out = new JSONObject();
        try {
            Object value = payload.value();
            out.put("ok", true);
            out.put("error", "");
            out.put("value", value == null ? JSONObject.NULL : value);
        } catch (Throwable error) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(error.getMessage() != null ? error.getMessage() : error));
                out.put("value", JSONObject.NULL);
            } catch (Exception ignored) {
                return "{\"ok\":false,\"error\":\"json error\",\"value\":null}";
            }
        }
        return out.toString();
    }

    interface Payload {
        Object value() throws Exception;
    }
}
