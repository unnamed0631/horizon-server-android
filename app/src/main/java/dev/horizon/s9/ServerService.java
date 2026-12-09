package dev.horizon.s9;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps any number of `horizon-server run` supervisors alive as children of one foreground service:
 * Android does not freeze or kill them with the screen off, and the notification tells the truth
 * about each one (Online, Paused, Starting, ...). Nothing starts on its own.
 */
public class ServerService extends Service {
    static final String ACTION_START = "dev.horizon.s9.START";
    static final String ACTION_STOP = "dev.horizon.s9.STOP";
    static final String ACTION_RESTART = "dev.horizon.s9.RESTART";
    static final String ACTION_STOP_ALL = "dev.horizon.s9.STOP_ALL";
    static final String EXTRA_SLUG = "slug";

    private static final String CHANNEL = "server";
    private static final int ID = 1;
    /** How long after Start the card may say Starting before the API must answer. */
    private static final long STARTING_GRACE_MS = 60_000;

    private static final Map<String, Process> PROCESSES = new ConcurrentHashMap<>();
    private static final Map<String, Long> STARTING = new ConcurrentHashMap<>();
    private static final Set<String> RESTARTING = ConcurrentHashMap.newKeySet();
    private static final Set<String> STOP_REQUESTED = ConcurrentHashMap.newKeySet();
    /** A stop is in progress; a start waits for it, so a late cleanup cannot kill the new engine. */
    private static final Set<String> STOPPING = ConcurrentHashMap.newKeySet();

    private PowerManager.WakeLock lock;
    private Thread notifier;
    private volatile boolean watching = true;

    static void start(Context c, String slug) {
        intent(c, ACTION_START, slug);
    }

    static void stop(Context c, String slug) {
        intent(c, ACTION_STOP, slug);
    }

    static void restart(Context c, String slug) {
        intent(c, ACTION_RESTART, slug);
    }

    static void stopAll(Context c) {
        intent(c, ACTION_STOP_ALL, null);
    }

    private static void intent(Context c, String action, String slug) {
        Intent i = new Intent(c, ServerService.class).setAction(action);
        if (slug != null) i.putExtra(EXTRA_SLUG, slug);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    static boolean stopping(String slug) {
        return STOPPING.contains(slug);
    }

    /** A just-requested start the API hasn't answered yet: the card says Starting, not Offline. */
    static boolean starting(String slug) {
        // A start waiting for a stop's cleanup is still "Starting", not "Offline".
        if (STOPPING.contains(slug)) return true;
        Long at = STARTING.get(slug);
        if (at == null) return false;
        if (SystemClock.elapsedRealtime() - at > STARTING_GRACE_MS && !processAlive(slug)) {
            STARTING.remove(slug);
            return false;
        }
        return true;
    }

    static boolean processAlive(String slug) {
        Process p = PROCESSES.get(slug);
        return p != null && p.isAlive();
    }

    static boolean anyRunning() {
        return !PROCESSES.isEmpty() || !STARTING.isEmpty();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.init(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Server", NotificationManager.IMPORTANCE_LOW));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "horizon:server");
        lock.setReferenceCounted(false);
        notifier = new Thread(this::watch, "server-notifier");
        notifier.setDaemon(true);
        notifier.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // No sticky restart: a server never starts because Android woke the app up.
        if (intent == null) {
            if (PROCESSES.isEmpty() && STARTING.isEmpty()) stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_STOP_ALL.equals(action)) {
            for (String name : new ArrayList<>(STARTING.keySet())) STOP_REQUESTED.add(name);
            for (String name : new ArrayList<>(PROCESSES.keySet())) stopServer(name);
            startForeground(ID, notification());
            if (PROCESSES.isEmpty() && STARTING.isEmpty()) stopSelf();
            return START_NOT_STICKY;
        }
        String slug = intent.getStringExtra(EXTRA_SLUG);
        if (slug == null || !Servers.exists(this, slug)) {
            startForeground(ID, notification());
            if (PROCESSES.isEmpty() && STARTING.isEmpty()) stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            startForeground(ID, notification());
            stopServer(slug);
        } else if (ACTION_RESTART.equals(action)) {
            startForeground(ID, notification());
            RESTARTING.add(slug);
            stopServer(slug);
            if (!processAlive(slug)) {
                RESTARTING.remove(slug);
                startServer(slug);
            }
        } else {
            // This adds the slug to STARTING before the notification is built, so it says Starting.
            STOP_REQUESTED.remove(slug);
            startServer(slug);
            startForeground(ID, notification());
        }
        return START_NOT_STICKY;
    }

    private void startServer(String slug) {
        if (processAlive(slug)) return;
        if (STARTING.containsKey(slug)) return;
        STARTING.put(slug, SystemClock.elapsedRealtime());
        // A new run starts clean: whatever the last one said about its exit is history.
        //noinspection ResultOfMethodCallIgnored
        new File(Bin.serverDir(this, slug), ".horizon/last-exit.json").delete();
        new Thread(() -> {
            try {
                long stopDeadline = SystemClock.elapsedRealtime() + 200_000;
                while (STOPPING.contains(slug)
                        && SystemClock.elapsedRealtime() < stopDeadline) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                File dir = Bin.serverDir(this, slug);
                // A supervisor that outlived the app already owns this folder: starting a second
                // one would only produce a lock error.
                if (Api.status(dir) != null) {
                    Log.add(slug, "-- already running; not starting a second copy");
                    STARTING.remove(slug);
                    updateNotification();
                    maybeStopSelf();
                    return;
                }
                // An engine can outlive a killed supervisor (the old app killed it after 30 s).
                // Stop it before the new supervisor opens the same world.
                if (EngineControl.alive(dir)) {
                    Log.add(slug, "-- stopping an engine left by an earlier run");
                    if (!EngineControl.stop(dir)) {
                        Log.add(slug, "!! the old engine did not answer its stop");
                    }
                }
                if (EngineControl.killStragglers(dir)) {
                    Log.add(slug, "-- cleaned up processes left by an earlier run");
                }
                Bin.executable(Bin.server(this));
                Bin.executable(Bin.engine(this));
                // A resource pack on this phone needs a URL players on the LAN can fetch, and the
                // address can have changed since the last start.
                if (Packs.local(this, slug)) {
                    PackServer.ensure(this);
                    Packs.refresh(this, slug);
                }
                Log.add(slug, "-- starting the server");
                ProcessBuilder pb = Bin.serverCommand(this, slug, "run");
                pb.redirectErrorStream(true);
                // The supervisor stops the game cleanly when this app process goes away.
                pb.environment().put("HORIZON_EXIT_WITH_PARENT", "1");
                Process process = pb.start();
                PROCESSES.put(slug, process);
                if (!lock.isHeld()) lock.acquire();
                if (STOP_REQUESTED.remove(slug)) {
                    Log.add(slug, "-- stop arrived while starting: stopping the server");
                    process.destroy();
                }
                updateNotification();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream()))) {
                    for (String line; (line = reader.readLine()) != null; ) {
                        Log.add(slug, line);
                    }
                } catch (Exception ignored) {
                    // The waiter below reports how it ended.
                }
                int code = process.waitFor();
                Log.add(slug, "-- server process exited (" + code + ")");
                PROCESSES.remove(slug, process);
                STARTING.remove(slug);
                updateNotification();
                boolean again = RESTARTING.remove(slug);
                releaseIfIdle();
                if (again) startServer(slug);
                else maybeStopSelf();
            } catch (Exception e) {
                STARTING.remove(slug);
                Log.add(slug, "!! the server process did not start: " + e);
                updateNotification();
                releaseIfIdle();
                maybeStopSelf();
            }
        }, "server-" + slug).start();
    }

    private void stopServer(String slug) {
        Process process = PROCESSES.get(slug);
        // Still in `startServer`'s hands: it sees this on the next check.
        if (process == null && STARTING.containsKey(slug)) STOP_REQUESTED.add(slug);
        File dir = Bin.serverDir(this, slug);
        STOPPING.add(slug);
        new Thread(() -> {
            boolean api = Api.status(dir) != null;
            if (api) {
                // The supervisor saves the world and stops the engine: never SIGKILL it first.
                Log.add(slug, "-- stopping the server");
                if (!Api.post(dir, "/api/v1/stop") && process != null) process.destroy();
            } else if (process != null) {
                // Its signal handler does the same clean stop.
                Log.add(slug, "-- stopping the server");
                process.destroy();
            }
            long deadline = SystemClock.elapsedRealtime() + 180_000;
            if (process != null) {
                while (process.isAlive() && SystemClock.elapsedRealtime() < deadline) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                if (process.isAlive()) {
                    Log.add(slug, "!! the server did not stop in 3 min: killing the supervisor");
                    process.destroyForcibly();
                }
            } else if (api) {
                while (Api.status(dir) != null && SystemClock.elapsedRealtime() < deadline) {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
            }
            // The old app could SIGKILL a supervisor and leave its engine holding the world and
            // the port. Take that engine down through its own control socket.
            if (!api && process == null && EngineControl.alive(dir)) {
                Log.add(slug, "-- an engine outlived its supervisor; stopping it");
                if (!EngineControl.stop(dir)) {
                    Log.add(slug, "!! that engine did not answer its stop");
                }
            }
            // Whatever the supervisor did or didn't do, leave no engine or old supervisor behind.
            if (EngineControl.killStragglers(dir)) {
                Log.add(slug, "-- cleaned up processes left after stopping");
            }
            STOPPING.remove(slug);
            maybeStopSelf();
        }, "server-stop-" + slug).start();
    }

    private void releaseIfIdle() {
        if (PROCESSES.isEmpty() && STARTING.isEmpty() && STOPPING.isEmpty() && lock.isHeld()) {
            lock.release();
        }
    }

    private void maybeStopSelf() {
        if (!PROCESSES.isEmpty() || !STARTING.isEmpty() || !RESTARTING.isEmpty()
                || !STOPPING.isEmpty()) {
            return;
        }
        releaseIfIdle();
        PackServer.stop();
        stopForeground(true);
        stopSelf();
    }

    private void watch() {
        while (watching) {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                return;
            }
            if (PROCESSES.isEmpty()) continue;
            try {
                updateNotification();
            } catch (Exception ignored) {
                // A notification that failed must not stop the servers.
            }
        }
    }

    private void updateNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.notify(ID, notification());
    }

    private Notification notification() {
        List<String> slugs = new ArrayList<>(PROCESSES.keySet());
        String title;
        String text;
        if (slugs.isEmpty()) {
            title = "Horizon";
            if (STARTING.isEmpty()) {
                text = "No server is running";
            } else {
                String first = STARTING.keySet().iterator().next();
                text = Servers.displayName(this, first) + " \u2014 Starting";
            }
        } else {
            StringBuilder out = new StringBuilder();
            for (String slug : slugs) {
                if (out.length() > 0) out.append("  \u00b7  ");
                out.append(Servers.displayName(this, slug)).append(" \u2014 ").append(phrase(slug));
            }
            title = slugs.size() == 1 ? "Horizon server" : "Horizon servers";
            text = out.toString();
        }
        if (text.length() > 120) text = text.substring(0, 119) + "\u2026";

        Intent open = new Intent(this, dev.horizon.s9.ui.HorizonActivity.class);
        open.setAction(Intent.ACTION_MAIN);
        open.addCategory(Intent.CATEGORY_LAUNCHER);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stop = new Intent(this, ServerService.class).setAction(ACTION_STOP_ALL);
        PendingIntent stopIntent = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(content)
                .addAction(new Notification.Action.Builder(null, "Stop all", stopIntent).build());
        return builder.build();
    }

    /** The truth about one server, for the notification: Online, Paused, Starting... */
    private String phrase(String slug) {
        if (starting(slug) && !processAlive(slug)) return "Starting";
        JSONObject status = Api.status(Bin.serverDir(this, slug));
        if (status == null) {
            return processAlive(slug) ? "Starting" : "Offline";
        }
        String phase = status.optString("phase", "");
        JSONObject sample = status.optJSONObject("sample");
        JSONObject game = sample == null ? null : sample.optJSONObject("game");
        if ("running".equals(phase)) {
            if (game == null) return "Starting";
            JSONArray players = game.optJSONArray("players");
            int count = players == null ? 0 : players.length();
            int connections = game.optInt("connections", count);
            if (game.optBoolean("paused", false) && count == 0 && connections == 0) {
                return "Paused (nobody online)";
            }
            return count == 1 ? "Online (1 player)" : "Online (" + count + " players)";
        }
        if ("starting".equals(phase)) return "Starting";
        if ("restarting".equals(phase)) return "Restarting";
        if ("stopping".equals(phase)) return "Stopping";
        if ("offline".equals(phase)) return "Offline";
        return "Offline";
    }

    @Override
    public void onDestroy() {
        watching = false;
        for (Process process : PROCESSES.values()) {
            process.destroy();
        }
        PROCESSES.clear();
        STARTING.clear();
        STOPPING.clear();
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }
}
