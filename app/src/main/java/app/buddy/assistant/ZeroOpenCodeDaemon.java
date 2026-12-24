package app.buddy.assistant;

import android.content.Context;
import android.util.Log;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps a single persistent `opencode serve` loopback daemon warm inside Zero Linux,
 * matching zero-code-standalone's architecture (one 250 MB Bun boot instead of
 * cold-starting OpenCode on every single chat message).
 */
final class ZeroOpenCodeDaemon {
    private static final String TAG = "ZeroOpenCodeDaemon";
    static final int PORT = 4096;
    private static final AtomicBoolean starting = new AtomicBoolean(false);

    private ZeroOpenCodeDaemon() {
    }

    static boolean isListening() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), 180);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void warmUp(Context c) {
        if (c == null) return;
        final Context app = c.getApplicationContext();
        if (!starting.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                if (!Linux.installed(app)) return;
                if (isListening()) return;
                String cmd = "command -v opencode >/dev/null 2>&1 || exit 0; "
                        + "mkdir -p /root/.buddy; "
                        + "if [ -f /root/.buddy/opencode-serve.pid ] && "
                        + "kill -0 \"$(cat /root/.buddy/opencode-serve.pid 2>/dev/null)\" 2>/dev/null; then exit 0; fi; "
                        + "nohup opencode serve --hostname 127.0.0.1 --port " + PORT
                        + " >/root/.buddy/opencode-serve.log 2>&1 </dev/null & "
                        + "echo $! > /root/.buddy/opencode-serve.pid";
                ProcessBuilder pb = Linux.builder(app, "/bin/sh", "-c", cmd);
                pb.redirectErrorStream(true);
                Process p = pb.start();
                p.waitFor(12, java.util.concurrent.TimeUnit.SECONDS);
                Log.i(TAG, "opencode serve warmup dispatched on port " + PORT);
            } catch (Throwable e) {
                Log.w(TAG, "warmup skipped: " + e.getMessage());
            } finally {
                starting.set(false);
            }
        }, "zero-opencode-warmup");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }
}
