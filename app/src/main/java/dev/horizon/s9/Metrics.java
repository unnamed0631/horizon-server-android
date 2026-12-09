package dev.horizon.s9;

import org.json.JSONArray;
import org.json.JSONObject;

/** The supervisor's `/api/v1/metrics` samples: one a second, the last ten minutes. */
final class Metrics {
    long[] times = new long[0];
    float[] tps = new float[0];
    float[] mspt = new float[0];
    float[] msptP95 = new float[0];
    float[] players = new float[0];
    float[] ramMb = new float[0];
    float[] cpu = new float[0];

    private Metrics() {}

    static Metrics parse(JSONObject json) {
        Metrics metrics = new Metrics();
        if (json == null) return metrics;
        JSONArray samples = json.optJSONArray("samples");
        if (samples == null || samples.length() == 0) return metrics;
        int n = samples.length();
        metrics.times = new long[n];
        metrics.tps = new float[n];
        metrics.mspt = new float[n];
        metrics.msptP95 = new float[n];
        metrics.players = new float[n];
        metrics.ramMb = new float[n];
        metrics.cpu = new float[n];
        for (int i = 0; i < n; i++) {
            JSONObject sample = samples.optJSONObject(i);
            if (sample == null) {
                metrics.times[i] = i == 0 ? 0 : metrics.times[i - 1];
                metrics.tps[i] = Float.NaN;
                metrics.mspt[i] = Float.NaN;
                metrics.msptP95[i] = Float.NaN;
                metrics.players[i] = Float.NaN;
                metrics.ramMb[i] = Float.NaN;
                metrics.cpu[i] = Float.NaN;
                continue;
            }
            metrics.times[i] = sample.optLong("t", i == 0 ? 0 : metrics.times[i - 1]);
            metrics.tps[i] = number(sample, "tps");
            metrics.mspt[i] = number(sample, "mspt");
            metrics.msptP95[i] = number(sample, "mspt_p95");
            metrics.players[i] = number(sample, "players");
            long rss = sample.isNull("rss_bytes") ? 0 : sample.optLong("rss_bytes", 0);
            metrics.ramMb[i] = rss > 0 ? rss / 1048576f : Float.NaN;
            metrics.cpu[i] = number(sample, "cpu_percent");
        }
        return metrics;
    }

    private static float number(JSONObject object, String key) {
        if (object.isNull(key)) return Float.NaN;
        double value = object.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? Float.NaN : (float) value;
    }

    int count() {
        return times.length;
    }

    float last(float[] values) {
        for (int i = values.length - 1; i >= 0; i--) {
            if (!Float.isNaN(values[i])) return values[i];
        }
        return Float.NaN;
    }

    float max(float[] values) {
        float max = Float.NaN;
        for (float value : values) {
            if (Float.isNaN(value)) continue;
            if (Float.isNaN(max) || value > max) max = value;
        }
        return max;
    }

    long windowSeconds() {
        if (times.length < 2) return 0;
        return Math.max(0, times[times.length - 1] - times[0]);
    }
}
