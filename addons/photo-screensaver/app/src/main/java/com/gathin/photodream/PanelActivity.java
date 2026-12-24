package com.gathin.photodream;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The screensaver's settings for a TV: rows on the left, changed in place with Left and Right, and on the right the
 * screensaver itself in small, as the options have it. The categories and the town have a page of their own.
 * SettingsActivity, the plain list with every option, is the last row.
 */
public class PanelActivity extends Activity {

    private static final int[] SECONDS = {10, 15, 30, 60, 120, 300, 600, 1800};
    private static final int TEXT = 0xF2FFFFFF, FAINT = 0x99FFFFFF, INK = 0xFF14161A, INK_FAINT = 0xB314161A;
    private static final int CARD_WIDTH = 440, COLUMNS = 6;

    private SharedPreferences preferences;
    private Typeface font;
    private FrameLayout page;
    private View main;
    private View lastRow;
    private FrameLayout card;
    private Bitmap picture;
    private String credit = "";
    private final List<Row> rows = new ArrayList<>();
    /** The button for new photos: the fetch under way, or null, and what its row says. */
    private Unsplash fetching;
    private String fetchStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = Options.preferences(this);
        font = getResources().getFont(R.font.outfit_text);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B0D11);
        loadPicture();
        if (picture != null) {
            // Shrunk to a few pixels and drawn large again: a blur that costs nothing.
            ImageView backdrop = new ImageView(this);
            backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
            backdrop.setImageBitmap(Bitmap.createScaledBitmap(
                    Bitmap.createScaledBitmap(picture, 48, 27, true), 384, 216, true));
            backdrop.setColorFilter(0xB3080A0E);
            root.addView(backdrop, fill());
        }
        page = new FrameLayout(this);
        root.addView(page, fill());
        setContentView(root);
        main = mainPage();
        open(main);
        rows.get(0).requestFocus();
        refreshPreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Row row : rows) row.update();   // back from the other options
        refreshPreview();
        fetchWeather();
    }

    @Override
    @SuppressWarnings("deprecation")   // its replacement needs Android 13
    public void onBackPressed() {
        if (main.getParent() == null) backToMain();
        else super.onBackPressed();
    }

    // ---- the main page

    private View mainPage() {
        LinearLayout list = column();
        list.setPadding(dp(48), dp(36), dp(12), dp(36));
        TextView title = text(getString(R.string.panel_title), 34, TEXT);
        title.setPadding(dp(16), 0, 0, dp(4));
        list.addView(title);

        list.addView(heading(R.string.panel_photos));
        Unsplash.Setup setup = Unsplash.setup(this);
        if (setup != null) {
            list.addView(row(R.string.panel_topics, () -> getString(R.string.panel_topics_value,
                    setup.searches(preferences.getAll()).size(), setup.topics.size()), null, () -> open(topicsPage(setup))));
        }
        if (setup != null) list.addView(row(R.string.panel_fetch, () -> fetchStatus, null, () -> fetchPhotos(setup)));
        list.addView(row(R.string.panel_every, () -> duration(options().secondsPerPicture), by -> {
            int now = options().secondsPerPicture, at = 0;
            while (at < SECONDS.length - 1 && SECONDS[at] < now) at++;
            put(Options.SECONDS_PER_PICTURE, SECONDS[Math.floorMod(at + by, SECONDS.length)]);
        }, null));
        list.addView(toggle(R.string.panel_zoom, Options.ANIMATION, true, null));

        list.addView(heading(R.string.panel_clock_weather));
        list.addView(toggle(R.string.panel_clock, Options.CLOCK, false, null));
        list.addView(row(R.string.panel_style, () -> getString(options().clockStyle.label), by -> {
            ClockStyle[] all = ClockStyle.values();
            preferences.edit().putString(Options.CLOCK_STYLE,
                    all[Math.floorMod(options().clockStyle.ordinal() + by, all.length)].name()).apply();
        }, null));
        list.addView(toggle(R.string.panel_fades, Options.CLOCK_FADES, false, null));
        list.addView(toggle(R.string.panel_weather, Options.WEATHER, false, () -> {
            if (options().weather && !options().hasPlace()) open(townPage());
            fetchWeather();
        }));
        list.addView(row(R.string.panel_town, () -> options().hasPlace()
                ? options().place.split(",")[0].trim() : getString(R.string.panel_town_none), null, () -> open(townPage())));

        list.addView(heading(R.string.panel_more));
        list.addView(row(R.string.panel_start, () -> "", null, () -> startActivity(new Intent(this, ButtonActivity.class))));
        list.addView(row(R.string.panel_other, () -> "", null,
                () -> startActivity(new Intent(this, SettingsActivity.class))));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(40));
        scroll.addView(list);

        LinearLayout side = column();
        card = new FrameLayout(this);
        card.setBackgroundColor(Color.BLACK);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        card.setClipToOutline(true);
        DisplayMetrics screen = getResources().getDisplayMetrics();
        side.addView(card, new LinearLayout.LayoutParams(dp(CARD_WIDTH),
                Math.round((float) dp(CARD_WIDTH) * screen.heightPixels / screen.widthPixels)));
        TextView keys = text(getString(R.string.panel_keys), 14, FAINT);
        keys.setPadding(dp(4), dp(16), dp(4), 0);
        side.addView(keys, new LinearLayout.LayoutParams(dp(CARD_WIDTH), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout both = new LinearLayout(this);
        both.setGravity(Gravity.CENTER_VERTICAL);
        both.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        right.setMargins(dp(28), 0, dp(48), 0);
        both.addView(side, right);
        return both;
    }

    /** The screensaver's own view, not running, scaled down onto the card. */
    private void refreshPreview() {
        DisplayMetrics screen = getResources().getDisplayMetrics();
        Scene scene = new Scene(this);
        scene.preview(picture, credit);
        scene.root.setPivotX(0f);
        scene.root.setPivotY(0f);
        float scale = (float) dp(CARD_WIDTH) / screen.widthPixels;
        scene.root.setScaleX(scale);
        scene.root.setScaleY(scale);
        card.removeAllViews();
        card.addView(scene.root, new FrameLayout.LayoutParams(screen.widthPixels, screen.heightPixels));
    }

    /** The photo that comes next, or else the one shown last, or a synced picture; null while there is none. */
    private void loadPicture() {
        File dir = getExternalFilesDir(null);
        if (dir == null) return;
        List<File> files = Unsplash.list(dir);
        if (files.isEmpty()) files = Media.list(new File(dir, Media.PICTURES));
        File file = null;
        for (File f : files) if (!Media.video(f.getName())) file = f;
        if (!files.isEmpty() && files.get(0).getName().startsWith("new-")) file = files.get(0);
        if (file == null) return;
        BitmapFactory.Options decode = new BitmapFactory.Options();
        decode.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), decode);
        decode.inJustDecodeBounds = false;
        decode.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, decode.outWidth / dp(CARD_WIDTH))));
        picture = BitmapFactory.decodeFile(file.getPath(), decode);
        credit = WebPhotos.credit(file);
    }

    /** A new round of photos now, in the place of those waiting; the row counts them in. */
    private void fetchPhotos(Unsplash.Setup setup) {
        File dir = getExternalFilesDir(null);
        if (fetching != null || dir == null) return;
        int[] panel = WebPhotos.panel(this, getResources().getDisplayMetrics());
        Unsplash source = new Unsplash(this, setup, dir, panel[0], panel[1]);
        fetching = source;
        showFetch(source, getString(R.string.panel_fetch_asking), false);
        new Thread(() -> {
            int result;
            try {
                result = source.refresh(ready -> runOnUiThread(() -> showFetch(source,
                        getString(R.string.panel_topics_value, ready, Unsplash.AHEAD), false)))
                        ? R.string.panel_fetch_ready : R.string.panel_fetch_nothing;
            } catch (Unsplash.LimitReached e) {
                result = R.string.panel_fetch_limit;
            } catch (Exception e) {
                result = R.string.panel_fetch_offline;
            }
            String said = getString(result);
            runOnUiThread(() -> showFetch(source, said, true));
        }, "new-photos").start();
    }

    private void showFetch(Unsplash source, String status, boolean done) {
        if (fetching != source || isDestroyed()) return;
        fetchStatus = status;
        if (done) fetching = null;
        for (Row row : rows) row.update();
        if (!done) return;
        loadPicture();
        if (main.getParent() != null) refreshPreview();
    }

    @Override
    protected void onStop() {
        // The photos fetch for themselves from here on.
        if (fetching != null) fetching.stop();
        fetching = null;
        fetchStatus = "";
        super.onStop();
    }

    private void fetchWeather() {
        Options options = options();
        if (!options.weather || !options.hasPlace()) return;
        SharedPreferences cache = getSharedPreferences("weather", MODE_PRIVATE);
        long age = System.currentTimeMillis() - cache.getLong("at", 0);
        if (Weather.Reading.from(cache) != null && age >= 0 && age < Weather.REFRESH_MS) return;
        new Thread(() -> {
            try {
                Weather.Reading reading = Weather.now(options.latitude, options.longitude);
                reading.save(cache.edit()).putLong("at", System.currentTimeMillis()).apply();
                runOnUiThread(() -> { if (!isDestroyed()) refreshPreview(); });
            } catch (Exception offline) {
                // The preview goes without; the screensaver asks again.
            }
        }, "weather").start();
    }

    // ---- the categories

    private View topicsPage(Unsplash.Setup setup) {
        LinearLayout all = column();
        all.setPadding(dp(48), dp(36), dp(48), dp(24));
        TextView title = text(getString(R.string.panel_topics), 34, TEXT);
        all.addView(title);
        TextView hint = text(getString(R.string.panel_topics_hint), 15, FAINT);
        hint.setPadding(0, dp(2), 0, dp(18));
        all.addView(hint);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(COLUMNS);
        grid.setClipChildren(false);
        int gap = dp(6);
        int width = (getResources().getDisplayMetrics().widthPixels - dp(96)) / COLUMNS - 2 * gap;
        for (Unsplash.Topic topic : setup.topics) {
            TextView tile = text(topic.name.substring(0, 1).toUpperCase(Locale.ROOT) + topic.name.substring(1), 16, TEXT);
            tile.setGravity(Gravity.CENTER);
            tile.setFocusable(true);
            tile.setClickable(true);
            Runnable look = () -> {
                boolean on = topic.on(preferences.getAll());
                GradientDrawable shape = round(on ? 0xE6FFFFFF : 0x1FFFFFFF, 14);
                if (tile.isFocused()) shape.setStroke(dp(3), on ? 0xFF4C9BFF : 0xFFFFFFFF);
                tile.setBackground(shape);
                tile.setTextColor(on ? INK : TEXT);
                tile.setSelected(on);
            };
            look.run();
            tile.setOnFocusChangeListener((v, focused) -> {
                look.run();
                v.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f).setDuration(120).start();
            });
            tile.setOnClickListener(v -> {
                boolean on = !topic.on(preferences.getAll());
                preferences.edit().putBoolean(topic.option(), on).apply();
                Unsplash.switched(this, topic, on);
                look.run();
            });
            GridLayout.LayoutParams at = new GridLayout.LayoutParams();
            at.width = width;
            at.height = dp(52);
            at.setMargins(gap, gap, gap, gap);
            grid.addView(tile, at);
        }
        all.setClipChildren(false);
        all.addView(grid);
        ScrollView scroll = new ScrollView(this);   // for a longer list than fits
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(all);
        return scroll;
    }

    // ---- the town

    private View townPage() {
        LinearLayout all = column();
        all.setPadding(dp(48), dp(36), dp(48), 0);
        all.addView(text(getString(R.string.panel_town_title), 34, TEXT));
        EditText field = new EditText(this);
        field.setTypeface(font);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        field.setTextColor(TEXT);
        field.setHintTextColor(FAINT);
        field.setSingleLine(true);
        field.setHint(R.string.weather_place_hint);
        field.setText(options().place);
        field.setSelectAllOnFocus(true);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setBackground(round(0x29FFFFFF, 14));
        field.setPadding(dp(18), dp(12), dp(18), dp(12));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.WRAP_CONTENT);
        wide.topMargin = dp(18);
        all.addView(field, wide);
        TextView status = text("", 15, FAINT);
        status.setPadding(dp(4), dp(12), 0, 0);
        all.addView(status);
        field.setOnEditorActionListener((v, action, event) -> {
            // Once per press: the on-screen keyboard's Done has no key event, a keyboard's Enter a down and an up.
            if (event == null || event.getAction() == KeyEvent.ACTION_UP) find(field.getText().toString().trim(), status);
            return true;
        });
        field.post(() -> {
            field.requestFocus();
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.showSoftInput(field, 0);
        });
        return all;
    }

    private void find(String town, TextView status) {
        if (town.isEmpty()) return;
        status.setText(R.string.weather_place_looking);
        new Thread(() -> {
            Weather.Place found = null;
            boolean offline = false;
            try {
                found = Weather.find(town, Locale.getDefault().getLanguage());
            } catch (Exception e) {
                offline = true;
            }
            Weather.Place place = found;
            String trouble = getString(offline ? R.string.weather_place_offline : R.string.weather_place_not_found, town);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (place == null) {
                    status.setText(trouble);
                    return;
                }
                preferences.edit().putString(Options.PLACE, place.label).putBoolean(Options.WEATHER, true)
                        .putFloat(Options.LATITUDE, Weather.coarse(place.latitude))
                        .putFloat(Options.LONGITUDE, Weather.coarse(place.longitude)).apply();
                getSharedPreferences("weather", MODE_PRIVATE).edit().clear().apply();   // the old town's
                if (main.getParent() == null) backToMain();
                fetchWeather();
            });
        }, "weather-place").start();
    }

    // ---- parts

    private void open(View view) {
        if (main.getParent() != null) lastRow = getCurrentFocus();
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(page.getWindowToken(), 0);
        page.removeAllViews();
        page.addView(view, fill());
        view.requestFocus();
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(180).start();
    }

    private void backToMain() {
        open(main);
        for (Row row : rows) row.update();
        if (lastRow != null) lastRow.requestFocus();
        refreshPreview();
    }

    private Options options() {
        return Options.load(this);
    }

    private void put(String option, int value) {
        preferences.edit().putInt(option, value).apply();
    }

    private String duration(int seconds) {
        return seconds < 60 || seconds % 60 != 0 ? getString(R.string.panel_seconds, seconds)
                : getString(R.string.panel_minutes, seconds / 60);
    }

    private Row toggle(int label, String option, boolean usual, Runnable after) {
        return row(label, () -> getString(preferences.getBoolean(option, usual) ? R.string.panel_on : R.string.panel_off),
                by -> {
                    preferences.edit().putBoolean(option, !preferences.getBoolean(option, usual)).apply();
                    if (after != null) after.run();
                }, null);
    }

    private Row row(int label, Supplier<String> value, IntConsumer step, Runnable open) {
        Row row = new Row(this, getString(label), value, step, open);
        rows.add(row);
        return row;
    }

    /** A name and its value. Left, Right and OK change a value in place ({@code step}); OK opens a page otherwise. */
    private final class Row extends LinearLayout {
        private final TextView name;
        private final TextView value;
        private final Supplier<String> current;
        private final boolean steps;

        Row(Context context, String label, Supplier<String> current, IntConsumer step, Runnable open) {
            super(context);
            this.current = current;
            steps = step != null;
            setFocusable(true);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(16), 0, dp(16), 0);
            setMinimumHeight(dp(42));
            name = text(label, 18, TEXT);
            addView(name, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            value = text("", 17, FAINT);
            addView(value);
            setOnFocusChangeListener((v, focused) -> update());
            setOnClickListener(v -> change(step, 1, open));
            setOnKeyListener((v, code, event) -> {
                boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT, right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (!left && !right) return false;
                if (event.getAction() == KeyEvent.ACTION_DOWN && steps) change(step, left ? -1 : 1, null);
                return true;   // there is nothing to go to on either side
            });
            update();
        }

        private void change(IntConsumer step, int by, Runnable open) {
            if (step == null) {
                if (open != null) open.run();
                return;
            }
            step.accept(by);
            update();
            if (main.getParent() != null) refreshPreview();
        }

        void update() {
            boolean focused = isFocused();
            String now = current.get();
            value.setText(focused && steps ? "\u2039  " + now + "  \u203A" : now);
            name.setTextColor(focused ? INK : TEXT);
            value.setTextColor(focused ? INK_FAINT : FAINT);
            setBackground(focused ? round(0xF2FFFFFF, 12) : null);
            setContentDescription(name.getText() + " " + now);
        }
    }

    private TextView heading(int label) {
        TextView heading = text(getString(label).toUpperCase(Locale.getDefault()), 13, FAINT);
        heading.setLetterSpacing(0.14f);
        heading.setPadding(dp(16), dp(16), 0, dp(6));
        return heading;
    }

    private TextView text(String words, int size, int colour) {
        TextView text = new TextView(this);
        text.setText(words);
        text.setTypeface(font);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setTextColor(colour);
        return text;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private GradientDrawable round(int colour, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
