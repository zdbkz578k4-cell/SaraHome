package com.example.duohome;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.sources.Source;
import org.maplibre.android.style.sources.VectorSource;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 5.4.0-car: the live map behind the home (the approved mockup «SmartTube مثبت داخل البطاقة · مع الملاحة»).
 *
 * MapLibre draws OpenStreetMap from OpenFreeMap (free, no key) in the home's own day and night looks
 * (assets/map, made by tools/map/make_styles.py). The map is north up and follows the car: the car stays low on
 * the side away from the card, its arrow turns with the way the car goes, and the map comes closer in town and
 * draws back on the highway. It does not take touches: everything on the home stays where the driver expects it.
 */
final class MapBackdrop {

    /** Where the car sits on the screen, as parts of its width (from the card's far side) and height. */
    private static final float CAR_X = 0.19f;
    private static final float CAR_Y = 0.77f;

    final FrameLayout view;
    private final HomeActivity home;
    private final MapView map;
    private final CarMarker car;
    private final TextView credit;
    private final float u;
    private MapLibreMap ml;
    private Boolean day;
    private boolean running;
    private boolean live;
    private double lat;
    private double lng;
    private double zoom = 15.5;
    private LocationManager locations;

    private final LocationListener moved = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            follow(location);
        }

        @Override
        public void onProviderEnabled(String provider) {
        }

        @Override
        public void onProviderDisabled(String provider) {
        }

        @Override
        public void onStatusChanged(String provider, int status, Bundle extras) {
        }
    };

    /** The map, or null where it cannot be drawn (its library is missing for this box): the home keeps its plain backdrop. */
    static MapBackdrop create(HomeActivity home) {
        try {
            return new MapBackdrop(home);
        } catch (Throwable t) {
            android.util.Log.w("SaraHome", "map: off", t);
            return null;
        }
    }

    private MapBackdrop(HomeActivity home) {
        this.home = home;
        DisplayMetrics dm = home.getResources().getDisplayMetrics();
        u = Math.max(1f, Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f));
        boolean startDay = CarDeck.isDay(home.prefs);
        MapLibre.getInstance(home.getApplicationContext());
        MapLibreMapOptions options = new MapLibreMapOptions()
                .textureMode(true)
                .pixelRatio(u)
                .foregroundLoadColor(startDay ? 0xFFEDF0F4 : 0xFF0A1628)
                .logoEnabled(false)
                .attributionEnabled(false)
                .compassEnabled(false);
        map = new MapView(home, options);
        map.onCreate(null);

        view = new FrameLayout(home) {
            // The map does not move under a finger: touches go on to the home as before.
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                return true;
            }

            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return false;
            }
        };
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        view.addView(map, new FrameLayout.LayoutParams(-1, -1));

        car = new CarMarker(home);
        int box = Math.round(150 * u);
        // Placed from the left edge whatever the language (its place is worked out in screen pixels).
        view.addView(car, new FrameLayout.LayoutParams(box, box, Gravity.TOP | Gravity.LEFT));

        credit = new TextView(home);
        credit.setText("OpenFreeMap · © OpenMapTiles · © OpenStreetMap");
        credit.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9 * u);
        credit.setTypeface(Fonts.of(400));
        credit.setTextDirection(View.TEXT_DIRECTION_LTR);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        cl.setMarginStart(Math.round(12 * u));
        cl.bottomMargin = Math.round(6 * u);
        view.addView(credit, cl);
        view.setLayoutDirection(L10n.dir());

        double[] here = Places.here(home.prefs);
        lat = here[0];
        lng = here[1];
        map.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                placeCar();
                camera(false);
            }
        });
        map.addOnDidFailLoadingMapListener(why -> android.util.Log.w("SaraHome", "map: failed: " + why));
        map.addOnDidBecomeIdleListener(this::countNames);
        map.getMapAsync(m -> {
            ml = m;
            m.getUiSettings().setAllGesturesEnabled(false);
            m.getUiSettings().setAttributionEnabled(false);
            m.getUiSettings().setLogoEnabled(false);
            m.getUiSettings().setCompassEnabled(false);
            map.setMaximumFps(30);
            m.setMinZoomPreference(3);
            m.setMaxZoomPreference(18);
            Boolean d = day;
            day = null;
            setDay(d != null ? d : startDay);
            camera(false);
        });
        setDay(startDay);
    }

    // ---------------------------------------------------------------- life

    void resume() {
        if (running) return;
        running = true;
        map.onStart();
        map.onResume();
        if (!live) {
            double[] here = Places.here(home.prefs);
            lat = here[0];
            lng = here[1];
            camera(false);
        }
        listen();
    }

    void pause() {
        if (!running) return;
        running = false;
        stopListening();
        map.onPause();
        map.onStop();
    }

    void destroy() {
        pause();
        map.onDestroy();
    }

    void lowMemory() {
        map.onLowMemory();
    }

    // ---------------------------------------------------------------- the look

    /** The day or the night look, with the place names in the home's language. */
    void setDay(boolean d) {
        if (day != null && day == d) return;
        day = d;
        credit.setTextColor(d ? 0x99334155 : 0x99B8C6DA);
        car.setDay(d);
        if (ml == null) return;
        String json = asset(d ? "map/day.json" : "map/night.json");
        if (json == null) return;
        if (L10n.isEnglish()) json = json.replace("\"name:ar\"", "\"name:en\"");
        ml.setStyle(new Style.Builder().fromJson(json));
    }

    private String lastCount;

    /** How many names the loaded tiles hold and how many the map placed on the screen; logged when it changes. */
    private void countNames() {
        Style s = ml != null ? ml.getStyle() : null;
        if (s == null || !s.isFullyLoaded()) return;
        try {
            int placed = ml.queryRenderedFeatures(new RectF(0, 0, map.getWidth(), map.getHeight()),
                    "road-name", "place-small", "place-big", "water-name").size();
            int held = -1;
            Source src = s.getSource("omt");
            if (src instanceof VectorSource)
                held = ((VectorSource) src).querySourceFeatures(new String[]{"transportation_name", "place"}, null).size();
            String c = "map: names held=" + held + " placed=" + placed + " zoom=" + Math.round(ml.getCameraPosition().zoom * 10) / 10f;
            if (c.equals(lastCount)) return;
            lastCount = c;
            android.util.Log.i("SaraHome", c);
        } catch (Throwable t) {
            android.util.Log.w("SaraHome", "map: names: " + t);
        }
    }

    private String asset(String path) {
        try (InputStream in = home.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- following the car

    /** The car's place on the screen: low, on the side away from the card. */
    private float carX(int w) {
        return (L10n.rtl() ? CAR_X : 1f - CAR_X) * w;
    }

    private void placeCar() {
        int w = map.getWidth(), h = map.getHeight();
        if (w == 0 || h == 0) return;
        car.setTranslationX(carX(w) - car.getLayoutParams().width / 2f);
        car.setTranslationY(CAR_Y * h - car.getLayoutParams().height / 2f);
    }

    private void camera(boolean ease) {
        if (ml == null) return;
        int w = map.getWidth(), h = map.getHeight();
        if (w == 0 || h == 0) return;
        float x = carX(w), y = CAR_Y * h;
        // The camera's middle is moved to the car's place on the screen by padding the far sides.
        double left = Math.max(0, 2 * x - w), right = Math.max(0, w - 2 * x);
        double top = Math.max(0, 2 * y - h), bottom = Math.max(0, h - 2 * y);
        CameraPosition pos = new CameraPosition.Builder()
                .target(new LatLng(lat, lng))
                .zoom(zoom)
                .bearing(0)
                .tilt(0)
                .padding(left, top, right, bottom)
                .build();
        if (ease) {
            ml.easeCamera(CameraUpdateFactory.newCameraPosition(pos), 900);
        } else {
            ml.moveCamera(CameraUpdateFactory.newCameraPosition(pos));
        }
    }

    private void follow(Location location) {
        if (location == null) return;
        lat = location.getLatitude();
        lng = location.getLongitude();
        boolean wasLive = live;
        live = true;
        float kmh = location.hasSpeed() ? location.getSpeed() * 3.6f : 0f;
        // Closer in town, farther on the highway.
        zoom = 16.0 - Math.max(0f, Math.min(2f, (kmh - 20f) / 40f));
        if (location.hasBearing() && kmh > 5f) car.setHeading(location.getBearing());
        car.setLive(true);
        camera(wasLive);
    }

    private boolean permitted() {
        return home.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || home.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void listen() {
        if (!permitted()) return;
        LocationManager m = home.getSystemService(LocationManager.class);
        if (m == null) return;
        locations = m;
        boolean precise = home.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        String provider;
        if (Build.VERSION.SDK_INT >= 31 && m.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
            provider = LocationManager.FUSED_PROVIDER;
        } else if (precise && m.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            provider = LocationManager.GPS_PROVIDER;
        } else if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            provider = LocationManager.NETWORK_PROVIDER;
        } else {
            return;
        }
        try {
            Location last = m.getLastKnownLocation(provider);
            if (last != null && System.currentTimeMillis() - last.getTime() < 10 * 60_000L) follow(last);
            m.requestLocationUpdates(provider, 1000L, 3f, moved, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException ignored) {
        }
    }

    private void stopListening() {
        if (locations == null) return;
        try {
            locations.removeUpdates(moved);
        } catch (Exception ignored) {
        }
        locations = null;
    }

    // ---------------------------------------------------------------- the car

    /**
     * The car on the map: a white disc with a blue arrow and a soft beam the way it goes. Grey and without the beam
     * while the place is only the city's (no fix from the box yet).
     */
    private static final class CarMarker extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final Path beam = new Path();
        private float heading;
        private boolean live;
        private boolean day = true;

        CarMarker(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        void setHeading(float degrees) {
            heading = degrees;
            invalidate();
        }

        void setLive(boolean l) {
            if (live == l) return;
            live = l;
            invalidate();
        }

        void setDay(boolean d) {
            day = d;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float s = getWidth() / 150f;
            int blue = live ? 0xFF1E88E5 : 0xFF94A3B8;
            c.save();
            c.rotate(heading, cx, cy);
            if (live) {
                beam.reset();
                beam.moveTo(cx, cy);
                double half = Math.toRadians(24);
                float len = 72 * s;
                beam.lineTo(cx - (float) (Math.sin(half) * len), cy - (float) (Math.cos(half) * len));
                beam.quadTo(cx, cy - len * 1.12f, cx + (float) (Math.sin(half) * len), cy - (float) (Math.cos(half) * len));
                beam.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(new RadialGradient(cx, cy, len, 0x804FA8F5, 0x004FA8F5, Shader.TileMode.CLAMP));
                c.drawPath(beam, paint);
                paint.setShader(null);
            }
            c.restore();

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(live ? (day ? 0x332F80ED : 0x404FA8F5) : 0x2294A3B8);
            c.drawCircle(cx, cy, 34 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShadowLayer(6 * s, 0, 2 * s, 0x55000000);
            c.drawCircle(cx, cy, 24 * s, paint);
            paint.clearShadowLayer();

            c.save();
            c.rotate(heading, cx, cy);
            arrow.reset();
            arrow.moveTo(cx, cy - 14 * s);
            arrow.lineTo(cx + 10 * s, cy + 12 * s);
            arrow.lineTo(cx, cy + 6 * s);
            arrow.lineTo(cx - 10 * s, cy + 12 * s);
            arrow.close();
            paint.setColor(blue);
            c.drawPath(arrow, paint);
            c.restore();
        }
    }
}
