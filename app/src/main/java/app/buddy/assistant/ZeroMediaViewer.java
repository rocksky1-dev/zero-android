package app.buddy.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * In-built Zero Media Viewer & Photo Editor:
 *  - Photo: pinch-zoom viewer + Save + Share + Pencil button opening live editor
 *    (Brightness, Contrast, Saturation, Warmth/Punch, Add Text overlay with color & position,
 *     Reset, Save Edited PNG to Pictures/Zero).
 *  - Video: built-in VideoView + MediaController + Save + Share + Pencil (edit video frame).
 *  - Audio: built-in MediaPlayer sheet + Play/Pause + SeekBar + timer + Save + Share.
 */
final class ZeroMediaViewer {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ZeroMediaViewer() {
    }

    static boolean canHandle(String fileName) {
        if (fileName == null) return false;
        String low = fileName.toLowerCase(Locale.ROOT);
        return isImage(low) || isVideo(low) || isAudio(low);
    }

    static boolean isImage(String low) {
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".webp") || low.endsWith(".gif") || low.endsWith(".bmp");
    }

    static boolean isVideo(String low) {
        return low.endsWith(".mp4") || low.endsWith(".mov") || low.endsWith(".webm")
                || low.endsWith(".mkv") || low.endsWith(".3gp");
    }

    static boolean isAudio(String low) {
        return low.endsWith(".mp3") || low.endsWith(".wav") || low.endsWith(".ogg")
                || low.endsWith(".m4a") || low.endsWith(".aac") || low.endsWith(".flac");
    }

    static boolean open(Context c, File file, Uri shareUri) {
        if (!(c instanceof Activity) || file == null || !file.isFile()) return false;
        Activity a = (Activity) c;
        String low = file.getName().toLowerCase(Locale.ROOT);
        if (isImage(low)) {
            showPhoto(a, file, shareUri, null);
            return true;
        }
        if (isVideo(low)) {
            showVideo(a, file, shareUri);
            return true;
        }
        if (isAudio(low)) {
            showAudio(a, file, shareUri);
            return true;
        }
        return false;
    }

    /** Full-screen zoomable photo viewer with inline Pencil editor. */
    static void showPhoto(Activity a, File file, Uri shareUri, Bitmap preloaded) {
        Bitmap bm = preloaded != null ? preloaded : decodeFit(file, 2048);
        if (bm == null) {
            Toast.makeText(a, "Could not open image.", Toast.LENGTH_SHORT).show();
            return;
        }

        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0xFF090D16));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF090D16);

        // Top toolbar
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(a, 10), dp(a, 14), dp(a, 10), dp(a, 10));
        top.setBackgroundColor(0xCC0F172A);

        ImageButton closeBtn = barIcon(a, R.drawable.ms_close, 0xFFF8FAFC);
        closeBtn.setOnClickListener(v -> d.dismiss());
        top.addView(closeBtn, sq(a, 40));

        TextView titleTv = new TextView(a);
        titleTv.setText(file.getName());
        titleTv.setTextColor(0xFFF8FAFC);
        titleTv.setTextSize(14);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleTv.setPadding(dp(a, 8), 0, dp(a, 8), 0);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView editBtn = pillBtn(a, "✎ Edit", 0xFF2563EB, 0xFFFFFFFF);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.setMarginEnd(dp(a, 6));
        top.addView(editBtn, ep);

        TextView saveBtn = pillBtn(a, "Save", 0x28FFFFFF, 0xFFFFFFFF);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginEnd(dp(a, 6));
        top.addView(saveBtn, sp);

        TextView shareBtn = pillBtn(a, "Share", 0x28FFFFFF, 0xFFFFFFFF);
        top.addView(shareBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Center zoomable image stage
        FrameLayout stage = new FrameLayout(a);
        stage.setBackgroundColor(0xFF090D16);
        final ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setImageBitmap(bm);
        stage.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Live overlay preview text when editing
        final TextView overlayTv = new TextView(a);
        overlayTv.setTextSize(26);
        overlayTv.setTypeface(null, Typeface.BOLD);
        overlayTv.setShadowLayer(8f, 0f, 3f, 0xAA000000);
        overlayTv.setVisibility(View.GONE);
        overlayTv.setGravity(Gravity.CENTER);
        overlayTv.setPadding(dp(a, 16), dp(a, 24), dp(a, 16), dp(a, 24));
        FrameLayout.LayoutParams otp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        stage.addView(overlayTv, otp);

        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Pinch-to-zoom & pan on image stage
        final float[] scale = {1f};
        final float[] tx = {0f}, ty = {0f};
        final float[] lastX = {0f}, lastY = {0f};
        final ScaleGestureDetector sgd = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector det) {
                scale[0] = Math.max(1f, Math.min(5f, scale[0] * det.getScaleFactor()));
                img.setScaleX(scale[0]);
                img.setScaleY(scale[0]);
                if (scale[0] <= 1.01f) {
                    tx[0] = 0f;
                    ty[0] = 0f;
                    img.setTranslationX(0f);
                    img.setTranslationY(0f);
                }
                return true;
            }
        });
        stage.setOnTouchListener((v, ev) -> {
            sgd.onTouchEvent(ev);
            if (ev.getPointerCount() == 1 && scale[0] > 1.01f) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    lastX[0] = ev.getX();
                    lastY[0] = ev.getY();
                } else if (ev.getAction() == MotionEvent.ACTION_MOVE) {
                    tx[0] += ev.getX() - lastX[0];
                    ty[0] += ev.getY() - lastY[0];
                    lastX[0] = ev.getX();
                    lastY[0] = ev.getY();
                    img.setTranslationX(tx[0]);
                    img.setTranslationY(ty[0]);
                }
            }
            return true;
        });

        // Editor state
        final float[] brightness = {0f};    // -100..+100
        final float[] contrast = {1f};      // 0.5..2.0
        final float[] saturation = {1f};    // 0..2.0
        final float[] warmth = {0f};        // -50..+50
        final String[] addedText = {""};
        final int[] textColor = {Color.WHITE};
        final int[] textPos = {1}; // 0=top, 1=center, 2=bottom

        Runnable applyFilter = () -> {
            ColorMatrix cm = buildColorMatrix(brightness[0], contrast[0], saturation[0], warmth[0]);
            img.setColorFilter(new ColorMatrixColorFilter(cm));
            if (addedText[0].isEmpty()) {
                overlayTv.setVisibility(View.GONE);
            } else {
                overlayTv.setVisibility(View.VISIBLE);
                overlayTv.setText(addedText[0]);
                overlayTv.setTextColor(textColor[0]);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) overlayTv.getLayoutParams();
                lp.gravity = textPos[0] == 0 ? (Gravity.TOP | Gravity.CENTER_HORIZONTAL)
                        : (textPos[0] == 2 ? (Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) : Gravity.CENTER);
                overlayTv.setLayoutParams(lp);
            }
        };

        // Collapsible bottom Photo Editor tray
        final LinearLayout editorPanel = new LinearLayout(a);
        editorPanel.setOrientation(LinearLayout.VERTICAL);
        editorPanel.setBackgroundColor(0xF0111827);
        editorPanel.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 14));
        editorPanel.setVisibility(View.GONE);

        final SeekBar[] bars = new SeekBar[4];
        bars[0] = addSliderRow(a, editorPanel, "Brightness", 200, 100, p -> {
            brightness[0] = p - 100;
            applyFilter.run();
        });
        bars[1] = addSliderRow(a, editorPanel, "Contrast", 150, 50, p -> {
            contrast[0] = 0.5f + (p / 100f);
            applyFilter.run();
        });
        bars[2] = addSliderRow(a, editorPanel, "Saturation", 200, 100, p -> {
            saturation[0] = p / 100f;
            applyFilter.run();
        });
        bars[3] = addSliderRow(a, editorPanel, "Warmth / Sharp", 100, 50, p -> {
            warmth[0] = p - 50;
            applyFilter.run();
        });

        // Editor action buttons row
        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(a, 8);

        TextView textBtn = pillBtn(a, "T Add Text", 0xFF334155, 0xFFF8FAFC);
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.setMarginEnd(dp(a, 8));
        textBtn.setOnClickListener(v -> showTextOverlayDialog(a, addedText, textColor, textPos, applyFilter));
        actions.addView(textBtn, tbp);

        TextView resetBtn = pillBtn(a, "Reset", 0x22FFFFFF, 0xFFCBD5E1);
        resetBtn.setOnClickListener(v -> {
            brightness[0] = 0f;
            contrast[0] = 1f;
            saturation[0] = 1f;
            warmth[0] = 0f;
            addedText[0] = "";
            bars[0].setProgress(100);
            bars[1].setProgress(50);
            bars[2].setProgress(100);
            bars[3].setProgress(50);
            applyFilter.run();
        });
        actions.addView(resetBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View spacer = new View(a);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView saveEditBtn = pillBtn(a, "Save Edited", 0xFF10B981, 0xFFFFFFFF);
        saveEditBtn.setOnClickListener(v -> {
            saveEditBtn.setEnabled(false);
            saveEditBtn.setText("Saving…");
            new Thread(() -> {
                Bitmap rendered = renderEditedBitmap(bm, brightness[0], contrast[0], saturation[0], warmth[0],
                        addedText[0], textColor[0], textPos[0]);
                String outName = "zero_edit_" + System.currentTimeMillis() + ".png";
                boolean ok = saveBitmapToPictures(a, rendered, outName);
                MAIN.post(() -> {
                    saveEditBtn.setEnabled(true);
                    saveEditBtn.setText("Save Edited");
                    Toast.makeText(a, ok ? ("Saved to Pictures/Zero/" + outName) : "Could not save edited photo.",
                            Toast.LENGTH_LONG).show();
                });
            }, "zero-photo-save").start();
        });
        actions.addView(saveEditBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        editorPanel.addView(actions, ap);
        root.addView(editorPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        editBtn.setOnClickListener(v -> {
            boolean show = editorPanel.getVisibility() != View.VISIBLE;
            editorPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            editBtn.setText(show ? "Done" : "✎ Edit");
        });
        saveBtn.setOnClickListener(v -> saveRawToDownloads(a, file));
        shareBtn.setOnClickListener(v -> shareFile(a, shareUri, guessMime(file.getName())));

        d.setContentView(root);
        d.show();
    }

    /** Full-screen built-in Video viewer with Save, Share & Pencil (edit frame). */
    static void showVideo(Activity a, File file, Uri shareUri) {
        final Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0xFF000000));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(a, 10), dp(a, 14), dp(a, 10), dp(a, 10));
        top.setBackgroundColor(0xCC0F172A);

        ImageButton closeBtn = barIcon(a, R.drawable.ms_close, 0xFFF8FAFC);
        top.addView(closeBtn, sq(a, 40));

        TextView titleTv = new TextView(a);
        titleTv.setText(file.getName());
        titleTv.setTextColor(0xFFF8FAFC);
        titleTv.setTextSize(14);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleTv.setPadding(dp(a, 8), 0, dp(a, 8), 0);
        top.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView editFrameBtn = pillBtn(a, "✎ Frame", 0xFF2563EB, 0xFFFFFFFF);
        LinearLayout.LayoutParams efp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        efp.setMarginEnd(dp(a, 6));
        top.addView(editFrameBtn, efp);

        TextView saveBtn = pillBtn(a, "Save", 0x28FFFFFF, 0xFFFFFFFF);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginEnd(dp(a, 6));
        top.addView(saveBtn, sp);

        TextView shareBtn = pillBtn(a, "Share", 0x28FFFFFF, 0xFFFFFFFF);
        top.addView(shareBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout stage = new FrameLayout(a);
        final VideoView vv = new VideoView(a);
        FrameLayout.LayoutParams vp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        stage.addView(vv, vp);
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        MediaController mc = new MediaController(a);
        mc.setAnchorView(stage);
        vv.setMediaController(mc);
        vv.setVideoPath(file.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            mp.setLooping(false);
            vv.start();
        });
        vv.setOnErrorListener((mp, what, extra) -> {
            Toast.makeText(a, "Unable to play video inside Zero.", Toast.LENGTH_SHORT).show();
            return true;
        });

        editFrameBtn.setOnClickListener(v -> {
            long posMs = Math.max(0, vv.getCurrentPosition());
            vv.pause();
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(file.getAbsolutePath());
                Bitmap frame = r.getFrameAtTime(posMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame != null) {
                    showPhoto(a, file, shareUri, frame);
                } else {
                    Toast.makeText(a, "Could not grab video frame.", Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable e) {
                Toast.makeText(a, "Frame capture failed.", Toast.LENGTH_SHORT).show();
            } finally {
                try { r.release(); } catch (Throwable ignored) {}
            }
        });
        saveBtn.setOnClickListener(v -> saveRawToDownloads(a, file));
        shareBtn.setOnClickListener(v -> shareFile(a, shareUri, guessMime(file.getName())));

        closeBtn.setOnClickListener(v -> d.dismiss());
        d.setOnDismissListener(x -> {
            try { vv.stopPlayback(); } catch (Throwable ignored) {}
        });
        d.setContentView(root);
        d.show();
    }

    /** Sleek in-built Audio player bottom sheet with SeekBar, timer, Save & Share. */
    static void showAudio(Activity a, File file, Uri shareUri) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{dp(a, 24), dp(a, 24), dp(a, 24), dp(a, 24), 0, 0, 0, 0});
        bg.setColor(0xFF0F172A);
        card.setBackground(bg);
        card.setPadding(dp(a, 18), dp(a, 18), dp(a, 18), dp(a, 24));

        // Header
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout badge = new FrameLayout(a);
        GradientDrawable bb = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF6366F1, 0xFF06B6D4});
        bb.setCornerRadius(dp(a, 14));
        badge.setBackground(bb);
        TextView note = new TextView(a);
        note.setText("♪");
        note.setTextColor(Color.WHITE);
        note.setTextSize(22);
        note.setTypeface(null, Typeface.BOLD);
        badge.addView(note, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        top.addView(badge, sq(a, 46));

        LinearLayout meta = new LinearLayout(a);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.setPadding(dp(a, 12), 0, dp(a, 8), 0);
        TextView nameTv = new TextView(a);
        nameTv.setText(file.getName());
        nameTv.setTextColor(0xFFF8FAFC);
        nameTv.setTextSize(15);
        nameTv.setTypeface(null, Typeface.BOLD);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        meta.addView(nameTv);
        TextView sizeTv = new TextView(a);
        sizeTv.setText(humanSize(file.length()) + " · Zero Audio Player");
        sizeTv.setTextColor(0xFF94A3B8);
        sizeTv.setTextSize(12);
        meta.addView(sizeTv);
        top.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageButton closeBtn = barIcon(a, R.drawable.ms_close, 0xFFE2E8F0);
        closeBtn.setOnClickListener(v -> d.dismiss());
        top.addView(closeBtn, sq(a, 38));
        card.addView(top);

        // SeekBar + time row
        final SeekBar seek = new SeekBar(a);
        LinearLayout.LayoutParams skp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skp.topMargin = dp(a, 18);
        card.addView(seek, skp);

        LinearLayout timeRow = new LinearLayout(a);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView curTv = new TextView(a);
        curTv.setText("0:00");
        curTv.setTextColor(0xFF94A3B8);
        curTv.setTextSize(11);
        timeRow.addView(curTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView durTv = new TextView(a);
        durTv.setText("0:00");
        durTv.setTextColor(0xFF94A3B8);
        durTv.setTextSize(11);
        timeRow.addView(durTv);
        card.addView(timeRow);

        // Controls row
        LinearLayout ctrl = new LinearLayout(a);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(a, 14);

        TextView playBtn = pillBtn(a, "❚❚ Pause", 0xFF2563EB, 0xFFFFFFFF);
        playBtn.setTextSize(14);
        playBtn.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 10));
        ctrl.addView(playBtn);

        View spacer = new View(a);
        ctrl.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView saveBtn = pillBtn(a, "Save", 0x28FFFFFF, 0xFFFFFFFF);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginEnd(dp(a, 8));
        saveBtn.setOnClickListener(v -> saveRawToDownloads(a, file));
        ctrl.addView(saveBtn, sp);

        TextView shareBtn = pillBtn(a, "Share", 0x28FFFFFF, 0xFFFFFFFF);
        shareBtn.setOnClickListener(v -> shareFile(a, shareUri, guessMime(file.getName())));
        ctrl.addView(shareBtn);
        card.addView(ctrl, cp);

        final MediaPlayer[] player = {new MediaPlayer()};
        final boolean[] alive = {true};
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!alive[0] || player[0] == null) return;
            try {
                if (player[0].isPlaying()) {
                    int pos = player[0].getCurrentPosition();
                    seek.setProgress(pos);
                    curTv.setText(fmtTime(pos));
                }
            } catch (Throwable ignored) {}
            MAIN.postDelayed(tick[0], 250);
        };

        try {
            player[0].setDataSource(file.getAbsolutePath());
            player[0].prepare();
            int dur = Math.max(1, player[0].getDuration());
            seek.setMax(dur);
            durTv.setText(fmtTime(dur));
            player[0].start();
            player[0].setOnCompletionListener(mp -> {
                playBtn.setText("▶ Play");
                seek.setProgress(0);
                curTv.setText("0:00");
            });
            MAIN.postDelayed(tick[0], 250);
        } catch (Throwable e) {
            Toast.makeText(a, "Could not play audio.", Toast.LENGTH_SHORT).show();
            playBtn.setText("▶ Play");
        }

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player[0] != null) {
                    try {
                        player[0].seekTo(progress);
                        curTv.setText(fmtTime(progress));
                    } catch (Throwable ignored) {}
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        playBtn.setOnClickListener(v -> {
            if (player[0] == null) return;
            try {
                if (player[0].isPlaying()) {
                    player[0].pause();
                    playBtn.setText("▶ Play");
                } else {
                    player[0].start();
                    playBtn.setText("❚❚ Pause");
                }
            } catch (Throwable ignored) {}
        });

        d.setOnDismissListener(x -> {
            alive[0] = false;
            try {
                if (player[0] != null) {
                    player[0].stop();
                    player[0].release();
                    player[0] = null;
                }
            } catch (Throwable ignored) {}
        });

        d.setContentView(card);
        d.show();
    }

    // ------------------------------------------------------------ Editor helpers

    private interface IntCb { void onChange(int val); }

    private static SeekBar addSliderRow(Activity a, LinearLayout parent, String label, int max, int initial, IntCb cb) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(a);
        tv.setText(label);
        tv.setTextColor(0xFFE2E8F0);
        tv.setTextSize(12);
        row.addView(tv, new LinearLayout.LayoutParams(dp(a, 108), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar sb = new SeekBar(a);
        sb.setMax(max);
        sb.setProgress(initial);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) cb.onChange(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(a, 4);
        parent.addView(row, rp);
        return sb;
    }

    private static void showTextOverlayDialog(Activity a, String[] textRef, int[] colorRef, int[] posRef, Runnable onApply) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 6));

        EditText et = new EditText(a);
        et.setHint("Type overlay text…");
        et.setText(textRef[0]);
        box.addView(et);

        // Color chips
        int[] palette = {Color.WHITE, Color.BLACK, 0xFFFACC15, 0xFF38BDF8, 0xFFF43F5E};
        String[] labels = {"White", "Black", "Yellow", "Cyan", "Red"};
        LinearLayout cRow = new LinearLayout(a);
        cRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = dp(a, 10);
        for (int i = 0; i < palette.length; i++) {
            final int col = palette[i];
            TextView chip = pillBtn(a, labels[i], col == Color.WHITE ? 0xFF334155 : col,
                    (col == Color.YELLOW || col == 0xFFFACC15 || col == 0xFF38BDF8) ? 0xFF0F172A : Color.WHITE);
            chip.setTextSize(11);
            chip.setPadding(dp(a, 9), dp(a, 5), dp(a, 9), dp(a, 5));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.setMarginEnd(dp(a, 6));
            chip.setOnClickListener(v -> {
                colorRef[0] = col;
                Toast.makeText(a, "Text color selected", Toast.LENGTH_SHORT).show();
            });
            cRow.addView(chip, cp);
        }
        box.addView(cRow, crp);

        // Position chips
        String[] positions = {"Top", "Center", "Bottom"};
        LinearLayout pRow = new LinearLayout(a);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prp.topMargin = dp(a, 8);
        for (int i = 0; i < positions.length; i++) {
            final int pos = i;
            TextView pb = pillBtn(a, positions[i], 0xFFE2E8F0, 0xFF0F172A);
            pb.setTextSize(11);
            pb.setPadding(dp(a, 10), dp(a, 5), dp(a, 10), dp(a, 5));
            LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pbp.setMarginEnd(dp(a, 6));
            pb.setOnClickListener(v -> posRef[0] = pos);
            pRow.addView(pb, pbp);
        }
        box.addView(pRow, prp);

        new AlertDialog.Builder(a)
                .setTitle("Add Text Overlay")
                .setView(box)
                .setPositiveButton("Apply", (dlg, which) -> {
                    textRef[0] = et.getText() == null ? "" : et.getText().toString().trim();
                    onApply.run();
                })
                .setNeutralButton("Clear", (dlg, which) -> {
                    textRef[0] = "";
                    onApply.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static ColorMatrix buildColorMatrix(float brightness, float contrast, float saturation, float warmth) {
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(saturation);

        float t = (1f - contrast) * 128f + brightness;
        float rShift = warmth * 0.8f;
        float bShift = -warmth * 0.6f;
        float[] mat = new float[]{
                contrast, 0, 0, 0, t + rShift,
                0, contrast, 0, 0, t,
                0, 0, contrast, 0, t + bShift,
                0, 0, 0, 1, 0
        };
        ColorMatrix bc = new ColorMatrix(mat);
        sat.postConcat(bc);
        return sat;
    }

    private static Bitmap renderEditedBitmap(Bitmap src, float brightness, float contrast, float saturation,
                                             float warmth, String overlayText, int textColor, int textPos) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(buildColorMatrix(brightness, contrast, saturation, warmth)));
        cv.drawBitmap(src, 0, 0, p);

        if (overlayText != null && !overlayText.isEmpty()) {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            float textSize = Math.max(28f, Math.min(src.getWidth(), src.getHeight()) * 0.068f);
            tp.setTextSize(textSize);
            tp.setColor(textColor);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setShadowLayer(textSize * 0.16f, 0f, textSize * 0.06f, 0xBB000000);
            Rect b = new Rect();
            tp.getTextBounds(overlayText, 0, overlayText.length(), b);
            float cx = src.getWidth() / 2f;
            float cy = textPos == 0 ? (textSize * 1.4f)
                    : (textPos == 2 ? (src.getHeight() - textSize * 0.8f) : (src.getHeight() / 2f + b.height() / 2f));
            cv.drawText(overlayText, cx, cy, tp);
        }
        return out;
    }

    // ------------------------------------------------------------ File & UI helpers

    private static boolean saveBitmapToPictures(Context c, Bitmap bm, String name) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Zero");
            Uri uri = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return false;
            try (OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                if (out == null) return false;
                return bm.compress(Bitmap.CompressFormat.PNG, 95, out);
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void saveRawToDownloads(Context c, File file) {
        new Thread(() -> {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
                v.put(MediaStore.MediaColumns.MIME_TYPE, guessMime(file.getName()));
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zero");
                Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new IllegalStateException("MediaStore refused");
                try (FileInputStream in = new FileInputStream(file);
                     OutputStream out = c.getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                    out.flush();
                }
                MAIN.post(() -> Toast.makeText(c, "Saved to Downloads/Zero/" + file.getName(), Toast.LENGTH_LONG).show());
            } catch (Throwable e) {
                MAIN.post(() -> Toast.makeText(c, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "zero-viewer-save").start();
    }

    private static void shareFile(Context c, Uri shareUri, String mime) {
        if (shareUri == null) {
            Toast.makeText(c, "Share link unavailable.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_SEND)
                    .setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, shareUri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(Intent.createChooser(i, "Share with"));
        } catch (Throwable e) {
            Toast.makeText(c, "Could not share file.", Toast.LENGTH_SHORT).show();
        }
    }

    private static Bitmap decodeFit(File f, int maxPx) {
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
        return "application/octet-stream";
    }

    private static String fmtTime(int ms) {
        int sec = Math.max(0, ms / 1000);
        return (sec / 60) + ":" + String.format(Locale.ROOT, "%02d", sec % 60);
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static ImageButton barIcon(Context c, int res, int tint) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(res);
        b.setColorFilter(tint);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        return b;
    }

    private static TextView pillBtn(Context c, String label, int bgCol, int fgCol) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(fgCol);
        tv.setTextSize(12);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(c, 11), dp(c, 6), dp(c, 11), dp(c, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 12));
        bg.setColor(bgCol);
        tv.setBackground(bg);
        return tv;
    }

    private static LinearLayout.LayoutParams sq(Context c, int dpSize) {
        return new LinearLayout.LayoutParams(dp(c, dpSize), dp(c, dpSize));
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
