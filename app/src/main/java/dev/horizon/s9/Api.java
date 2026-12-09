package dev.horizon.s9;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * A server's control API: its address and token from {@code .horizon/api.json}, written by the
 * supervisor while it runs. One server, one file, so any number of servers can run side by side.
 */
final class Api {
    private Api() {}

    static final class Endpoint {
        final String address;
        final String token;

        Endpoint(String address, String token) {
            this.address = address;
            this.token = token;
        }
    }

    static Endpoint endpoint(File serverDir) {
        String text = Toml.read(new File(serverDir, ".horizon/api.json"));
        if (text.isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(text);
            String address = json.optString("address", "");
            if (address.isEmpty()) return null;
            return new Endpoint(address, json.optString("token", ""));
        } catch (Exception e) {
            return null;
        }
    }

    static JSONObject get(File serverDir, String path) {
        Endpoint endpoint = endpoint(serverDir);
        if (endpoint == null) return null;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + endpoint.address + path).openConnection();
            c.setConnectTimeout(700);
            c.setReadTimeout(1400);
            c.setRequestProperty("Authorization", "Bearer " + endpoint.token);
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return null;
            StringBuilder body = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) body.append(line);
            }
            return new JSONObject(body.toString());
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** The supervisor's status, or null when it isn't answering. */
    static JSONObject status(File serverDir) {
        return get(serverDir, "/api/v1/status");
    }

    /** The newest sample; status already carries it, this is for the graph-friendly form. */
    static JSONObject latest(File serverDir) {
        JSONObject status = status(serverDir);
        return status == null ? null : status.optJSONObject("sample");
    }

    /** A POST to a route; true when it answered 200. Used for stop and restart. */
    static boolean post(File serverDir, String path) {
        Endpoint endpoint = endpoint(serverDir);
        if (endpoint == null) return false;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://" + endpoint.address + path).openConnection();
            c.setConnectTimeout(700);
            c.setReadTimeout(3000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.setRequestProperty("Authorization", "Bearer " + endpoint.token);
            c.setRequestProperty("Content-Length", "0");
            return c.getResponseCode() == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** The last ten minutes of samples, one a second: TPS, MSPT, players, RAM and CPU. */
    static JSONObject metrics(File serverDir) {
        return get(serverDir, "/api/v1/metrics");
    }

    static int port(String address) {
        int colon = address.lastIndexOf(':');
        if (colon < 0) return -1;
        try {
            return Integer.parseInt(address.substring(colon + 1));
        } catch (Exception e) {
            return -1;
        }
    }


}
