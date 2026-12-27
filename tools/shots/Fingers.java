import android.app.UiAutomation;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * What «adb shell input» cannot do on the emulator: two fingers on the screen (Fingers turn|zoom X Y DEGREES|TIMES),
 * Arabic words in the field where the cursor is (Fingers write WORDS), and the search key of the keyboard on the screen
 * (Fingers enter): a key sent by «input» is a real keyboard's, after which Android shows where the focus is.
 */
public final class Fingers {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("write") || a[0].equals("enter")) {
            inField(a.length > 1 ? a[1] : null);
            return;
        }
        boolean turn = a[0].equals("turn");
        float x = Float.parseFloat(a[1]), y = Float.parseFloat(a[2]), by = Float.parseFloat(a[3]);
        long down = SystemClock.uptimeMillis();
        int steps = 40;
        double r = 90, w = 0;
        send(down, MotionEvent.ACTION_DOWN, x, y, r, w, 1);
        send(down, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, x, y, r, w, 2);
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            if (turn) w = Math.toRadians(by * t);
            else r = 90 * Math.pow(by, t);
            Thread.sleep(16);
            send(down, MotionEvent.ACTION_MOVE, x, y, r, w, 2);
        }
        Thread.sleep(120);
        send(down, MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, x, y, r, w, 2);
        send(down, MotionEvent.ACTION_UP, x, y, r, w, 1);
        System.out.println(a[0] + " done");
    }

    /** The words written there, or the keyboard's search key when there are none. */
    private static void inField(String words) throws Exception {
        HandlerThread t = new HandlerThread("words");
        t.start();
        Class<?> link = Class.forName("android.app.IUiAutomationConnection");
        Object here = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        UiAutomation ui = UiAutomation.class.getDeclaredConstructor(Looper.class, link).newInstance(t.getLooper(), here);
        UiAutomation.class.getMethod("connect").invoke(ui);
        AccessibilityNodeInfo field = null;
        for (int i = 0; i < 20 && field == null; i++) {
            Thread.sleep(250);
            field = ui.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words);
        if (field == null) System.out.println("no field to write in");
        else if (words != null) System.out.println("write " + field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b));
        else System.out.println("search key " + field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId()));
        UiAutomation.class.getMethod("disconnect").invoke(ui);
        System.exit(0);
    }

    private static void send(long down, int action, float x, float y, double r, double w, int count) throws Exception {
        MotionEvent.PointerProperties[] p = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] c = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            p[i] = new MotionEvent.PointerProperties();
            p[i].id = i;
            p[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            c[i] = new MotionEvent.PointerCoords();
            double side = i == 0 ? Math.PI : 0;
            c[i].x = (float) (x + r * Math.cos(w + side));
            c[i].y = (float) (y + r * Math.sin(w + side));
            c[i].pressure = 1;
            c[i].size = 1;
        }
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, p, c, 0, 0, 1, 1, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        Object im;
        Class<?> k;
        try {
            k = Class.forName("android.hardware.input.InputManagerGlobal");
        } catch (ClassNotFoundException old) {
            k = Class.forName("android.hardware.input.InputManager");
        }
        im = k.getMethod("getInstance").invoke(null);
        k.getMethod("injectInputEvent", InputEvent.class, int.class).invoke(im, e, 2);
        e.recycle();
    }
}
