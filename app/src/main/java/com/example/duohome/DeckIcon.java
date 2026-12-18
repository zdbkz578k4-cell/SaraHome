package com.example.duohome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The line icons of the home: tabs, media buttons and the top row (moved out of the old HomeDeck). */
final class DeckIcon extends Drawable {
    static final int BOOK = 2, RADIO = 3, APPS = 5, DOTS = 6, WIFI = 7, SUN = 8,
            MOON = 9, PLAY = 10, PAUSE = 11, PREV = 12, NEXT = 13, NOTE = 14,
            GEAR = 16, PIN = 17, DOWNLOAD = 18, BOLT = 19, SLIDERS = 20;
    private final int type;
    private final int size;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    DeckIcon(int type, int color, int size) {
        this.type = type;
        this.size = Math.max(1, size);
        stroke.setColor(color);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setColor(color);
        fill.setStyle(Paint.Style.FILL);
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }

    @Override
    public void draw(Canvas c) {
        android.graphics.Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        if (s <= 0) return;
        c.save();
        c.translate(b.exactCenterX() - 12 * s, b.exactCenterY() - 12 * s);
        c.scale(s, s);
        // The play controls keep the mockup's left-to-right drawing in Arabic too.
        Path p = new Path();
        switch (type) {
            case BOOK:
                p.moveTo(4, 5); p.quadTo(4, 3, 6, 3); p.lineTo(19, 3); p.lineTo(19, 19); p.lineTo(6, 19);
                p.quadTo(4, 19, 4, 21); p.close(); p.moveTo(4, 19); p.lineTo(4, 5);
                c.drawPath(p, stroke);
                break;
            case RADIO: {
                c.drawCircle(12, 12, 2, stroke);
                RectF r6 = new RectF(6, 6, 18, 18), r10 = new RectF(2, 2, 22, 22);
                c.drawArc(r6, 135, 90, false, stroke);
                c.drawArc(r6, -45, 90, false, stroke);
                c.drawArc(r10, 135, 90, false, stroke);
                c.drawArc(r10, -45, 90, false, stroke);
                break;
            }
            case APPS:
                c.drawRoundRect(new RectF(4, 4, 10, 10), 1.5f, 1.5f, stroke);
                c.drawRoundRect(new RectF(14, 4, 20, 10), 1.5f, 1.5f, stroke);
                c.drawRoundRect(new RectF(4, 14, 10, 20), 1.5f, 1.5f, stroke);
                c.drawRoundRect(new RectF(14, 14, 20, 20), 1.5f, 1.5f, stroke);
                break;
            case DOTS:
                for (int y = 5; y <= 19; y += 7) for (int x = 5; x <= 19; x += 7) c.drawCircle(x, y, 1.6f, fill);
                break;
            case WIFI:
                p.moveTo(2, 9); p.quadTo(12, 1.5f, 22, 9);
                p.moveTo(5, 12.5f); p.quadTo(12, 6.5f, 19, 12.5f);
                p.moveTo(8.5f, 16); p.quadTo(12, 13.2f, 15.5f, 16);
                c.drawPath(p, stroke);
                c.drawCircle(12, 19.5f, 1.2f, fill);
                break;
            case SUN:
                c.drawCircle(12, 12, 4, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                    c.drawLine(12 + cx * 8, 12 + cy * 8, 12 + cx * 10, 12 + cy * 10, stroke);
                }
                break;
            case MOON: {
                Path outer = new Path();
                outer.addCircle(11, 13, 8, Path.Direction.CW);
                Path bite = new Path();
                bite.addCircle(16.5f, 8, 6.5f, Path.Direction.CW);
                outer.op(bite, Path.Op.DIFFERENCE);
                c.drawPath(outer, stroke);
                break;
            }
            case PLAY:
                p.moveTo(8, 5); p.lineTo(19, 12); p.lineTo(8, 19); p.close();
                c.drawPath(p, fill);
                break;
            case PAUSE:
                c.drawRect(7, 5, 11, 19, fill);
                c.drawRect(13, 5, 17, 19, fill);
                break;
            case PREV:
                c.drawRect(6, 6, 8, 18, fill);
                p.moveTo(9.5f, 12); p.lineTo(18, 6); p.lineTo(18, 18); p.close();
                c.drawPath(p, fill);
                break;
            case NEXT:
                c.drawRect(16, 6, 18, 18, fill);
                p.moveTo(14.5f, 12); p.lineTo(6, 18); p.lineTo(6, 6); p.close();
                c.drawPath(p, fill);
                break;
            case GEAR: {
                c.drawCircle(12, 12, 3, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                    c.drawLine(12 + cx * 6.5f, 12 + cy * 6.5f, 12 + cx * 9.5f, 12 + cy * 9.5f, stroke);
                }
                c.drawCircle(12, 12, 6.5f, stroke);
                break;
            }
            case PIN:
                p.moveTo(12, 22); p.quadTo(4, 14, 4, 9.5f); p.quadTo(4, 2, 12, 2); p.quadTo(20, 2, 20, 9.5f);
                p.quadTo(20, 14, 12, 22); p.close();
                c.drawPath(p, stroke);
                c.drawCircle(12, 9.5f, 3, stroke);
                break;
            case DOWNLOAD:
                p.moveTo(12, 3); p.lineTo(12, 15); p.moveTo(7, 10); p.lineTo(12, 15); p.lineTo(17, 10);
                p.moveTo(4, 16); p.lineTo(4, 20); p.lineTo(20, 20); p.lineTo(20, 16);
                c.drawPath(p, stroke);
                break;
            case BOLT:
                p.moveTo(13, 2); p.lineTo(4, 14); p.lineTo(11, 14); p.lineTo(10, 22); p.lineTo(20, 9); p.lineTo(13, 9); p.close();
                c.drawPath(p, stroke);
                break;
            case SLIDERS:
                p.moveTo(4, 6); p.lineTo(20, 6); p.moveTo(4, 12); p.lineTo(20, 12); p.moveTo(4, 18); p.lineTo(20, 18);
                c.drawPath(p, stroke);
                c.drawCircle(9, 6, 2.2f, fill);
                c.drawCircle(15, 12, 2.2f, fill);
                c.drawCircle(7, 18, 2.2f, fill);
                break;
            case NOTE:
            default:
                p.moveTo(9, 18); p.lineTo(9, 5); p.lineTo(21, 3); p.lineTo(21, 16);
                c.drawPath(p, stroke);
                c.drawCircle(6, 18, 3, stroke);
                c.drawCircle(18, 16, 3, stroke);
                break;
        }
        c.restore();
    }

    @Override public void setAlpha(int a) { stroke.setAlpha(a); fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { stroke.setColorFilter(f); fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
