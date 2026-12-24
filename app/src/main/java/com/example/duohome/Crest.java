package com.example.duohome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** A club's crest, on a white disc at night so that a dark one shows; a shield in the club's colours while there is none. */
final class Crest extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path shield = new Path();
    private final RectF place = new RectF();
    private final Matches.Club club;
    private final Bitmap picture;
    private final boolean disc;

    Crest(Context context, Matches matches, Matches.Club club, boolean day) {
        super(context);
        this.club = club;
        this.picture = matches.crest(club);
        this.disc = !day;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), side = Math.min(w, h);
        if (picture != null) {
            if (disc) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFFF8FAFC);
                c.drawCircle(w / 2f, h / 2f, side / 2f, paint);
            }
            float s = side * (disc ? 0.78f : 1f) / Math.max(picture.getWidth(), picture.getHeight());
            float pw = picture.getWidth() * s / 2f, ph = picture.getHeight() * s / 2f;
            place.set(w / 2f - pw, h / 2f - ph, w / 2f + pw, h / 2f + ph);
            c.drawBitmap(picture, null, place, paint);
            return;
        }
        // Drawn on a field 50 wide and 56 high.
        float s = side / 56f;
        c.save();
        c.translate(w / 2f - 25f * s, h / 2f - 28f * s);
        c.scale(s, s);
        shield.reset();
        shield.moveTo(25, 2);
        shield.cubicTo(33, 7, 41, 8, 48, 8);
        shield.lineTo(48, 28);
        shield.cubicTo(48, 42, 37, 50, 25, 54);
        shield.cubicTo(13, 50, 2, 42, 2, 28);
        shield.lineTo(2, 8);
        shield.cubicTo(9, 8, 17, 7, 25, 2);
        shield.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(club.first);
        c.drawPath(shield, paint);
        c.save();
        c.clipRect(25, 0, 50, 56);
        paint.setColor(club.second);
        c.drawPath(shield, paint);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f);
        paint.setColor(disc ? 0xCCFFFFFF : 0x660F172A);
        c.drawPath(shield, paint);
        c.restore();
    }
}
