package com.example.duohome;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.gestures.RotateGestureDetector;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.sources.GeoJsonSource;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * 5.4.0-car: the live map behind the home (the approved mockup «SmartTube مثبت داخل البطاقة · مع الملاحة»).
 *
 * MapLibre draws OpenStreetMap from OpenFreeMap (free, no key) in the home's own day and night looks
 * (assets/map, made by tools/map/make_styles.py). The map follows the car: the car stays low on the side away from
 * the card, its arrow turns with the way the car goes, and the map comes closer in town and draws back on the highway.
 *
 * 5.7.0-car: the map takes the touches the home does not (the approved mockups «التنقل من الخلفية» and «البوصلة»).
 * A touch on a place draws the way to it (NavGuide); one finger moves the map, two bring it closer or turn it, and
 * «مكاني» brings it back to the car. The compass turns the map between north up and the car's way up.
 */
final class MapBackdrop {

    /**
     * Where the car sits on the screen, as parts of its width (from the card's far side) and height; and how far across
     * out at the edge, beside the larger sources' card of a wide screen ({@link #carAside}).
     */
    private static final float CAR_X = 0.19f, CAR_X_ASIDE = 0.069f;
    private static final float CAR_Y = 0.77f;
    /** With the car's way up the map leans forward, to show more of the road ahead. */
    private static final double TILT = 48;
    private static final String PREF_UP = "map_way_up";
    /** The speed beside the car while it is guided: on unless it is turned off in the settings. */
    static final String PREF_SPEED = "nav_speed";
    /** A speed heard longer ago than this is not the car's any more: a tunnel, or no signal. */
    private static final long SPEED_MS = 4000L;
    /** A map moved by hand goes back to the car after this long without a touch. */
    private static final long BACK_MS = 40_000L, BACK_GUIDING_MS = 15_000L;
    private static final String CREDIT = "OpenFreeMap · © OpenMapTiles · © OpenStreetMap";
    private static final String NOTHING = "{\"type\":\"FeatureCollection\",\"features\":[]}";

    final FrameLayout view;
    final NavGuide guide;
    /** The map with the car on it, without the buttons: what is seen through the glass cards. */
    private final FrameLayout scene;
    private MapGlass glass;
    private final HomeActivity home;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MapView map;
    private final CarMarker car;
    private final MapButtons.Round compass, locate;
    /** «إلى أين؟»: under the compass, or beside it where the sources are under it; not while a place is chosen. */
    private final MapButtons.Where where;
    private final MapButtons.Speed speed;
    /** The map's own buttons; gone while a page of the home has the map ({@link #lend}). */
    private final LinearLayout buttons;
    /** The car is being guided, by whichever of the three; and when the speed was last heard. */
    private boolean guided;
    private long speedAt;
    private Runnable search;
    private final TextView credit;
    private final FrameLayout.LayoutParams creditPlace;
    private final float u;
    private MapLibreMap ml;
    private Style style;
    private Boolean day;
    private boolean running;
    private boolean live;
    private double lat;
    private double lng;
    /** The way the car goes, in degrees; below 0 while it is not known. */
    private double heading = -1;
    private double kmh;
    private LocationManager locations;
    /** The last places used to work out the speed and the way, for a box that gives neither. */
    private double backLat, backLng;
    private long backAt;
    /** The place the map was last moved to, as the box gave it. */
    private double drawnLat, drawnLng;

    /** The driver moved the map: it stays where it was put, and the car moves on it. */
    private boolean free;
    /** Turned by two fingers: the compass's next touch sets it straight. */
    private boolean turned;
    /** The map is on its way back to the car: until it is there the car is drawn at its place on the map. */
    private boolean settling;
    private boolean wayUp;
    /** The car's place across the screen: the home's, and a page's that has the map ({@link #lend}); 0 without one. */
    private float carAt = CAR_X, carBeside;
    /** The free room beside the bottom bar, on each of its sides. */
    private float barSide;
    private boolean guideWayUp = true;
    private int guideState = NavGuide.NONE;
    private long drawnAt;
    private long touchedAt = -1;
    private Runnable navListener;
    /** The glass of the home's cards, and of the page that has the map now. */
    private List<MapGlass.Pane> cards = new ArrayList<>(), paper = new ArrayList<>();
    /** The places found by their name, while they stand on the map as numbered pins, and which of them is chosen. */
    private List<PlaceSearch.Place> found;
    private int chosen;
    private IntConsumer picked;
    /** When the GPS last gave a place (nanoseconds since the box started), or 0. */
    private long gpsAt;

    private final Runnable back = this::follow;

    private final LocationListener moved = new LocationListener() {
        @Override
        public void onLocationChanged(Location location) {
            heard(location);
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
        wayUp = home.prefs.getBoolean(PREF_UP, false);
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
        map.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        view = new FrameLayout(home) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) touchedAt = e.getDownTime();
                return super.dispatchTouchEvent(e);
            }
        };
        scene = new FrameLayout(home);
        view.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        scene.addView(map, new FrameLayout.LayoutParams(-1, -1));

        car = new CarMarker(home);
        int box = Math.round(150 * u);
        // Placed from the left edge whatever the language (its place is worked out in screen pixels).
        scene.addView(car, new FrameLayout.LayoutParams(box, box, Gravity.TOP | Gravity.LEFT));

        credit = new TextView(home);
        credit.setText(CREDIT);
        credit.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9 * u);
        credit.setTypeface(Fonts.of(400));
        credit.setTextDirection(View.TEXT_DIRECTION_LTR);
        creditPlace = new FrameLayout.LayoutParams(-2, -2);
        scene.addView(credit, creditPlace);
        creditAt(Gravity.START, 12 * u, 6 * u);
        view.setLayoutDirection(L10n.dir());

        // The compass at the corner away from the card, «مكاني» beside it, and «إلى أين؟» under it where there is room.
        boolean wide = dm.widthPixels >= 1812 * u; // the larger sources' card leaves it 216 points at the edge (CarDeck)
        int size = Math.round((wide ? 68 : 58) * u), edge = Math.round((wide ? 34 : 20) * u), gap = Math.round(14 * u);
        compass = new MapButtons.Round(home, true, u, L10n.t("البوصلة"), this::tapCompass);
        locate = new MapButtons.Round(home, false, u, L10n.t("مكاني"), this::follow);
        where = new MapButtons.Where(home, u, () -> {
            if (search != null) search.run();
        });
        buttons = column(LinearLayout.VERTICAL);
        LinearLayout row = column(LinearLayout.HORIZONTAL);
        row.addView(locate, beside(size, size, gap));
        if (!wide) row.addView(where, beside(-2, size, gap));
        row.addView(compass, beside(size, size, 0));
        buttons.addView(row, new LinearLayout.LayoutParams(-2, -2));
        if (wide) {
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, Math.round(66 * u));
            wl.topMargin = Math.round(18 * u);
            buttons.addView(where, wl);
        }
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        bl.setMarginEnd(edge);
        bl.topMargin = edge;
        view.addView(buttons, bl);
        locate.setVisibility(View.GONE);
        speed = new MapButtons.Speed(home, u);
        speed.setVisibility(View.GONE);
        int circle = Math.round(MapButtons.Speed.SIZE * u);
        view.addView(speed, new FrameLayout.LayoutParams(circle, circle, Gravity.TOP | Gravity.LEFT));

        guide = new NavGuide(home);
        guide.setListener(this::guideChanged);

        double[] here = Places.here(home.prefs);
        lat = here[0];
        lng = here[1];
        map.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                camera(0);
                place();
            }
        });
        map.addOnDidFailLoadingMapListener(why -> android.util.Log.w("SaraHome", "map: failed: " + why));
        map.getMapAsync(m -> {
            ml = m;
            m.getUiSettings().setAttributionEnabled(false);
            m.getUiSettings().setLogoEnabled(false);
            m.getUiSettings().setCompassEnabled(false);
            m.getUiSettings().setTiltGesturesEnabled(false);
            map.setMaximumFps(30);
            // It has no use for keys. With the focus after one (a wheel's, a keyboard's) Android lays its shade over the whole
            // map, 30% darker on Android 13, and touches do not take it away. (Said here: MapLibre takes the focus as it starts.)
            map.setFocusable(false);
            m.setMinZoomPreference(3);
            m.setMaxZoomPreference(18);
            m.addOnCameraMoveStartedListener(why -> {
                if (why == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) byHand();
            });
            m.addOnCameraMoveListener(this::place);
            m.addOnCameraIdleListener(() -> {
                if (free) waitBack();
            });
            m.addOnRotateListener(new MapLibreMap.OnRotateListener() {
                @Override
                public void onRotateBegin(RotateGestureDetector d) {
                    turned = true;
                }

                @Override
                public void onRotate(RotateGestureDetector d) {
                }

                @Override
                public void onRotateEnd(RotateGestureDetector d) {
                }
            });
            m.addOnMapClickListener(p -> {
                // While it guides, a touch by mistake does not throw the way away: a long one chooses another place.
                if (found != null) pick(p);
                else if (carBeside == 0 && guide.state() != NavGuide.GUIDING) goTo(p.getLatitude(), p.getLongitude(), null, false);
                return true;
            });
            m.addOnMapLongClickListener(p -> {
                if (found == null && carBeside == 0) goTo(p.getLatitude(), p.getLongitude(), null, false);
                return true;
            });
            Boolean d = day;
            day = null;
            setDay(d != null ? d : startDay);
            camera(0);
        });
        setDay(startDay);
    }

    private LinearLayout column(int way) {
        LinearLayout l = new LinearLayout(home);
        l.setOrientation(way);
        l.setGravity(Gravity.END);
        l.setClipChildren(false);
        l.setClipToPadding(false);
        return l;
    }

    private static LinearLayout.LayoutParams beside(int w, int h, int gap) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.setMarginEnd(gap);
        return l;
    }

    /** Told whenever the way, the next turn or its distance changed. */
    void setNavListener(Runnable r) {
        navListener = r;
    }

    /** What the button «إلى أين؟» opens. */
    void setSearch(Runnable r) {
        search = r;
    }

    double lat() {
        return lat;
    }

    double lng() {
        return lng;
    }

    double kmh() {
        return kmh;
    }

    /** Where the car stands on the screen while the map follows it. */
    PointF carPlace() {
        return new PointF(carX(map.getWidth()), CAR_Y * map.getHeight());
    }

    /** The map follows the car: it stands at {@link #carPlace}. */
    boolean onCar() {
        return !free;
    }

    /** One of the three guides the car now, or none does: with it the car's speed is shown. Asked again every second. */
    void guided(boolean on, float barSide) {
        guided = on;
        this.barSide = barSide;
        placeSpeed();
    }

    /** The speed on the car's far side; under the car where it stands at the screen's edge, clear of the bottom bar. */
    private void placeSpeed() {
        boolean on = guided && buttons.getVisibility() == View.VISIBLE && home.prefs.getBoolean(PREF_SPEED, true)
                && SystemClock.elapsedRealtime() - speedAt < SPEED_MS;
        if (on) {
            PointF car = carPlace();
            float half = MapButtons.Speed.SIZE * u / 2f;
            boolean edge = carAt < CAR_X, left = L10n.rtl();
            float over = edge ? Math.max(0f, (left ? car.x : map.getWidth() - car.x) + half + 8 * u - barSide) : 131 * u;
            speed.setTranslationX(car.x - half + (left ? -over : over));
            speed.setTranslationY(edge ? car.y + 46 * u : car.y - half);
            speed.show(kmh);
        }
        speed.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** The box has said where the car is; until then the map only knows its city. */
    boolean live() {
        return live;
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
        }
        if (guide.state() != NavGuide.READY && found == null) {
            free = false;
            turned = false;
            camera(0);
        }
        place();
        listen();
    }

    void pause() {
        if (!running) return;
        running = false;
        handler.removeCallbacks(back);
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
        compass.setDay(d);
        locate.setDay(d);
        where.setDay(d);
        speed.setDay(d);
        if (glass != null) glass.setDay(d);
        if (ml == null) return;
        String json = asset(d ? "map/day.json" : "map/night.json");
        if (json == null) return;
        if (L10n.isEnglish()) json = json.replace("\"name:ar\"", "\"name:en\"");
        style = null;
        ml.setStyle(new Style.Builder().fromJson(json).withImage("pin", pin(0xFFEF4444, 1f, null)), s -> {
            style = s;
            drawWay();
            drawFound();
        });
    }

    /** The home's cards and the map's buttons as glass, or on their own grounds; true when they are glass. */
    boolean useGlass(boolean on) {
        if (on && glass == null) {
            glass = MapGlass.create(scene, home.prefs, u, asset("map/glass.agsl"));
            if (glass != null && day != null) glass.setDay(day);
        } else if (!on && glass != null) {
            glass.remove();
            glass = null;
        }
        compass.setGlass(glass != null);
        locate.setGlass(glass != null);
        where.setGlass(glass != null);
        speed.setGlass(glass != null);
        return glass != null;
    }

    MapGlass glass() {
        return glass;
    }

    /** The home's cards the map is seen through. */
    void setPanes(List<MapGlass.Pane> cards) {
        this.cards = cards;
        panes();
    }

    /** The glass cards with those of the page that has the map, and with the map's own buttons. */
    private void panes() {
        if (glass == null) return;
        List<MapGlass.Pane> all = new ArrayList<>(cards);
        all.addAll(paper);
        all.add(new MapGlass.Pane(compass, Float.MAX_VALUE, true));
        all.add(new MapGlass.Pane(locate, Float.MAX_VALUE, true));
        all.add(new MapGlass.Pane(where, Float.MAX_VALUE, true));
        all.add(new MapGlass.Pane(speed, Float.MAX_VALUE, true));
        glass.setPanes(all.toArray(new MapGlass.Pane[0]));
    }

    /** A page of the home stands over the map now, with these glass cards of its own; the map's buttons are gone meanwhile. */
    void lend(List<MapGlass.Pane> paper) {
        this.paper = paper;
        buttons.setVisibility(View.GONE);
        placeSpeed();
        panes();
    }

    /**
     * The page leaves the map only so many pixels at the side away from the card: the car goes to their middle, and whose
     * map it is stands {@code over} pixels above the foot of the screen.
     */
    void lend(List<MapGlass.Pane> paper, int beside, int over) {
        lend(paper);
        carBeside = beside / 2f / Math.max(1, view.getWidth());
        creditAt(Gravity.END, 26 * u, over);
        follow();
    }

    /** The page is closed: the map is the home's again, and follows the car. */
    void giveBack() {
        paper = new ArrayList<>();
        carBeside = 0;
        creditAt(Gravity.START, 12 * u, 6 * u);
        buttons.setVisibility(View.VISIBLE);
        placeSpeed();
        panes();
        follow();
    }

    private void creditAt(int side, float edge, float foot) {
        creditPlace.gravity = Gravity.BOTTOM | side;
        creditPlace.setMarginStart(Math.round(edge));
        creditPlace.setMarginEnd(Math.round(edge));
        creditPlace.bottomMargin = Math.round(foot);
        credit.setLayoutParams(creditPlace);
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

    /** A pin, its foot at the bottom of the picture: red with a dot on the place chosen, or with a number of its own. */
    private Bitmap pin(int color, float size, String number) {
        float k = u * size;
        Bitmap b = Bitmap.createBitmap(Math.round(54 * k), Math.round(70 * k), Bitmap.Config.ARGB_8888);
        b.setDensity(Math.round(160 * u));
        Canvas c = new Canvas(b);
        c.scale(k, k);
        Path p = new Path();
        p.moveTo(27, 67);
        p.cubicTo(27, 67, 50, 42, 50, 26);
        p.arcTo(new RectF(4, 3, 50, 49), 0, -180);
        p.cubicTo(4, 42, 27, 67, 27, 67);
        p.close();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setShadowLayer(3, 0, 1.5f, 0x66000000);
        c.drawPath(p, paint);
        paint.clearShadowLayer();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(Color.WHITE);
        c.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
        if (number == null) {
            c.drawCircle(27, 26, 9, paint);
        } else {
            paint.setTypeface(Fonts.of(700));
            paint.setTextSize(25);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(number, 27, 35, paint);
        }
        return b;
    }

    // ---------------------------------------------------------------- the camera

    /** The car's place on the screen: low, on the side away from the card. */
    private float carX(int w) {
        float at = carBeside > 0 ? carBeside : carAt;
        return (L10n.rtl() ? at : 1f - at) * w;
    }

    /** The car moves out to the screen's edge (1), or back to its own place (0): CarDeck knows what stands there. */
    void carAside(float part) {
        float at = CAR_X + (CAR_X_ASIDE - CAR_X) * part;
        if (at == carAt) return;
        carAt = at;
        if (free || carBeside > 0) return;
        settling = true;
        camera(700);
        place();
    }

    private boolean wayUp() {
        return guide.state() == NavGuide.GUIDING ? guideWayUp : wayUp;
    }

    /** The map round the car, unless the driver moved it. */
    private void camera(int ms) {
        if (free) return;
        int w = map.getWidth(), h = map.getHeight();
        if (w == 0 || h == 0) return;
        boolean up = wayUp();
        // Closer in town, farther on the highway.
        double zoom = !live ? 15.5 : (up ? 16.5 : 16.0) - Math.max(0, Math.min(2, (kmh - 20) / 40));
        look(lat, lng, zoom, up && heading >= 0 ? heading : 0, up ? TILT : 0, carX(w), CAR_Y * h, ms);
    }

    /** Puts a place of the map at a point of the screen. */
    private void look(double toLat, double toLng, double zoom, double bearing, double tilt, float x, float y, int ms) {
        int w = map.getWidth(), h = map.getHeight();
        if (ml == null || w == 0 || h == 0) return;
        // The camera's middle is moved to the point on the screen by padding the far sides.
        double left = Math.max(0, 2 * x - w), right = Math.max(0, w - 2 * x);
        double top = Math.max(0, 2 * y - h), bottom = Math.max(0, h - 2 * y);
        CameraPosition pos = new CameraPosition.Builder()
                .target(new LatLng(toLat, toLng))
                .zoom(zoom)
                .bearing(bearing)
                .tilt(tilt)
                .padding(left, top, right, bottom)
                .build();
        if (ms > 0) {
            ml.easeCamera(CameraUpdateFactory.newCameraPosition(pos), ms, new MapLibreMap.CancelableCallback() {
                @Override
                public void onCancel() {
                }

                @Override
                public void onFinish() {
                    settling = false;
                    place();
                }
            });
        } else {
            settling = false;
            ml.moveCamera(CameraUpdateFactory.newCameraPosition(pos));
        }
    }

    /** The car, its arrow and the compass where the camera now has them. */
    private void place() {
        int w = map.getWidth(), h = map.getHeight();
        if (w == 0 || h == 0) return;
        float x = carX(w), y = CAR_Y * h, bearing = 0;
        if (ml != null) {
            bearing = (float) ml.getCameraPosition().bearing;
            if (free || settling) {
                PointF p = ml.getProjection().toScreenLocation(new LatLng(lat, lng));
                x = p.x;
                y = p.y;
            }
        }
        compass.setBearing(bearing);
        car.setRotation(heading >= 0 ? (float) heading - bearing : 0);
        car.setTranslationX(x - car.getLayoutParams().width / 2f);
        car.setTranslationY(y - car.getLayoutParams().height / 2f);
        int see = free ? View.VISIBLE : View.GONE;
        if (locate.getVisibility() != see) locate.setVisibility(see);
    }

    /** True when the finger now on the screen came down on the map (the home's sideways swipe leaves it alone). */
    boolean took(long downTime) {
        return touchedAt == downTime;
    }

    private void byHand() {
        free = true;
        settling = false;
        waitBack();
        place();
    }

    /** Back to the car by itself after a while; not while the driver looks at a way before starting it. */
    private void waitBack() {
        handler.removeCallbacks(back);
        if (found != null) return;
        int s = guide.state();
        if (s == NavGuide.ASKING || s == NavGuide.READY || s == NavGuide.FAILED) return;
        handler.postDelayed(back, s == NavGuide.GUIDING ? BACK_GUIDING_MS : BACK_MS);
    }

    /** «مكاني»: the map goes back to the car and follows it. */
    private void follow() {
        handler.removeCallbacks(back);
        settling = true;
        free = false;
        turned = false;
        camera(700);
        place();
    }

    /** The compass: a map turned by hand goes back to the north; else north up and the car's way up take turns. */
    private void tapCompass() {
        boolean up = !turned && !wayUp();
        turned = false;
        if (guide.state() == NavGuide.GUIDING) {
            guideWayUp = up;
        } else {
            wayUp = up;
            home.prefs.edit().putBoolean(PREF_UP, up).apply();
        }
        if (up || !free) {
            follow();
        } else if (ml != null) {
            CameraPosition now = ml.getCameraPosition();
            ml.easeCamera(CameraUpdateFactory.newCameraPosition(
                    new CameraPosition.Builder(now).bearing(0).tilt(0).build()), 500);
        }
    }

    // ---------------------------------------------------------------- the way to a place

    /**
     * The way to a place: one touched on the map, or one found by its name, which is driven to at once ({@code start}).
     * False while the box has not said where the car is.
     */
    boolean goTo(double toLat, double toLng, String name, boolean start) {
        if (!live) {
            L10n.toast(home, L10n.t("لم يصل موقع السيارة بعد. انتظر الإشارة ثم أعد المحاولة"), Toast.LENGTH_LONG).show();
            return false;
        }
        guide.to(toLat, toLng, name, start, lat, lng, kmh > 5 ? heading : -1);
        return true;
    }

    /** «أعد المحاولة» after the service did not answer. */
    void retry() {
        guide.again(lat, lng, kmh > 5 ? heading : -1);
    }

    private void guideChanged(boolean newWay) {
        int before = guideState;
        guideState = guide.state();
        if (newWay || before != guideState) {
            drawWay();
            credits();
        }
        if (before != guideState) {
            where.setVisibility(guide.active() ? View.GONE : View.VISIBLE);
            if (found != null) {
                // The places found keep the map until their page is closed.
            } else if (guideState == NavGuide.READY) {
                wholeWay();
            } else if (guideState == NavGuide.GUIDING) {
                guideWayUp = true;
                snap();
                follow();
            } else if (guideState == NavGuide.NONE || guideState == NavGuide.ARRIVED) {
                follow();
            }
        }
        if (navListener != null) navListener.run();
    }

    /** Whose work is on the map now. */
    private void credits() {
        credit.setText(CREDIT + (guide.route() != null ? " · OSRM" : "") + (found != null && !found.isEmpty() ? " · Nominatim · OSRM" : ""));
    }

    /** The way (what is left of it) and the pin, on the map. */
    private void drawWay() {
        if (style == null) return;
        drawnAt = SystemClock.elapsedRealtime();
        GeoJsonSource line = style.getSourceAs("route"), end = style.getSourceAs("pin");
        Route r = guide.route();
        if (line != null) line.setGeoJson(r == null ? NOTHING : r.line(guide.spot()));
        if (end != null) {
            end.setGeoJson(!guide.active() ? NOTHING : String.format(Locale.US,
                    "{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]}", guide.toLng(), guide.toLat()));
        }
    }

    /** The whole way, north up, on the free part of the map beside the dial. */
    void wholeWay() {
        Route r = guide.route();
        int w = map.getWidth(), h = map.getHeight();
        if (r == null || w == 0 || h == 0) return;
        double x0 = 1, x1 = 0, y0 = 1, y1 = 0;
        int from = guide.spot() != null && guide.state() == NavGuide.GUIDING ? guide.spot().leg : 0;
        for (int i = from; i < r.lat.length; i++) {
            double x = (r.lng[i] + 180) / 360, y = mercator(r.lat[i]);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        // The home's own measures (CarDeck): the small sources stand 348 from the middle, the bottom bar takes 125.
        float k = Math.min(w / 1280f, h / 720f);
        float left = 130 * k, right = w / 2f - 388 * k, top = 120 * k, bottom = h - 160 * k;
        if (right - left < 260 * k) {
            left = 44 * k;
            top = 170 * k;
        }
        fit(x0, x1, y0, y1, left, right, top, bottom);
    }

    /**
     * Places of the square map of the world ({@link #mercator}), north up, in a free part of the screen given from the
     * side away from the card. The map stays there until the driver moves it, or for a while.
     */
    private void fit(double x0, double x1, double y0, double y1, float left, float right, float top, float bottom) {
        int w = map.getWidth();
        double world = 512 * u;
        double zoom = Math.log(Math.min((right - left) / Math.max(1e-9, (x1 - x0) * world),
                (bottom - top) / Math.max(1e-9, (y1 - y0) * world))) / Math.log(2);
        double y = Math.PI * (1 - (y0 + y1));
        float mid = (left + right) / 2;
        free = true;
        turned = false;
        settling = false;
        look(Math.toDegrees(Math.atan(Math.sinh(y))), (x0 + x1) / 2 * 360 - 180, Math.min(16.5, Math.max(3, zoom)), 0, 0,
                L10n.rtl() ? mid : w - mid, (top + bottom) / 2, 700);
        waitBack();
        place();
    }

    // ---------------------------------------------------------------- the places found by their name

    /**
     * What was found stands on the map as numbered pins, all of them and the car in the free part of the screen (from the
     * side away from the page: {@code left} to {@code right}). A touch on a pin is told to {@code picked}.
     */
    void showFound(List<PlaceSearch.Place> places, int which, float left, float right, float top, float bottom, IntConsumer picked) {
        boolean again = places == found;
        found = places;
        chosen = which;
        this.picked = picked;
        drawFound();
        credits();
        if (again || places.isEmpty() || map.getWidth() == 0) return;
        double x0 = 1, x1 = 0, y0 = 1, y1 = 0;
        for (int i = live ? -1 : 0; i < places.size(); i++) {
            double x = ((i < 0 ? lng : places.get(i).lng) + 180) / 360, y = mercator(i < 0 ? lat : places.get(i).lat);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        fit(x0, x1, y0, y1, left, right, top, bottom);
    }

    void hideFound() {
        found = null;
        picked = null;
        drawFound();
        credits();
    }

    private void drawFound() {
        GeoJsonSource source = style == null ? null : style.getSourceAs("found");
        if (source == null) return;
        if (found == null || found.isEmpty()) {
            source.setGeoJson(NOTHING);
            return;
        }
        StringBuilder b = new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[");
        for (int i = 0; i < found.size(); i++) {
            boolean on = i == chosen;
            String image = (on ? "chosen" : "found") + (i + 1);
            if (style.getImage(image) == null) {
                style.addImage(image, pin(on ? 0xFFEF4444 : 0xFF475569, on ? 1.33f : 1f, String.valueOf(i + 1)));
            }
            if (i > 0) b.append(',');
            b.append(String.format(Locale.US, "{\"type\":\"Feature\",\"properties\":{\"pin\":\"%s\",\"over\":%d},\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]}}",
                    image, on ? 99 : found.size() - i, found.get(i).lng, found.get(i).lat));
        }
        source.setGeoJson(b.append("]}").toString());
    }

    /** The pin under a touch, the chosen one first and then the nearest. */
    private void pick(LatLng at) {
        PointF p = ml.getProjection().toScreenLocation(at);
        int best = -1;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < found.size(); i++) {
            PointF q = ml.getProjection().toScreenLocation(new LatLng(found.get(i).lat, found.get(i).lng));
            double far = Math.hypot(p.x - q.x, p.y - (q.y - 36 * u));
            if (far < 48 * u && far < least) {
                least = far;
                best = i;
            }
        }
        if (best >= 0 && best != chosen && picked != null) picked.accept(best);
    }

    /** A latitude's place on the square map of the world, 0 at the top to 1. */
    private static double mercator(double lat) {
        double s = Math.sin(Math.toRadians(lat));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    /** While it guides, the car is drawn on the road of the way, not beside it. */
    private void snap() {
        Route.Spot s = guide.spot();
        if (guide.state() != NavGuide.GUIDING || s == null || s.off > 25) return;
        lat = s.lat;
        lng = s.lng;
        if (heading < 0 || kmh < 5 || Math.abs(((s.bearing - heading + 540) % 360) - 180) < 60) heading = s.bearing;
    }

    // ---------------------------------------------------------------- following the car

    private void located(Location location) {
        boolean first = !live;
        double toLat = location.getLatitude(), toLng = location.getLongitude();
        live = true;
        long now = location.getElapsedRealtimeNanos() / 1_000_000L;
        double gone = Route.metresBetween(backLat, backLng, toLat, toLng);
        double seconds = (now - backAt) / 1000.0;
        boolean fresh = backAt > 0 && seconds > 0.5 && seconds < 20;
        kmh = location.hasSpeed() ? location.getSpeed() * 3.6 : fresh ? gone / seconds * 3.6 : 0;
        speedAt = SystemClock.elapsedRealtime();
        if (guided) placeSpeed();
        // A car that stands still is told of every second, for its speed: the map stays as it is.
        if (!first && Route.metresBetween(drawnLat, drawnLng, toLat, toLng) < 3) return;
        lat = drawnLat = toLat;
        lng = drawnLng = toLng;
        if (location.hasBearing() && location.getBearing() != 0f) { // exactly 0 is what a GPS says when it does not know
            if (kmh > 5) heading = location.getBearing();
        } else if (fresh && gone > 8 && kmh > 5) {
            heading = (Math.toDegrees(Math.atan2((lng - backLng) * Math.cos(Math.toRadians(lat)), lat - backLat)) + 360) % 360;
        }
        if (backAt == 0 || gone > 8 || seconds >= 20) {
            backLat = lat;
            backLng = lng;
            backAt = now;
        }
        guide.moved(lat, lng, kmh > 5 ? heading : -1);
        snap();
        car.setLive(true);
        // A long way is long to hand to the map: it is cut behind the car less often.
        if (guide.state() == NavGuide.GUIDING && SystemClock.elapsedRealtime() - drawnAt
                > (guide.route().lat.length > 3000 ? 5000L : 900L)) drawWay();
        camera(first ? 0 : 900);
        place();
    }

    private boolean permitted() {
        return home.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || home.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * The box's own GPS first; the fused (or network) place fills in where the GPS is silent. 5.7.0-car: the fused
     * provider alone was asked before, for «balanced» places, which need not start the GPS at all.
     */
    private void listen() {
        if (!permitted()) return;
        LocationManager m = home.getSystemService(LocationManager.class);
        if (m == null) return;
        locations = m;
        boolean precise = home.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (precise) ask(m, LocationManager.GPS_PROVIDER);
        if (Build.VERSION.SDK_INT < 31 || !ask(m, LocationManager.FUSED_PROVIDER)) ask(m, LocationManager.NETWORK_PROVIDER);
    }

    private boolean ask(LocationManager m, String provider) {
        try {
            if (!m.isProviderEnabled(provider)) return false;
            Location last = m.getLastKnownLocation(provider);
            if (last != null && System.currentTimeMillis() - last.getTime() < 10 * 60_000L) heard(last);
            if (Build.VERSION.SDK_INT >= 31) {
                m.requestLocationUpdates(provider, new LocationRequest.Builder(1000L)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(), home.getMainExecutor(), moved);
            } else {
                m.requestLocationUpdates(provider, 1000L, 0f, moved, Looper.getMainLooper());
            }
            return true;
        } catch (SecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** One place at a time: while the GPS speaks, the other provider's places would make the car jump beside it. */
    private void heard(Location location) {
        long at = location.getElapsedRealtimeNanos();
        if (LocationManager.GPS_PROVIDER.equals(location.getProvider())) gpsAt = at;
        else if (gpsAt > 0 && at - gpsAt < 10_000_000_000L) return;
        located(location);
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
     * The car on the map: a white disc with a blue arrow and a soft beam the way it goes (the view itself is turned).
     * Grey and without the beam while the place is only the city's (no fix from the box yet).
     */
    private static final class CarMarker extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final Path beam = new Path();
        private boolean live;
        private boolean day = true;

        CarMarker(Context context) {
            super(context);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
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

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(live ? (day ? 0x332F80ED : 0x404FA8F5) : 0x2294A3B8);
            c.drawCircle(cx, cy, 34 * s, paint);
            paint.setColor(Color.WHITE);
            paint.setShadowLayer(6 * s, 0, 2 * s, 0x55000000);
            c.drawCircle(cx, cy, 24 * s, paint);
            paint.clearShadowLayer();

            arrow.reset();
            arrow.moveTo(cx, cy - 14 * s);
            arrow.lineTo(cx + 10 * s, cy + 12 * s);
            arrow.lineTo(cx, cy + 6 * s);
            arrow.lineTo(cx - 10 * s, cy + 12 * s);
            arrow.close();
            paint.setColor(blue);
            c.drawPath(arrow, paint);
        }
    }
}
