package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

/**
 * The small moments of Sara Home's car edition, taken from the «UI Moments» board: each one moves once, when touched
 * or when a value changes, in under half a second, then rests. Nothing here moves on its own, so the driver isn't
 * distracted and the picture sent to the car's screen stays still. When Android's animations are turned off
 * (developer options or accessibility), the end state shows at once.
 */
final class CarUi {
    private CarUi() {
    }

    static boolean still() {
        return !ValueAnimator.areAnimatorsEnabled();
    }

    /** ١ زر التشغيل: a quick squeeze and back, a quarter of a second. */
    static void squash(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(250).setInterpolator(new OvershootInterpolator(3f)).start();
    }

    /** ٦ المفضلة: one beat when a favourite is added or taken away. */
    static void pulse(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setScaleX(1.45f);
        v.setScaleY(1.45f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(new OvershootInterpolator(2.2f)).start();
    }

    /** ١١ الليل والنهار: the button turns like a coin; {@code atEdge} runs when it is edge-on (the face changes then). */
    static void coinFlip(View v, Runnable atEdge) {
        if (v == null || still()) {
            if (atEdge != null) atEdge.run();
            return;
        }
        v.animate().cancel();
        v.setRotationY(0f);
        v.animate().rotationY(90f).setDuration(170).setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
            if (atEdge != null) atEdge.run();
            v.setRotationY(-90f);
            v.animate().rotationY(0f).setDuration(200).setInterpolator(new DecelerateInterpolator()).start();
        }).start();
    }

    /** ١٥ تنبيه الأذان: the bell rings once, swinging less each time. */
    static void ring(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() * 0.15f);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(450);
        a.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            v.setRotation((float) (Math.sin(t * Math.PI * 5) * 16f * (1f - t)));
        });
        a.start();
    }

    /** ٩ نتيجة المباراة: the old figure rolls up and away, the new one comes up from below, like an odometer. */
    static void roll(final TextView v, final CharSequence next) {
        if (v == null) return;
        if (still() || v.getHeight() == 0) {
            v.setText(next);
            return;
        }
        final float h = v.getHeight();
        v.animate().cancel();
        v.animate().translationY(-h * 0.8f).alpha(0f).setDuration(140).withEndAction(() -> {
            v.setText(next);
            v.setTranslationY(h * 0.8f);
            v.animate().translationY(0f).alpha(1f).setDuration(190).setInterpolator(new OvershootInterpolator(1.6f)).start();
        }).start();
    }

    /** ٣ (in the radial menu) buttons open out from the play button once. */
    static void bloom(View v, float fromX, float fromY, long delay) {
        if (v == null) return;
        if (still()) return;
        v.setTranslationX(fromX);
        v.setTranslationY(fromY);
        v.setScaleX(0.3f);
        v.setScaleY(0.3f);
        v.setAlpha(0f);
        v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay)
                .setDuration(240).setInterpolator(new OvershootInterpolator(1.4f)).start();
    }

    /** The right-to-left layouts of Sara Home: is this view laid out from the right? */
    static boolean rtl(View v) {
        return v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    // ================================================================ ٥ شريط التلاوة

    /**
     * Still bars under the Quran disc; the part already recited is gold. Dragging along it moves within the surah.
     * The bars never move by themselves: the gold grows when the card is redrawn (every few seconds).
     */
    static final class RecitationBar extends View {
        interface OnSeek {
            void seek(float fraction);
        }

        private static final int BARS = 30;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] heights = new float[BARS];
        private float progress;
        private float dragging = -1f;
        private boolean enabledBar;
        private int gold = 0xFFF0C66E;
        private int dim = 0x55FFFFFF;
        private OnSeek onSeek;

        RecitationBar(Context context) {
            super(context);
            shapeFor(1);
        }

        /** A different (fixed) outline for each surah, so the bar reads as this surah's. */
        void shapeFor(int seed) {
            java.util.Random r = new java.util.Random(seed * 7919L + 17);
            for (int i = 0; i < BARS; i++) {
                heights[i] = 0.32f + 0.68f * (0.5f + 0.5f * (float) Math.sin(i * 0.55 + seed)) * (0.55f + 0.45f * r.nextFloat());
            }
            invalidate();
        }

        void setColors(int gold, int dim) {
            this.gold = gold;
            this.dim = dim;
            invalidate();
        }

        /** 0..1 of the surah; a negative value means no surah (a radio): the bars stay dim and can't be dragged. */
        void setProgress(float fraction) {
            enabledBar = fraction >= 0f;
            if (dragging < 0f) {
                progress = Math.max(0f, Math.min(1f, fraction));
            }
            invalidate();
        }

        void setOnSeek(OnSeek onSeek) {
            this.onSeek = onSeek;
        }

        private float fractionAt(float x) {
            float w = Math.max(1f, getWidth());
            float f = x / w;
            return Math.max(0f, Math.min(1f, rtl(this) ? 1f - f : f));
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!enabledBar || onSeek == null) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = fractionAt(event.getX());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    dragging = fractionAt(event.getX());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    progress = fractionAt(event.getX());
                    dragging = -1f;
                    invalidate();
                    onSeek.seek(progress);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = -1f;
                    invalidate();
                    return true;
                default:
                    return false;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float slot = w / BARS;
            float bw = Math.max(2f, slot * 0.46f);
            float shown = dragging >= 0f ? dragging : progress;
            boolean fromRight = rtl(this);
            for (int i = 0; i < BARS; i++) {
                float bh = h * heights[i];
                float cx = slot * i + slot / 2f;
                float along = (i + 0.5f) / BARS;
                float pos = fromRight ? 1f - along : along;
                boolean done = enabledBar && pos <= shown;
                paint.setColor(done ? gold : dim);
                float top = (h - bh) / 2f;
                canvas.drawRoundRect(cx - bw / 2f, top, cx + bw / 2f, top + bh, bw / 2f, bw / 2f, paint);
            }
            if (dragging >= 0f) {
                float x = fromRight ? w * (1f - dragging) : w * dragging;
                paint.setColor(gold);
                canvas.drawCircle(x, h / 2f, h * 0.36f, paint);
            }
        }
    }

    // ================================================================ ١٠ صفحات المباريات

    /** Dots under the match cards; the gold one stretches like a worm toward the next page while the row is swiped. */
    static final class WormDots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int count;
        private float position;
        private int gold = 0xFFF0C66E;
        private int dim = 0x44FFFFFF;

        WormDots(Context context) {
            super(context);
        }

        void setColors(int gold, int dim) {
            this.gold = gold;
            this.dim = dim;
            invalidate();
        }

        void setCount(int count) {
            this.count = count;
            setVisibility(count > 1 ? VISIBLE : GONE);
            invalidate();
        }

        /** 0..count-1, fractional while swiping. */
        void setPosition(float position) {
            this.position = Math.max(0f, Math.min(Math.max(0, count - 1), position));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (count < 2) return;
            float h = getHeight();
            float r = h * 0.28f;
            float gap = r * 3.6f;
            float total = gap * (count - 1);
            float start = (getWidth() - total) / 2f;
            boolean fromRight = rtl(this);
            paint.setColor(dim);
            for (int i = 0; i < count; i++) {
                canvas.drawCircle(x(i, start, gap, total, fromRight), h / 2f, r, paint);
            }
            int from = (int) Math.floor(position);
            int to = Math.min(count - 1, from + 1);
            float t = position - from;
            // The head runs ahead in the first half, the tail catches up in the second.
            float head = from + Math.min(1f, t * 2f) * (to - from);
            float tail = from + Math.max(0f, t * 2f - 1f) * (to - from);
            float a = x(tail, start, gap, total, fromRight);
            float b = x(head, start, gap, total, fromRight);
            paint.setColor(gold);
            canvas.drawRoundRect(Math.min(a, b) - r, h / 2f - r, Math.max(a, b) + r, h / 2f + r, r, r, paint);
        }

        private static float x(float i, float start, float gap, float total, boolean fromRight) {
            float along = gap * i;
            return fromRight ? start + total - along : start + along;
        }
    }

    // ================================================================ ١٣ اسحب للتأكيد

    /**
     * A slider for what can't be undone (uninstalling an app, restoring settings): nothing happens unless the thumb is
     * dragged all the way. Let go before the end and it slides back.
     * With a TV remote: hold OK on it — the thumb travels while the button is held (about a second) and confirms
     * at the end; letting go earlier slides it back, as with a finger.
     */
    static final class SwipeConfirm extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private final Runnable onConfirm;
        private float progress;
        private boolean done;
        private float downX;
        private float downProgress;
        private int accent = 0xFFF0C66E;

        SwipeConfirm(Context context, String label, android.graphics.Typeface face, Runnable onConfirm) {
            super(context);
            this.label = label;
            this.onConfirm = onConfirm;
            ink.setTextAlign(Paint.Align.CENTER);
            if (face != null) ink.setTypeface(face);
            setFocusable(true);
            setContentDescription(label);
        }

        void setAccent(int accent) {
            this.accent = accent;
            invalidate();
        }

        private ValueAnimator hold;

        @Override
        public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
            if (keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER && keyCode != android.view.KeyEvent.KEYCODE_ENTER
                    && keyCode != android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return super.onKeyDown(keyCode, event);
            }
            if (done) return true;
            if (event.getRepeatCount() == 0 && hold == null) {
                hold = ValueAnimator.ofFloat(progress, 1f);
                hold.setDuration(Math.round(1000 * (1f - progress)));
                hold.addUpdateListener(a -> {
                    progress = (float) a.getAnimatedValue();
                    invalidate();
                });
                hold.start();
            }
            return true;
        }

        @Override
        public boolean onKeyUp(int keyCode, android.view.KeyEvent event) {
            if (keyCode != android.view.KeyEvent.KEYCODE_DPAD_CENTER && keyCode != android.view.KeyEvent.KEYCODE_ENTER
                    && keyCode != android.view.KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return super.onKeyUp(keyCode, event);
            }
            if (done) return true;
            if (hold != null) {
                hold.cancel();
                hold = null;
            }
            if (progress > 0.97f) {
                progress = 1f;
                done = true;
                invalidate();
                postDelayed(onConfirm, 180);
            } else {
                slideBack();
            }
            return true;
        }

        @Override
        protected void onFocusChanged(boolean gainFocus, int direction, android.graphics.Rect previouslyFocusedRect) {
            super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
            if (!gainFocus && hold != null) {
                hold.cancel();
                hold = null;
                slideBack();
            }
            invalidate();
        }

        private float travel() {
            return Math.max(1f, getWidth() - getHeight());
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (done) return true;
            float dx = (rtl(this) ? -1f : 1f) * (event.getX() - downX);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    downX = event.getX();
                    downProgress = progress;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    progress = Math.max(0f, Math.min(1f, downProgress + dx / travel()));
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (progress > 0.92f && event.getActionMasked() == MotionEvent.ACTION_UP) {
                        progress = 1f;
                        done = true;
                        invalidate();
                        postDelayed(onConfirm, 180);
                    } else {
                        slideBack();
                    }
                    return true;
                default:
                    return false;
            }
        }

        private void slideBack() {
            ValueAnimator back = ValueAnimator.ofFloat(progress, 0f);
            back.setDuration(still() ? 0 : 260);
            back.setInterpolator(new DecelerateInterpolator());
            back.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            back.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            boolean fromRight = rtl(this);
            paint.setColor(0x24FFFFFF);
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
            if (isFocused() && !isInTouchMode()) {
                // The TV focus ring: a coral line just inside the track.
                float sw = Math.max(2f, h * 0.05f);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(sw);
                paint.setColor(Edition.TV_LOOK ? TvFocus.CORAL : (TvFocus.lightTheme ? 0xFFB8862B : 0xFFFFD884)); // 4.9.0: 4.7 gold
                canvas.drawRoundRect(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f, r - sw / 2f, r - sw / 2f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            float thumbCenter = r + travel() * progress;
            float cx = fromRight ? w - thumbCenter : thumbCenter;
            paint.setColor((accent & 0x00FFFFFF) | 0x55000000);
            if (fromRight) {
                canvas.drawRoundRect(cx - r, 0, w, h, r, r, paint);
            } else {
                canvas.drawRoundRect(0, 0, cx + r, h, r, r, paint);
            }
            ink.setColor(0xCCFFFFFF);
            ink.setTextSize(h * 0.34f);
            ink.setAlpha((int) (204 * (1f - Math.min(1f, progress * 1.6f))));
            Paint.FontMetrics fm = ink.getFontMetrics();
            canvas.drawText(label, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, ink);
            paint.setColor(accent);
            canvas.drawCircle(cx, h / 2f, r - h * 0.08f, paint);
            // An arrow pointing the way to drag (or a check once done).
            ink.setAlpha(255);
            ink.setColor(0xFF1B2233);
            ink.setTextSize(h * 0.42f);
            String mark = done ? "✓" : (fromRight ? "←" : "→");
            canvas.drawText(mark, cx, h / 2f - (fm.ascent + fm.descent) / 2f * 1.2f, ink);
        }
    }

    /** A dark panel asking to drag the slider to the end; tapping «إلغاء» or outside leaves everything as it was. */
    static android.app.AlertDialog swipeDialog(android.app.Activity activity, String title, String message, String swipeLabel,
                                               final Runnable onConfirm) {
        float d = activity.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setLayoutDirection(Lang.dir());
        int pad = Math.round(22 * d);
        root.setPadding(pad, pad, pad, Math.round(16 * d));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xF5101829);
        bg.setCornerRadius(22 * d);
        bg.setStroke(Math.max(2, Math.round(1.5f * d)), 0x55FFD27A);
        root.setBackground(bg);
        TextView head = new TextView(activity);
        head.setText(title);
        head.setTextSize(Fonts.size(18));
        head.setTextColor(0xFFFFD27A);
        head.setTypeface(Fonts.of(700));
        root.addView(head);
        TextView body = new TextView(activity);
        body.setText(Edition.IS_TV ? message + Lang.t("\nبالريموت: اضغط مطولاً على «موافق» فوق الشريط حتى نهايته.") : message);
        body.setTextSize(Fonts.size(14));
        body.setTextColor(0xFFDCE2EC);
        body.setTypeface(Fonts.of(500));
        body.setLineSpacing(4 * d, 1f);
        body.setPadding(0, Math.round(10 * d), 0, Math.round(16 * d));
        root.addView(body);
        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity).setView(root).create();
        SwipeConfirm swipe = new SwipeConfirm(activity, swipeLabel, Fonts.of(700), () -> {
            dialog.dismiss();
            onConfirm.run();
        });
        root.addView(swipe, new android.widget.LinearLayout.LayoutParams(-1, Math.round(56 * d)));
        TextView cancel = new TextView(activity);
        cancel.setText(Lang.t("إلغاء"));
        cancel.setTextSize(Fonts.size(14));
        cancel.setTextColor(0xFFB0BDD6);
        cancel.setTypeface(Fonts.of(600));
        cancel.setGravity(android.view.Gravity.CENTER);
        cancel.setPadding(Math.round(22 * d), Math.round(10 * d), Math.round(22 * d), Math.round(10 * d));
        cancel.setClickable(true);
        cancel.setFocusable(true);
        cancel.setOnClickListener(v -> dialog.dismiss());
        TvFocus.decorate(cancel, 12 * d);
        android.widget.LinearLayout.LayoutParams clp = new android.widget.LinearLayout.LayoutParams(-2, -2);
        clp.topMargin = Math.round(10 * d);
        clp.gravity = android.view.Gravity.END;
        root.addView(cancel, clp);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            dialog.getWindow().setLayout(Math.round(Math.min(560 * d, activity.getResources().getDisplayMetrics().widthPixels * 0.9f)),
                    android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        // The remote starts on «إلغاء»: nothing irreversible is one click away.
        cancel.post(cancel::requestFocus);
        return dialog;
    }

    // ================================================================ ٧ حفظ السورة للرحلة

    /** A ring that fills while a surah downloads, then turns into a check (or a red mark if it failed). */
    static final class SaveRing extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private int percent = -2; // -2 not saved, -1 failed, 0..99 downloading, 100 saved
        private float check = 1f;
        private int gold = 0xFFF0C66E;

        SaveRing(Context context) {
            super(context);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setState(int percent) {
            boolean becameSaved = percent == 100 && this.percent >= 0 && this.percent < 100;
            this.percent = percent;
            if (becameSaved && !still()) {
                ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
                a.setDuration(320);
                a.addUpdateListener(an -> {
                    check = (float) an.getAnimatedValue();
                    invalidate();
                });
                a.start();
            } else {
                check = 1f;
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float stroke = Math.max(2f, s * 0.09f);
            float r = s / 2f - stroke;
            paint.setStrokeWidth(stroke);
            paint.setStyle(Paint.Style.STROKE);
            if (percent == 100) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(gold);
                canvas.drawCircle(cx, cy, r + stroke / 2f, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(0xFF1B2233);
                Path p = new Path();
                p.moveTo(cx - r * 0.45f, cy);
                p.lineTo(cx - r * 0.1f, cy + r * 0.35f);
                p.lineTo(cx + r * 0.5f, cy - r * 0.35f);
                android.graphics.PathMeasure m = new android.graphics.PathMeasure(p, false);
                Path part = new Path();
                m.getSegment(0, m.getLength() * check, part, true);
                canvas.drawPath(part, paint);
                return;
            }
            paint.setColor(percent == -1 ? 0xFFFF6B76 : 0x55FFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
            if (percent >= 0) {
                paint.setColor(gold);
                arc.set(cx - r, cy - r, cx + r, cy + r);
                canvas.drawArc(arc, -90f, 360f * percent / 100f, false, paint);
            } else {
                // A down arrow: «save for the road».
                paint.setColor(percent == -1 ? 0xFFFF6B76 : gold);
                canvas.drawLine(cx, cy - r * 0.5f, cx, cy + r * 0.35f, paint);
                canvas.drawLine(cx - r * 0.38f, cy, cx, cy + r * 0.38f, paint);
                canvas.drawLine(cx + r * 0.38f, cy, cx, cy + r * 0.38f, paint);
            }
        }
    }

    // ================================================================ ٨ الوقت الباقي للصلاة

    /**
     * Behind the next prayer's row: a level that rises with the time gone since the last prayer, under a still wave
     * line. It is redrawn once a minute with the rest of the card; nothing ripples.
     */
    static final class TideDrawable extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint water = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        private float level;

        TideDrawable(int base, int waterColor, int rimColor, float radius, float rimWidth) {
            this.radius = radius;
            fill.setColor(base);
            water.setColor(waterColor);
            rim.setColor(rimColor);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(rimWidth);
        }

        void setLevelFraction(float f) {
            level = Math.max(0f, Math.min(1f, f));
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            RectF box = new RectF(b);
            canvas.drawRoundRect(box, radius, radius, fill);
            int save = canvas.save();
            Path clip = new Path();
            clip.addRoundRect(box, radius, radius, Path.Direction.CW);
            canvas.clipPath(clip);
            float top = b.bottom - b.height() * level;
            Path wave = new Path();
            wave.moveTo(b.left, b.bottom);
            float amp = Math.min(b.height() * 0.06f, 4f);
            for (float x = b.left; x <= b.right; x += 4f) {
                wave.lineTo(x, top + (float) Math.sin((x - b.left) / b.width() * Math.PI * 4) * amp);
            }
            wave.lineTo(b.right, b.bottom);
            wave.close();
            canvas.drawPath(wave, water);
            canvas.restoreToCount(save);
            float inset = rim.getStrokeWidth() / 2f;
            canvas.drawRoundRect(new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset), radius, radius, rim);
        }

        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
