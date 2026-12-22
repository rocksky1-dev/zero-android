package app.buddy.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Gemini / ChatGPT-style background task completion notifications for Zero.
 * - If the user is currently looking at Zero (ChatActivity or MainActivity), stays 100% silent.
 * - If Zero is minimized or closed when an AI reply or task finishes, posts a clean notification
 *   with the chat title + reply preview that opens that exact chat on tap.
 */
final class ZeroReplyNotify {
    private static final String CHANNEL = "zero_replies";
    private static final int BASE_ID = 4400;

    private ZeroReplyNotify() {
    }

    static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, "Replies & finished tasks", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Notifies when Zero finishes a task or reply while the app is in the background.");
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
    }

    static void notifyFinished(Context c, Sessions.Session ses) {
        if (c == null) return;
        // User is actively inside Zero — do NOT spam a notification!
        if (ChatActivity.shown || MainActivity.shown) return;
        try {
            ensureChannel(c);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;

            String title = (ses != null && ses.title != null && !ses.title.trim().isEmpty())
                    ? ses.title.trim() : "Zero";
            String body = lastReplyPreview(ses);

            Intent open = new Intent(c, ChatActivity.class);
            if (ses != null && ses.id != null) open.putExtra("id", ses.id);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            int reqCode = (ses != null && ses.id != null) ? (ses.id.hashCode() & 0x7FFF) : 1;
            PendingIntent pi = PendingIntent.getActivity(
                    c, reqCode, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

            Notification.Builder b = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_launcher_monochrome)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setContentIntent(pi);

            nm.notify(BASE_ID + (reqCode % 50), b.build());
        } catch (Throwable ignored) {
            // Notification permission off or unavailable — fail silently.
        }
    }

    private static String lastReplyPreview(Sessions.Session ses) {
        if (ses == null || ses.messages == null) return "Task done — tap to view.";
        for (int i = ses.messages.size() - 1; i >= 0; i--) {
            Sessions.Msg m = ses.messages.get(i);
            if (m == null) continue;
            if (m.kind == Bubble.Kind.USER) break;
            if (m.kind == Bubble.Kind.AGENT && m.text != null) {
                String clean = m.text.replaceAll("\\s+", " ").trim();
                if (!clean.isEmpty()) {
                    return clean.length() > 140 ? clean.substring(0, 140) + "…" : clean;
                }
            }
        }
        return "Done — tap to open your chat.";
    }
}
