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
        return SaraMotion.level() == SaraMotion.OFF;
    }

    /**
     * 4.8.6-car: the touch feedback of everything that can be tapped (it replaces the TV edition's remote focus ring,
     * which never showed on a touch screen). While pressed the view dims a little and, parked, shrinks to 97%; while
     * driving it only dims, so nothing moves on the screen. One place for all the cards, buttons and rows.
     */
    static void pressable(View v, float cornerRadiusPx) {
        android.animation.StateListAnimator sla = new android.animation.StateListAnimator();
        sla.addState(new int[]{android.R.attr.state_pressed}, pressTo(v, true));
        sla.addState(new int[0], pressTo(v, false));
        v.setStateListAnimator(sla);
        android.graphics.drawable.GradientDrawable dim = new android.graphics.drawable.GradientDrawable();
        dim.setColor(0x1F000000);
        dim.setCornerRadius(cornerRadiusPx);
        android.graphics.drawable.StateListDrawable fg = new android.graphics.drawable.StateListDrawable();
        fg.addState(new int[]{android.R.attr.state_pressed}, dim);
        if (v.getForeground() == null) v.setForeground(fg);
    }

    private static android.animation.Animator pressTo(final View v, final boolean down) {
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(down ? 90L : 200L);
        a.setInterpolator(new DecelerateInterpolator());
        final float[] from = {1f};
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(android.animation.Animator animation) {
                from[0] = v.getScaleX();
            }
        });
        a.addUpdateListener(x -> {
            float to = down && SaraMotion.level() == SaraMotion.FULL ? 0.97f : 1f;
            float s = from[0] + (to - from[0]) * x.getAnimatedFraction();
            v.setScaleX(s);
            v.setScaleY(s);
        });
        return a;
    }

    /** 4.8.0: an M3-style spring when parked; while driving SaraMotion swaps it for a short, overshoot-free one. */
    private static android.view.ViewPropertyAnimator spring(android.view.ViewPropertyAnimator a, SaraMotion.Spring wanted) {
        SaraMotion.Spring s = SaraMotion.spatial(wanted);
        return a.setDuration(SaraMotion.cap(s.durationMs)).setInterpolator(s);
    }

    /** 1 زر التشغيل: a quick squeeze and back, a quarter of a second. */
    static void squash(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        spring(v.animate().scaleX(1f).scaleY(1f), SaraMotion.EXPRESSIVE_FAST).start();
    }

    /** 6 المفضلة: one beat when a favourite is added or taken away. */
    static void pulse(View v) {
        if (v == null || still()) return;
        v.animate().cancel();
        v.setScaleX(1.45f);
        v.setScaleY(1.45f);
        spring(v.animate().scaleX(1f).scaleY(1f), SaraMotion.EXPRESSIVE_DEFAULT).start();
    }

    /** 11 الليل والنهار: the button turns like a coin; {@code atEdge} runs when it is edge-on (the face changes then). */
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

    /** 15 تنبيه الأذان: the bell rings once, swinging less each time. */
    static void ring(View v) {
        if (v == null || still() || SaraMotion.driving()) return; // a swinging bell is a distraction on the road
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

    /** 9 نتيجة المباراة: the old figure rolls up and away, the new one comes up from below, like an odometer. */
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
            spring(v.animate().translationY(0f).alpha(1f), SaraMotion.EXPRESSIVE_FAST).start();
        }).start();
    }

    /** 3 (in the radial menu) buttons open out from the play button once. */
    static void bloom(View v, float fromX, float fromY, long delay) {
        if (v == null) return;
        if (still()) return;
        v.setTranslationX(fromX);
        v.setTranslationY(fromY);
        v.setScaleX(0.3f);
        v.setScaleY(0.3f);
        v.setAlpha(0f);
        spring(v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(delay),
                SaraMotion.EXPRESSIVE_DEFAULT).start();
    }

    /** The right-to-left layouts of Sara Home: is this view laid out from the right? */
    static boolean rtl(View v) {
        return v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    // ================================================================ 5 شريط التلاوة

    // ================================================================ 10 صفحات المباريات

    // ================================================================ 13 اسحب للتأكيد

    /**
     * A slider for what can't be undone (uninstalling an app, restoring settings): nothing happens unless the thumb is
     * dragged all the way. Let go before the end and it slides back.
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
        private ValueAnimator back;

        SwipeConfirm(Context context, String label, android.graphics.Typeface face, Runnable onConfirm) {
            super(context);
            this.label = label;
            this.onConfirm = onConfirm;
            ink.setTextAlign(Paint.Align.CENTER);
            if (face != null) ink.setTypeface(face);
            setContentDescription(label);
        }

        private void confirm() {
            if (done) return;
            if (back != null) back.cancel();
            progress = 1f;
            done = true;
            invalidate();
            postDelayed(onConfirm, 180);
        }






        @Override
        public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            // The screen reader can't drag: a double tap confirms, named after the slider's own words.
            if (!done) info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, label));
        }

        @Override
        public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
            if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
                confirm();
                return true;
            }
            return super.performAccessibilityAction(action, arguments);
        }

        void setAccent(int accent) {
            this.accent = accent;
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
                        confirm();
                    } else {
                        slideBack();
                    }
                    return true;
                default:
                    return false;
            }
        }

        private void slideBack() {
            if (back != null) back.cancel();
            back = ValueAnimator.ofFloat(progress, 0f);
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
            // The track sits a little inside the view, leaving room for the focus ring around it.
            float inset = 5f * getResources().getDisplayMetrics().density;
            canvas.save();
            canvas.translate(inset, inset);
            float w = getWidth() - 2f * inset;
            float h = getHeight() - 2f * inset;
            float r = h / 2f;
            boolean fromRight = rtl(this);
            paint.setColor(0x24FFFFFF);
            canvas.drawRoundRect(0, 0, w, h, r, r, paint);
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
            canvas.restore();
        }
    }

    /** A dark panel asking to drag the slider to the end; tapping «إلغاء» or outside leaves everything as it was. */
    static android.app.AlertDialog swipeDialog(android.app.Activity activity, String title, String message, String swipeLabel,
                                               final Runnable onConfirm) {
        float d = activity.getResources().getDisplayMetrics().density;
        MenuStyle.refresh(activity);
        android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        int pad = Math.round(22 * d);
        root.setPadding(pad, pad, pad, Math.round(16 * d));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(MenuStyle.c(0xF5101829));
        bg.setCornerRadius(22 * d);
        bg.setStroke(Math.max(2, Math.round(1.5f * d)), MenuStyle.c(0x55FFD27A));
        root.setBackground(bg);
        TextView head = new TextView(activity);
        head.setText(title);
        head.setTextSize(Fonts.size(18));
        head.setTextColor(MenuStyle.c(0xFFFFD27A));
        head.setTypeface(MenuStyle.font(activity, 700));
        root.addView(head);
        TextView body = new TextView(activity);
        body.setText(message);
        body.setTextSize(Fonts.size(14));
        body.setTextColor(MenuStyle.c(0xFFDCE2EC));
        body.setTypeface(MenuStyle.font(activity, 500));
        body.setLineSpacing(4 * d, 1f);
        body.setPadding(0, Math.round(10 * d), 0, Math.round(16 * d));
        root.addView(body);
        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity).setView(root).create();
        SwipeConfirm swipe = new SwipeConfirm(activity, swipeLabel, Fonts.of(700), () -> {
            dialog.dismiss();
            onConfirm.run();
        });
        // 66dp: the 56dp track and the room for its focus ring around it.
        root.addView(swipe, new android.widget.LinearLayout.LayoutParams(-1, Math.round(66 * d)));
        // Shown while the remote is on the slider (not in touch mode): how to confirm without dragging.
        TextView cancel = new TextView(activity);
        cancel.setText(L10n.t("إلغاء"));
        cancel.setTextSize(Fonts.size(14));
        cancel.setTextColor(MenuStyle.c(0xFFB0BDD6));
        cancel.setTypeface(MenuStyle.font(activity, 600));
        cancel.setGravity(android.view.Gravity.CENTER);
        cancel.setPadding(Math.round(22 * d), Math.round(10 * d), Math.round(22 * d), Math.round(10 * d));
        cancel.setClickable(true);
        cancel.setOnClickListener(v -> dialog.dismiss());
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
        return dialog;
    }

    // ================================================================ 7 حفظ السورة للرحلة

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

    // ================================================================ 8 الوقت الباقي للصلاة

    // ================================================================ 4.8.1: touch targets larger than they look

}
