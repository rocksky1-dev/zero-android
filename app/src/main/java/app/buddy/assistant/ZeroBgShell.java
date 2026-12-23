package app.buddy.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Background Linux shell runner with automatic AI wake-up notification.
 * Lets the AI start long terminal jobs (builds, downloads, ffmpeg renders, installs),
 * end its turn to save credits, and wake up automatically with exit code + output
 * the moment the job completes (without interrupting any active turn).
 */
final class ZeroBgShell {
    private static final String CHANNEL = "zero_bg_shell";
    private static final int MAX_OUTPUT_CHARS = 8000;
    private static final int MAX_WAIT_MINUTES = 60;
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
    private static final Map<String, Job> JOBS = new ConcurrentHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static final class Job {
        final String id;
        final String chatId;
        final String command;
        final String label;
        final long startedAt;
        volatile long finishedAt;
        volatile int exitCode = -999;
        volatile boolean running = true;
        volatile boolean cancelled;
        volatile Process process;
        final StringBuilder output = new StringBuilder();

        Job(String id, String chatId, String command, String label) {
            this.id = id;
            this.chatId = chatId;
            this.command = command;
            this.label = label;
            this.startedAt = System.currentTimeMillis();
        }

        synchronized void append(String chunk) {
            if (chunk == null || chunk.isEmpty()) return;
            output.append(chunk);
            if (output.length() > MAX_OUTPUT_CHARS) {
                output.delete(0, output.length() - MAX_OUTPUT_CHARS);
            }
        }

        synchronized String tail(int maxChars) {
            if (output.length() <= maxChars) return output.toString();
            return output.substring(output.length() - maxChars);
        }

        long elapsedMs() {
            return (finishedAt > 0 ? finishedAt : System.currentTimeMillis()) - startedAt;
        }
    }

    private ZeroBgShell() {
    }

    static String call(Context c, String chatId, JSONObject args) {
        if (c == null) return "Context unavailable.";
        Context app = c.getApplicationContext();
        String action = args == null ? "start" : args.optString("action", "start").trim().toLowerCase(Locale.ROOT);
        switch (action) {
            case "status":
                return status(args == null ? "" : args.optString("id", "").trim());
            case "list":
                return list(chatId);
            case "cancel":
            case "kill":
            case "stop":
                return cancel(args == null ? "" : args.optString("id", "").trim());
            case "start":
            default: {
                String cmd = args == null ? "" : args.optString("command", "").trim();
                if (cmd.isEmpty()) return "Missing required parameter: command";
                if (!Linux.installed(app)) {
                    return "Linux environment is not installed yet. Open Settings or turn on Linux tools first.";
                }
                int timeoutSec = args.optInt("timeout_s", 1800);
                String label = args.optString("label", "").trim();
                return start(app, chatId == null ? "" : chatId, cmd, timeoutSec, label);
            }
        }
    }

    private static String start(Context app, String chatId, String cmd, int timeoutSec, String label) {
        String id = "bg-" + NEXT_ID.getAndIncrement();
        String shortLabel = !label.isEmpty() ? label : shortCmd(cmd, 48);
        Job job = new Job(id, chatId, cmd, shortLabel);
        JOBS.put(id, job);

        int clampedSec = Math.max(10, Math.min(timeoutSec <= 0 ? 1800 : timeoutSec, MAX_WAIT_MINUTES * 60));

        Thread worker = new Thread(() -> runJob(app, job, clampedSec), "zero-bg-shell-" + id);
        worker.setDaemon(true);
        worker.start();

        return "Started background shell job " + id + " (" + shortLabel + ", timeout " + clampedSec + "s).\n"
                + "You can end your turn now to save credits — Zero will send a System notification and wake you up automatically when it finishes.";
    }

    private static void runJob(Context app, Job job, int timeoutSec) {
        int code = -1;
        boolean timedOut = false;
        try {
            ProcessBuilder pb = Linux.builder(app, "/bin/sh", "-c", job.command);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            job.process = p;

            Thread drainer = new Thread(() -> {
                try (InputStream in = p.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        job.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    }
                } catch (Throwable ignored) {
                }
            }, "zero-bg-drain-" + job.id);
            drainer.setDaemon(true);
            drainer.start();

            boolean finished = p.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!finished) {
                timedOut = true;
                try { p.destroyForcibly(); } catch (Throwable ignored) {}
                job.append("\n[Timed out after " + timeoutSec + "s]");
                code = 124;
            } else {
                code = p.exitValue();
            }
            try { drainer.join(2000); } catch (InterruptedException ignored) {}
        } catch (Throwable t) {
            job.append("\n[Error: " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()) + "]");
            code = -1;
        } finally {
            job.exitCode = code;
            job.finishedAt = System.currentTimeMillis();
            job.running = false;
            job.process = null;
        }

        if (job.cancelled) {
            postSystemNotification(app, job, "Cancelled · " + formatDur(job.elapsedMs()));
            return;
        }

        String statusTag = timedOut ? "timeout" : ("exit " + code);
        String dur = formatDur(job.elapsedMs());
        String shown = "System: Background shell · " + job.label + "  [" + statusTag + " · " + dur + "]";
        String tail = job.tail(3500).trim();
        String wakePrompt = "[SYSTEM NOTIFICATION — BACKGROUND SHELL COMPLETED]\n"
                + "Job ID: " + job.id + "\n"
                + "Command: " + job.command + "\n"
                + "Status: " + statusTag + " (elapsed " + dur + ")\n"
                + (tail.isEmpty() ? "(no output)" : "Output (tail):\n```\n" + tail + "\n```")
                + "\nContinue the task seamlessly based on this result.";

        postSystemNotification(app, job, statusTag + " · " + dur);
        scheduleWakeUp(app, job.chatId, shown, wakePrompt, 0);
    }

    private static void scheduleWakeUp(Context app, String chatId, String shown, String wakePrompt, int attempt) {
        if (chatId == null || chatId.isEmpty()) return;
        if (attempt > 240) return; // up to ~6 minutes waiting for an active turn to finish
        MAIN.post(() -> {
            String res = ChatHub.get(app).sendBgShellDone(chatId, shown, wakePrompt);
            if ("busy".equals(res)) {
                MAIN.postDelayed(() -> scheduleWakeUp(app, chatId, shown, wakePrompt, attempt + 1), 1500L);
            }
        });
    }

    private static void postSystemNotification(Context app, Job job, String status) {
        try {
            NotificationManager nm = app.getSystemService(NotificationManager.class);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Background Shell", NotificationManager.IMPORTANCE_LOW));
            Notification n = new Notification.Builder(app, CHANNEL)
                    .setSmallIcon(R.drawable.ic_launcher_monochrome)
                    .setContentTitle("Background shell · " + status)
                    .setContentText(job.label)
                    .setAutoCancel(true)
                    .build();
            nm.notify(8800 + Math.abs(job.id.hashCode() % 1000), n);
        } catch (Throwable ignored) {
        }
    }

    private static String status(String id) {
        if (id.isEmpty()) return "Missing parameter: id";
        Job j = JOBS.get(id);
        if (j == null) return "No background job found with id: " + id;
        String state = j.running ? "running (" + formatDur(j.elapsedMs()) + ")"
                : (j.cancelled ? "cancelled" : "done (exit " + j.exitCode + ", " + formatDur(j.elapsedMs()) + ")");
        String tail = j.tail(2500).trim();
        return "Job " + j.id + ": " + state + "\nCommand: " + j.command
                + (tail.isEmpty() ? "" : "\nOutput (tail):\n" + tail);
    }

    private static String list(String chatId) {
        List<String> lines = new ArrayList<>();
        for (Job j : JOBS.values()) {
            if (chatId != null && !chatId.isEmpty() && !chatId.equals(j.chatId)) continue;
            String state = j.running ? "running · " + formatDur(j.elapsedMs())
                    : (j.cancelled ? "cancelled" : "exit " + j.exitCode + " · " + formatDur(j.elapsedMs()));
            lines.add(j.id + " [" + state + "] — " + j.label);
        }
        if (lines.isEmpty()) return "No background shell jobs in this chat.";
        return String.join("\n", lines);
    }

    private static String cancel(String id) {
        if (id.isEmpty()) return "Missing parameter: id";
        Job j = JOBS.get(id);
        if (j == null) return "No background job found with id: " + id;
        if (!j.running) return "Job " + id + " already finished (exit " + j.exitCode + ").";
        j.cancelled = true;
        Process p = j.process;
        if (p != null) {
            try { p.destroyForcibly(); } catch (Throwable ignored) {}
        }
        return "Cancelled background job " + id + ".";
    }

    private static String shortCmd(String cmd, int max) {
        String one = cmd.replaceAll("\\s+", " ").trim();
        if (one.length() <= max) return one;
        return one.substring(0, max - 1) + "…";
    }

    private static String formatDur(long ms) {
        long s = Math.max(0, ms / 1000L);
        if (s < 60) return s + "s";
        long m = s / 60;
        long r = s % 60;
        if (m < 60) return m + "m " + r + "s";
        long h = m / 60;
        return h + "h " + (m % 60) + "m";
    }
}
