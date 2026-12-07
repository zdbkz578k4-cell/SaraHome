package com.example.duohome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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

    /** ٦ المفضلة: one beat when a favourite is added or taken away. */
    static void pulse(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setScaleX(1.45f);
        v.setScaleY(1.45f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(new OvershootInterpolator(2.2f)).start();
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

    /** The right-to-left layouts of Sara Home: is this view laid out from the right? */
    static boolean rtl(View v) {
        return v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    // ================================================================ ٥ شريط التلاوة

    // ================================================================ ١٠ صفحات المباريات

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
                paint.setColor(TvFocus.lightTheme ? 0xFFB8862B : 0xFFFFD884); // 4.9.0: 4.7 gold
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
        body.setText(message + Lang.t("\nبالريموت: اضغط مطولاً على «موافق» فوق الشريط حتى نهايته."));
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

}
