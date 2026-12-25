package app.buddy.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Keeps Zero's active AI/agent tasks alive when the user minimizes the app, switches apps,
 * or locks the screen. Starts only while a chat task is running and stops automatically
 * once all tasks finish (zero idle battery drain).
 */
public final class ZeroWorkService extends Service {
    private static final String CHANNEL = "zero_bg_work";
    private static final int NOTIF_ID = 4401;
    private static final String ACTION_STOP = "app.buddy.assistant.STOP_BG_WORK";
    private static final String ACTION_SYNC = "app.buddy.assistant.SYNC_BG_WORK";
    private static final long MAX_LOCK_MS = 45 * 60_000L;

    private PowerManager.WakeLock wakeLock;

    static void sync(Context c, int runningCount, String subtitle) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        try {
            if (runningCount > 0) {
                Intent i = new Intent(app, ZeroWorkService.class)
                        .setAction(ACTION_SYNC)
                        .putExtra("count", runningCount)
                        .putExtra("sub", subtitle == null ? "" : subtitle);
                if (Build.VERSION.SDK_INT >= 26) {
                    app.startForegroundService(i);
                } else {
                    app.startService(i);
                }
            } else {
                app.stopService(new Intent(app, ZeroWorkService.class));
            }
        } catch (Throwable ignored) {
            // Android 12+ may restrict starting FGS when already in background without exemption
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            try { ChatHub.get(this).stopAll(); } catch (Throwable ignored) {}
            releaseLock();
            stopSelf();
            return START_NOT_STICKY;
        }
        int count = intent != null ? Math.max(1, intent.getIntExtra("count", 1)) : 1;
        String sub = intent != null ? intent.getStringExtra("sub") : null;
        if (sub == null || sub.trim().isEmpty()) {
            sub = count == 1 ? "Working on your task in background…" : (count + " tasks running in background…");
        }
        try {
            ensureChannel();
            Notification n = buildNotification(count, sub.trim());
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable ignored) {
            stopSelf();
            return START_NOT_STICKY;
        }
        acquireLock();
        return START_STICKY;
    }

    private void ensureChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Background tasks", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Keeps Zero running your active tasks when you leave the app.");
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(int count, String sub) {
        PendingIntent open = PendingIntent.getActivity(this, 41,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 42,
                new Intent(this, ZeroWorkService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String title = count == 1 ? "Zero is working" : ("Zero is running " + count + " tasks");
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(sub)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
    }

    private void acquireLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Zero::BackgroundTask");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(MAX_LOCK_MS);
            }
        } catch (Throwable ignored) {}
    }

    private void releaseLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
    }

    @Override
    public void onDestroy() {
        releaseLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
