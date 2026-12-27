package sara.probe;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.util.Arrays;
import java.util.TreeSet;

/** For the emulator only: writes down all that Google Maps puts in its guidance notice, and keeps its arrows. */
public class Probe extends NotificationListenerService {
    private String last = "";

    @Override
    public void onListenerConnected() {
        for (StatusBarNotification s : getActiveNotifications()) onNotificationPosted(s);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (!s.getPackageName().equals("com.google.android.apps.maps")) return;
        StringBuilder b = new StringBuilder();
        try {
            Notification n = s.getNotification();
            b.append("id=").append(s.getId()).append(" tag=").append(s.getTag()).append(" channel=").append(n.getChannelId()).append(" category=").append(n.category)
                    .append(" group=").append(n.getGroup()).append(" flags=0x").append(Integer.toHexString(n.flags)).append(" ongoing=").append(s.isOngoing()).append(" color=").append(Integer.toHexString(n.color)).append('\n');
            Bundle x = n.extras;
            for (String k : new TreeSet<>(x.keySet())) b.append("  ").append(k).append(" = ").append(show(x.get(k))).append('\n');
            if (n.actions != null) for (Notification.Action a : n.actions) b.append("  action ").append(show(a.title)).append('\n');
            b.append("  large ").append(keep(n.getLargeIcon())).append("  small ").append(keep(n.getSmallIcon())).append('\n');
            views(b, "content", n.contentView);
            views(b, "big", n.bigContentView);
            views(b, "heads", n.headsUpContentView);
            if (n.contentView == null) views(b, "built", Notification.Builder.recoverBuilder(this, n).createContentView());
        } catch (Throwable t) {
            b.append("  !! ").append(t).append('\n');
        }
        String now = b.toString();
        if (now.equals(last)) return;
        last = now;
        try (FileWriter w = new FileWriter(new File(getFilesDir(), "notices.txt"), true)) {
            w.write("== " + System.currentTimeMillis() / 1000 + "\n" + now);
        } catch (Exception e) {
            android.util.Log.e("SaraProbe", "not kept", e);
        }
    }

    private String show(Object o) throws Exception {
        if (o == null) return "null";
        if (o instanceof CharSequence) {
            StringBuilder b = new StringBuilder("«").append(o).append("»");
            for (char c : o.toString().toCharArray()) if (c > 0x7F && !Character.isLetter(c) && !Character.isDigit(c)) b.append(String.format(" %04X", (int) c));
            return b.append(' ').append(o.getClass().getSimpleName()).toString();
        }
        if (o instanceof Icon) return "Icon " + keep((Icon) o);
        if (o instanceof Bitmap) return "Bitmap " + keep((Bitmap) o);
        if (o instanceof Object[]) return Arrays.deepToString((Object[]) o);
        if (o instanceof Bundle) {
            StringBuilder b = new StringBuilder("{");
            for (String k : new TreeSet<>(((Bundle) o).keySet())) b.append(k).append('=').append(show(((Bundle) o).get(k))).append("; ");
            return b.append('}').toString();
        }
        return o + " " + o.getClass().getSimpleName();
    }

    private String keep(Icon i) throws Exception {
        if (i == null) return "none";
        Drawable d = i.loadDrawable(this);
        return i.getType() + " " + (d == null ? "?" : keep(picture(d)));
    }

    private static Bitmap picture(Drawable d) {
        int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight());
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        return b;
    }

    private String keep(Bitmap p) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        p.compress(Bitmap.CompressFormat.PNG, 100, o);
        String name = p.getWidth() + "x" + p.getHeight() + "-" + Integer.toHexString(Arrays.hashCode(o.toByteArray())) + ".png";
        File f = new File(getFilesDir(), name);
        if (!f.exists()) try (FileOutputStream w = new FileOutputStream(f)) {
            w.write(o.toByteArray());
        }
        return name;
    }

    private void views(StringBuilder b, String what, RemoteViews r) throws Exception {
        if (r == null) return;
        b.append("  views ").append(what).append(" of ").append(r.getPackage()).append('\n');
        Context c = createPackageContext(r.getPackage(), Context.CONTEXT_IGNORE_SECURITY | Context.CONTEXT_INCLUDE_CODE);
        walk(b, r.apply(c, null), "    ");
    }

    private void walk(StringBuilder b, View v, String in) throws Exception {
        String id = "";
        try {
            if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId());
        } catch (Exception none) {
            id = "#" + v.getId();
        }
        b.append(in).append(v.getClass().getSimpleName()).append(' ').append(id).append(v.getVisibility() == View.VISIBLE ? "" : " (hidden)");
        if (v instanceof TextView) b.append(' ').append(show(((TextView) v).getText()));
        if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) b.append(" picture ").append(keep(picture(((ImageView) v).getDrawable())));
        b.append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(b, ((ViewGroup) v).getChildAt(i), in + "  ");
    }
}
