import android.media.audiofx.Visualizer;

/** How loud what the emulator plays is, on the whole (Loud SECONDS): the mean of its power and its highest peak. */
public final class Loud {
    public static void main(String[] a) throws Exception {
        Visualizer v = new Visualizer(0);
        v.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED);
        v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS);
        v.setEnabled(true);
        Visualizer.MeasurementPeakRms now = new Visualizer.MeasurementPeakRms();
        long end = System.currentTimeMillis() + 1000L * Integer.parseInt(a[0]);
        double sum = 0;
        int heard = 0, silent = 0, peak = -9600;
        while (System.currentTimeMillis() < end) {
            Thread.sleep(100);
            v.getMeasurementPeakRms(now);
            if (now.mRms <= -9000) {
                silent++;
                continue;
            }
            sum += Math.pow(10, now.mRms / 1000.0);
            heard++;
            peak = Math.max(peak, now.mPeak);
        }
        v.release();
        System.out.println(heard == 0 ? "loud: nothing heard" : String.format(java.util.Locale.US, "loud: %.1f dB, peak %.1f dB (%d readings, %d silent)", 10 * Math.log10(sum / heard), peak / 100.0, heard, silent));
        System.exit(0);
    }
}
