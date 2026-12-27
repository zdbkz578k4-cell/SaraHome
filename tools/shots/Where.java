import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Looper;
import java.util.List;
import java.util.Locale;

/**
 * What Android's own search (Google's, on the emulator) answers: Where LAT LNG ar|en WORDS/WORDS… («_» for a space). Asked
 * as the home asks it: near the place first, then anywhere.
 */
public final class Where {
    private static final double NEAR = 0.45;

    public static void main(String[] a) throws Exception {
        Looper.prepareMainLooper();
        Object thread = Class.forName("android.app.ActivityThread").getMethod("systemMain").invoke(null);
        Context system = (Context) thread.getClass().getMethod("getSystemContext").invoke(thread);
        Geocoder g = new Geocoder(system.createPackageContext("com.android.shell", 0), new Locale(a[2]));
        double lat = Double.parseDouble(a[0]), lng = Double.parseDouble(a[1]);
        System.out.println("where: Android's own search is here: " + Geocoder.isPresent());
        for (String words : a[3].replace('_', ' ').split("/")) {
            for (int pass = 0; pass < 2; pass++) {
                try {
                    List<Address> rows = pass == 0 ? g.getFromLocationName(words, 8, lat - NEAR, lng - NEAR, lat + NEAR, lng + NEAR) : g.getFromLocationName(words, 5);
                    System.out.println("where: «" + words + "» " + (pass == 0 ? "near" : "anywhere") + ": " + (rows == null ? "null" : rows.size()));
                    if (rows == null || rows.isEmpty()) continue;
                    for (Address r : rows) System.out.println("where:    name «" + r.getFeatureName() + "» premises «" + r.getPremises() + "» number «" + r.getSubThoroughfare() + "» road «" + r.getThoroughfare()
                            + "» quarter «" + r.getSubLocality() + "» town «" + r.getLocality() + "» at " + r.getLatitude() + "," + r.getLongitude() + " line «" + r.getAddressLine(0) + "»");
                    break;
                } catch (Exception e) {
                    System.out.println("where: «" + words + "»: " + e);
                }
            }
        }
        System.exit(0);
    }
}
