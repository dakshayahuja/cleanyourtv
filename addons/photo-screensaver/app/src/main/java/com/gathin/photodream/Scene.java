package com.gathin.photodream;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the screensaver and the card's slideshow show: the pictures (full screen, or as prints), and on top what
 * the options switch on: the time and date, the weather, the sky behind it all. Both hosts call start and stop.
 */
final class Scene {

    private static final long MINUTE_MS = 60_000L;
    /** How far the bottom line may wander so it does not burn in. */
    private static final int NUDGE_DP = 20, NUDGE_UP_DP = 6;
    /** Option "the time with each picture": the bottom line shows this long as each picture comes in, then fades away. */
    private static final long LINE_SHOWN_MS = 10_000L, LINE_IN_MS = 800L, LINE_OUT_MS = 1_500L;

    final FrameLayout root;
    private final Context context;
    private final Options options;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final SkyView sky;
    private final FrameLayout stage;
    private final TextView credit;
    private final View bottomLine;
    private final View bottomFade;
    private final TextView weather;
    /** The weather in words with the town, above the temperature; only the clock styles have it. */
    private final TextView conditions;
    private final Slides slides;
    private final Prints prints;
    private ExecutorService network;
    private boolean running;
    /** The bottom line's running fade; the next one cancels it so two never fight over the line's alpha. */
    private AnimatorSet lineFade;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (sky != null) sky.update();
            nudge();
            handler.postDelayed(this, MINUTE_MS);
        }
    };
    private final Runnable refreshWeather = this::refreshWeather;
    private final Runnable hideBottomLine = () -> fadeBottomLine(0f, LINE_OUT_MS);

    Scene(Context context) {
        this.context = context;
        options = Options.load(context);
        root = new FrameLayout(context);
        root.setBackgroundColor(Color.BLACK);
        root.setClipChildren(false);
        if (options.sky && options.prints) {
            sky = new SkyView(context);
            root.addView(sky, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            sky = null;
        }
        stage = new FrameLayout(context);
        root.addView(stage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View overlay = LayoutInflater.from(context).inflate(R.layout.overlay, root, false);
        root.addView(overlay);
        if (options.clockStyle != ClockStyle.PLAIN) options.clockStyle.apply(context, (ViewGroup) overlay);
        bottomLine = overlay.findViewById(R.id.bottomLine);
        weather = overlay.findViewById(R.id.weather);
        conditions = root.findViewById(R.id.conditions);
        TextView caption = overlay.findViewById(R.id.caption);
        credit = overlay.findViewById(R.id.credit);
        View empty = overlay.findViewById(R.id.empty);
        File dir = context.getExternalFilesDir(null);
        ((TextView) overlay.findViewById(R.id.emptyPath)).setText(
                dir == null ? "" : new File(dir, Media.PICTURES).getPath());

        // The styled line aligns its two halves on their baselines, which a view that is GONE does not have (it throws).
        int hidden = options.clockStyle != ClockStyle.PLAIN ? View.INVISIBLE : View.GONE;
        int clockVisibility = options.clock ? View.VISIBLE : hidden;
        overlay.findViewById(R.id.time).setVisibility(clockVisibility);
        overlay.findViewById(R.id.ampm).setVisibility(clockVisibility);
        overlay.findViewById(R.id.date).setVisibility(clockVisibility);
        weather.setVisibility(hidden);
        bottomLine.setVisibility(options.clock || options.weather ? View.VISIBLE : View.GONE);
        // In full-screen mode the pictures cover everything: a dark fade keeps the bottom line readable.
        bottomFade = overlay.findViewById(R.id.bottomFade);
        bottomFade.setVisibility(!options.prints && (options.clock || options.weather) ? View.VISIBLE : View.GONE);

        if (options.prints) {
            caption.setVisibility(View.GONE);
            // The prints show the synced pictures only: the web photos and their credit are full screen's.
            credit.setVisibility(View.GONE);
            prints = new Prints(context, stage, options.clock || options.weather ? bottomLine : null, empty,
                    options.dates);
            slides = null;
        } else {
            slides = new Slides(context, stage, options.dates ? caption : null, credit, empty);
            prints = null;
            if (!options.dates) caption.setVisibility(View.GONE);
            if (options.clockFades && (options.clock || options.weather)) {
                // The line comes with each picture and leaves again, so nothing stays on screen.
                bottomLine.setAlpha(0f);
                bottomFade.setAlpha(0f);
                slides.onShown(this::showBottomLine);
            }
        }
        bottomLine.bringToFront();
    }

    void start() {
        if (running) return;
        running = true;
        if (slides != null) slides.start();
        if (prints != null) prints.start();
        handler.post(tick);
        if (options.weather) {
            network = Executors.newSingleThreadExecutor();
            handler.post(refreshWeather);
        }
    }

    /** For the settings: a still picture under the clock and the weather as the options have them. Not started. */
    void preview(Bitmap picture, String by) {
        root.removeView(stage);
        ImageView still = new ImageView(context);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setImageBitmap(picture);
        root.addView(still, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bottomLine.setAlpha(1f);
        bottomFade.setAlpha(1f);
        credit.setText(by);
        credit.setAlpha(1f);
        Weather.Reading last = Weather.Reading.from(context.getSharedPreferences("weather", Context.MODE_PRIVATE));
        if (options.weather && last != null) showWeather(last);
    }

    void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        if (lineFade != null) lineFade.cancel();
        if (network != null) network.shutdownNow();
        network = null;
        if (slides != null) slides.stop();
        if (prints != null) prints.stop();
    }

    /** A button on the remote: the next picture. The prints change by themselves. */
    void next() {
        if (slides != null) slides.next();
    }

    private void showBottomLine() {
        handler.removeCallbacks(hideBottomLine);
        fadeBottomLine(1f, LINE_IN_MS);
        handler.postDelayed(hideBottomLine, LINE_SHOWN_MS);
    }

    /**
     * ObjectAnimators, not view.animate(), so the fade never cancels nudge()'s drift on the same view. A picture can
     * come in while the line is still fading out (5 s pictures, a short clip): the old fade is cancelled first, or it
     * would outlast the new one and leave the line hidden.
     */
    private void fadeBottomLine(float alpha, long ms) {
        if (lineFade != null) lineFade.cancel();
        lineFade = new AnimatorSet();
        lineFade.playTogether(ObjectAnimator.ofFloat(bottomLine, View.ALPHA, alpha),
                ObjectAnimator.ofFloat(bottomFade, View.ALPHA, alpha));
        lineFade.setDuration(ms).start();
    }

    private void nudge() {
        if (bottomLine.getVisibility() != View.VISIBLE) return;
        float d = context.getResources().getDisplayMetrics().density;
        bottomLine.animate().translationX((random.nextFloat() * 2 - 1) * NUDGE_DP * d)
                .translationY(random.nextFloat() * -NUDGE_UP_DP * d).setDuration(1500).start();
    }

    /**
     * The cached reading if it is fresh, else a new one; again every 30 minutes while the scene runs. For the town
     * typed in the settings, or else where the TV says it is.
     */
    private void refreshWeather() {
        if (!running) return;
        handler.postDelayed(refreshWeather, Weather.REFRESH_MS);
        SharedPreferences cache = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        Weather.Reading cached = Weather.Reading.from(cache);
        long age = System.currentTimeMillis() - cache.getLong("at", 0);
        if (cached != null && age >= 0 && age < Weather.REFRESH_MS) {
            showWeather(cached);
            return;
        }
        if (options.hasPlace()) {
            fetchWeather(cache, options.latitude, options.longitude);
            return;
        }
        Weather.locate(context, location -> {
            if (location != null) fetchWeather(cache, location.getLatitude(), location.getLongitude());
        });
    }

    private void fetchWeather(SharedPreferences cache, double lat, double lon) {
        ExecutorService n = network;
        if (n == null || !running) return;
        try {
            n.execute(() -> {
                Weather.Reading reading;
                try {
                    reading = Weather.now(lat, lon);
                } catch (Exception e) {
                    return;   // offline: keep what shows, try again in half an hour
                }
                reading.save(cache.edit()).putLong("at", System.currentTimeMillis()).apply();
                handler.post(() -> { if (running) showWeather(reading); });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Stopped meanwhile.
        }
    }

    private void showWeather(Weather.Reading reading) {
        weather.setText(conditions == null ? reading.text() : reading.degrees());
        if (conditions != null) {
            String words = context.getString(reading.words());
            String town = options.place.split(",")[0].trim();
            conditions.setText(town.isEmpty() ? words : words + WebPhotos.SEPARATOR + town);
        }
        weather.setVisibility(View.VISIBLE);
    }
}
