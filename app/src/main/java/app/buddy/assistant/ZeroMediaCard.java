package app.buddy.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Rich inline chat media card renderer for Zero:
 * - Images: direct crisp preview + Download button (saves to Downloads/Zero)
 * - Videos: direct thumbnail frame preview + Play button + Download button
 * - Audio: inline Play/Pause player + file name/size + Download button
 * - Any file: clean pill card + Download button
 */
final class ZeroMediaCard {
    private static MediaPlayer activePlayer;
    private static TextView activePlayBtn;

    static View build(Context c, File file, Runnable onOpen) {
        if (file == null || !file.exists()) return null;
        String name = file.getName();
        String low = name.toLowerCase(Locale.ROOT);
        if (isImage(low)) return buildImageCard(c, file, name, onOpen);
        if (isVideo(low)) return buildVideoCard(c, file, name, onOpen);
        if (isAudio(low)) return buildAudioCard(c, file, name);
        return buildGenericCard(c, file, name, onOpen);
    }

    static boolean isMedia(File f) {
        if (f == null || !f.exists()) return false;
        String low = f.getName().toLowerCase(Locale.ROOT);
        return isImage(low) || isVideo(low) || isAudio(low);
    }

    private static boolean isImage(String low) {
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".webp") || low.endsWith(".gif");
    }

    private static boolean isVideo(String low) {
        return low.endsWith(".mp4") || low.endsWith(".mov") || low.endsWith(".webm")
                || low.endsWith(".mkv") || low.endsWith(".3gp");
    }

    private static boolean isAudio(String low) {
        return low.endsWith(".mp3") || low.endsWith(".wav") || low.endsWith(".ogg")
                || low.endsWith(".m4a") || low.endsWith(".aac");
    }

    private static View buildImageCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setAdjustViewBounds(true);
        Bitmap bmp = decodeSampled(file, 900);
        if (bmp != null) iv.setImageBitmap(bmp);
        iv.setOnClickListener(v -> { if (onOpen != null) onOpen.run(); });
        FrameLayout frame = new FrameLayout(c);
        frame.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(c, 220)));
        card.addView(frame);
        card.addView(footerRow(c, file, name));
        return card;
    }

    private static View buildVideoCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        FrameLayout frame = new FrameLayout(c);
        ImageView thumb = new ImageView(c);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(Color.parseColor("#0F172A"));
        Bitmap bmp = extractVideoFrame(file);
        if (bmp != null) thumb.setImageBitmap(bmp);
        frame.addView(thumb, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(c, 210)));

        TextView play = new TextView(c);
        play.setText("▶");
        play.setTextSize(26);
        play.setTextColor(Color.WHITE);
        play.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable();
        pb.setShape(GradientDrawable.OVAL);
        pb.setColor(0xBB0B1636);
        pb.setStroke(dp(c, 2), 0xDDFFFFFF);
        play.setBackground(pb);
        frame.addView(play, new FrameLayout.LayoutParams(dp(c, 58), dp(c, 58), Gravity.CENTER));
        frame.setOnClickListener(v -> { if (onOpen != null) onOpen.run(); });

        card.addView(frame);
        card.addView(footerRow(c, file, name));
        return card;
    }

    private static View buildAudioCard(Context c, File file, String name) {
        LinearLayout card = cardWrap(c);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));

        final TextView playBtn = new TextView(c);
        playBtn.setText("▶");
        playBtn.setTextSize(16);
        playBtn.setTextColor(Color.WHITE);
        playBtn.setGravity(Gravity.CENTER);
        GradientDrawable pb = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF2563EB, 0xFF7C3AED});
        pb.setShape(GradientDrawable.OVAL);
        playBtn.setBackground(pb);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42));
        pp.setMarginEnd(dp(c, 12));
        row.addView(playBtn, pp);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView tvName = new TextView(c);
        tvName.setText(name);
        tvName.setTextSize(13.5f);
        tvName.setTextColor(Color.parseColor("#0B1636"));
        tvName.setTypeface(Ui.sans(c, 600));
        tvName.setSingleLine(true);
        info.addView(tvName);

        TextView tvSize = new TextView(c);
        tvSize.setText("Audio • " + ZeroLocalModels.formatBytes(file.length()));
        tvSize.setTextSize(11.5f);
        tvSize.setTextColor(Color.parseColor("#546489"));
        info.addView(tvSize);
        row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(makeDownloadBtn(c, file));

        playBtn.setOnClickListener(v -> toggleAudio(c, file, playBtn));
        card.addView(row);
        return card;
    }

    private static View buildGenericCard(Context c, File file, String name, Runnable onOpen) {
        LinearLayout card = cardWrap(c);
        card.addView(footerRow(c, file, name));
        card.setOnClickListener(v -> { if (onOpen != null) onOpen.run(); });
        return card;
    }

    private static LinearLayout cardWrap(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F5F9FF"));
        bg.setCornerRadius(dp(c, 16));
        bg.setStroke(dp(c, 1), Color.parseColor("#D6E4FF"));
        card.setBackground(bg);
        card.setClipToOutline(true);
        return card;
    }

    private static LinearLayout footerRow(Context c, File file, String name) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 12), dp(c, 8), dp(c, 10), dp(c, 8));

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView fn = new TextView(c);
        fn.setText(name);
        fn.setTextSize(12.5f);
        fn.setTextColor(Color.parseColor("#0B1636"));
        fn.setTypeface(Ui.sans(c, 600));
        fn.setSingleLine(true);
        info.addView(fn);

        TextView sz = new TextView(c);
        sz.setText(ZeroLocalModels.formatBytes(file.length()));
        sz.setTextSize(11);
        sz.setTextColor(Color.parseColor("#546489"));
        info.addView(sz);
        row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(makeDownloadBtn(c, file));
        return row;
    }

    private static TextView makeDownloadBtn(Context c, File file) {
        TextView dl = new TextView(c);
        dl.setText("⬇ Save");
        dl.setTextSize(12);
        dl.setTextColor(Color.WHITE);
        dl.setTypeface(Ui.sans(c, 600));
        dl.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1A7CFF"));
        bg.setCornerRadius(dp(c, 99));
        dl.setBackground(bg);
        dl.setOnClickListener(v -> saveToDownloads(c, file));
        return dl;
    }

    private static void toggleAudio(Context c, File file, TextView btn) {
        try {
            if (activePlayer != null && activePlayBtn == btn && activePlayer.isPlaying()) {
                activePlayer.pause();
                btn.setText("▶");
                return;
            }
            if (activePlayer != null) {
                try { activePlayer.stop(); activePlayer.release(); } catch (Throwable ignored) {}
                if (activePlayBtn != null) activePlayBtn.setText("▶");
                activePlayer = null;
            }
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnCompletionListener(m -> {
                btn.setText("▶");
                m.release();
                if (activePlayer == m) activePlayer = null;
            });
            mp.prepare();
            mp.start();
            activePlayer = mp;
            activePlayBtn = btn;
            btn.setText("⏸");
        } catch (Throwable e) {
            Toast.makeText(c, "Cannot play audio: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    static void saveToDownloads(Context c, File file) {
        new Thread(() -> {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, file.getName());
                cv.put(MediaStore.Downloads.MIME_TYPE, guessMime(file.getName()));
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zero");
                Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IllegalStateException("MediaStore unavailable");
                try (FileInputStream in = new FileInputStream(file);
                     OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                    out.flush();
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        Toast.makeText(c, "Saved to Downloads/Zero/" + file.getName(), Toast.LENGTH_LONG).show());
            } catch (Throwable e) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        Toast.makeText(c, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "zero-media-save").start();
    }

    private static String guessMime(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if (low.endsWith(".png")) return "image/png";
        if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
        if (low.endsWith(".webp")) return "image/webp";
        if (low.endsWith(".gif")) return "image/gif";
        if (low.endsWith(".mp4")) return "video/mp4";
        if (low.endsWith(".webm")) return "video/webm";
        if (low.endsWith(".mp3")) return "audio/mpeg";
        if (low.endsWith(".wav")) return "audio/wav";
        if (low.endsWith(".ogg")) return "audio/ogg";
        if (low.endsWith(".m4a")) return "audio/mp4";
        if (low.endsWith(".zip")) return "application/zip";
        return "application/octet-stream";
    }

    private static Bitmap decodeSampled(File f, int maxPx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (Math.max(o.outWidth / s, o.outHeight / s) > maxPx) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap extractVideoFrame(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            return r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try { r.release(); } catch (Throwable ignored) {}
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
