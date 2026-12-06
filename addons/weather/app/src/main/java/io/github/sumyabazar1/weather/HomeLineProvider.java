package io.github.sumyabazar1.weather;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The weather as one line under Clean Your TV's clock, through the launcher's game_day contract
 * (docs/modules.md): the owner names this package in the theme's {@code game_day} key. One row: the city and
 * the air quality on the small top line, "29° Partly cloudy" in the {@code headline} column, which launchers
 * that know it show as is instead of a countdown.
 *
 * <p>Home asks when it comes back on screen. A reading older than {@link Forecast#REFRESH_MS} starts one fetch
 * in the background, and {@code notifyChange} tells Home when it lands. Nothing runs while Home is not asking.
 * A reading older than {@link #STALE_MS} is not shown at all. Only what Home shows is in the row: no
 * coordinates, links or accounts.
 */
public final class HomeLineProvider extends ContentProvider {
    static final String AUTHORITY = "io.github.sumyabazar1.weather.home";
    static final Uri TURNS = Uri.parse("content://" + AUTHORITY + "/turns");
    private static final String[] COLUMNS =
            {"top_line", "word", "start_ms", "end_ms", "colour", "calendar", "turn_seconds", "headline"};
    private static final String CACHE = "home_line";
    static final long STALE_MS = 3 * 60 * 60_000L;
    private static final int BAR_SKY = 0xFF4FA3E0;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final AtomicBoolean fetching = new AtomicBoolean();

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sortOrder) {
        Context ctx = getContext();
        MatrixCursor out = new MatrixCursor(COLUMNS);
        if (ctx == null || !"turns".equals(uri.getLastPathSegment())) return out;
        out.setNotificationUri(ctx.getContentResolver(), TURNS);
        SharedPreferences place = ctx.getSharedPreferences("place", Context.MODE_PRIVATE);
        if (!place.contains("name")) return out;
        String name = place.getString("name", "");
        long lat = place.getLong("lat", 0), lon = place.getLong("lon", 0);
        String key = name + "|" + lat + "|" + lon;

        SharedPreferences cache = ctx.getSharedPreferences(CACHE, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        boolean same = key.equals(cache.getString("for", ""));
        long at = same ? cache.getLong("at", 0) : 0;
        long tried = same ? cache.getLong("tried", 0) : 0;
        if (now - at >= Forecast.REFRESH_MS && now - tried >= Forecast.RETRY_MS) {
            fetch(ctx, key, Double.longBitsToDouble(lat), Double.longBitsToDouble(lon));
        }
        if (at > 0 && now - at < STALE_MS) {
            SharedPreferences options = ctx.getSharedPreferences("options", Context.MODE_PRIVATE);
            boolean fahrenheit = options.getBoolean("fahrenheit",
                    "f".equalsIgnoreCase(ctx.getString(R.string.temperature_unit).trim()));
            int aqi = cache.getInt("aqi", -1);
            String top = name.toUpperCase(Locale.getDefault()) + (aqi >= 0 ? " · AQI " + aqi : "");
            String headline = Forecast.degrees(Double.longBitsToDouble(cache.getLong("temp", 0)), fahrenheit) + "° "
                    + ctx.getString(Forecast.sky(cache.getInt("code", 3), cache.getBoolean("day", true)));
            int colour = aqi >= 0 ? (Forecast.aqiColour(aqi) | 0xFF000000) : BAR_SKY;
            out.addRow(new Object[] {top, "", at, at + STALE_MS, colour, "weather", 30, headline});
        }
        return out;
    }

    /** One fetch at a time; the row changes when it lands (or nothing, on a failure, until RETRY_MS). */
    private void fetch(Context ctx, String key, double lat, double lon) {
        if (!fetching.compareAndSet(false, true)) return;
        Context app = ctx.getApplicationContext();
        app.getSharedPreferences(CACHE, Context.MODE_PRIVATE).edit()
                .putString("for", key).putLong("tried", System.currentTimeMillis()).apply();
        io.execute(() -> {
            try {
                save(app, key, Forecast.fetch(lat, lon, Forecast.MIN_DAYS));
            } catch (Exception offline) {
                // Keep the last reading until it goes stale; try again after RETRY_MS.
            } finally {
                fetching.set(false);
            }
        });
    }

    /** A fresh reading, from this provider or from the weather page, for the line under Home's clock. */
    static void save(Context ctx, String key, Forecast.Report r) {
        SharedPreferences cache = ctx.getSharedPreferences(CACHE, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = cache.edit()
                .putString("for", key)
                .putLong("at", System.currentTimeMillis())
                .putLong("temp", Double.doubleToRawLongBits(r.tempC))
                .putInt("code", r.code)
                .putBoolean("day", r.day)
                .putInt("aqi", r.aqi);
        e.commit();
        ctx.getContentResolver().notifyChange(TURNS, null);
    }

    /** The cache key for the place the weather page has chosen. */
    static String key(SharedPreferences place) {
        return place.getString("name", "") + "|" + place.getLong("lat", 0) + "|" + place.getLong("lon", 0);
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read only");
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException("read only");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException("read only");
    }
}
