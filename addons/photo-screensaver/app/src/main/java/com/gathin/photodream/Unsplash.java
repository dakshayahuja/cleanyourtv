package com.gathin.photodream;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Random photos straight from Unsplash, on while unsplash.txt holds the owner's own access key (setup). Each
 * photo is loaded from Unsplash's image server shortly before it shows: AHEAD wait their turn, so the
 * screensaver opens at once, and the last KEEP shown stay for when the network is gone. The file names carry the
 * state: new-(time)-(id).jpg has not been shown, old-(time)-(id).jpg was, at that time. Nothing is fetched
 * unless the slideshow runs.
 */
final class Unsplash {
    static final String FOLDER = "unsplash";
    static final String SETUP = "unsplash.txt";
    static final int AHEAD = 5;
    static final int KEEP = 10;
    private static final String NEW = "new-";
    private static final String OLD = "old-";
    /**
     * A round mixes TOPICS searches of BATCH photos each: one search alone is many of the same kind in a row.
     * At 30 seconds a photo that is about 15 requests an hour, of the 50 a free key has.
     */
    private static final int TOPICS = 3;
    private static final int BATCH = 20;
    /** Fewer likes than this and a random pick is as often a dull photo as a good one. */
    private static final int LIKES_MIN = 25;
    private static final int PLACE_MAX = 40;
    private static final int SEEN_MAX = 600;
    private static final int REPLY_MAX = 4 * 1024 * 1024;
    private static final int TIMEOUT_MS = 20_000;
    private static final long RETRY_MS = 60_000L;
    /** The only server pictures come from. Unsplash+ previews, which carry a watermark, are on another one. */
    private static final String IMAGES = "https://images.unsplash.com/";
    private static final String DEFAULT_TOPIC = "landscape nature";

    /** Called on the worker thread when a picture has landed. */
    interface Listener {
        void added();
    }

    /** A category: what is asked of Unsplash, its name in the settings, and whether it is on from the start. */
    static final class Topic {
        final String search;
        final String name;
        final boolean usual;

        Topic(String search, String name, boolean usual) {
            this.search = search;
            this.name = name;
            this.usual = usual;
        }

        /** "Night sky: milky way stars", or a search alone; with a dash in front it starts switched off. */
        static Topic parse(String line) {
            boolean usual = !line.startsWith("-");
            if (!usual) line = line.substring(1);
            int colon = line.indexOf(':');
            String search = line.substring(colon + 1).trim();
            String name = colon < 0 ? search : line.substring(0, colon).trim();
            return search.isEmpty() || name.isEmpty() ? null : new Topic(search, name, usual);
        }

        /** Its option in the settings. */
        String option() {
            return "topic:" + search;
        }

        boolean on(Map<String, ?> options) {
            Object set = options.get(option());
            return set instanceof Boolean ? (Boolean) set : usual;
        }
    }

    /** What unsplash.txt holds: the access key on the first line, then one category per line. */
    static final class Setup {
        final String key;
        final List<Topic> topics;

        Setup(String key, List<Topic> topics) {
            this.key = key;
            this.topics = topics;
        }

        /** The searches of the categories switched on; with none on, of those that start on, or else of all. */
        List<String> searches(Map<String, ?> options) {
            List<String> on = new ArrayList<>();
            List<String> usual = new ArrayList<>();
            List<String> all = new ArrayList<>();
            for (Topic topic : topics) {
                if (topic.on(options)) on.add(topic.search);
                if (topic.usual) usual.add(topic.search);
                all.add(topic.search);
            }
            return !on.isEmpty() ? on : !usual.isEmpty() ? usual : all;
        }
    }

    private static final class Photo {
        final String id, url, credit;

        Photo(String id, String url, String credit) {
            this.id = id;
            this.url = url;
            this.credit = credit;
        }
    }

    private final Setup setup;
    private final List<String> searches;
    private final File folder;
    private final SharedPreferences state;
    private final int width;
    private final int height;
    private final Random random = new Random();
    private final Deque<Photo> queue = new ArrayDeque<>();
    /** Who took the photos of the round before, so a new round does not open with the same name. */
    private Set<String> lastAuthors = new HashSet<>();
    private boolean stopped;
    /** The picture on screen has been shown before, for want of a new one. */
    private boolean repeating;

    Unsplash(Context context, Setup setup, File dir, int width, int height) {
        this.setup = setup;
        searches = setup.searches(Options.preferences(context).getAll());
        this.width = width;
        this.height = height;
        folder = new File(dir, FOLDER);
        state = context.getSharedPreferences("unsplash", Context.MODE_PRIVATE);
    }

    /** The app's own unsplash.txt, or null while there is none: then the option is off. */
    static Setup setup(Context context) {
        File file = new File(context.getFilesDir(), SETUP);
        try {
            if (!file.isFile() || file.length() > 4096) return null;
            return parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return null;
        }
    }

    static Setup parse(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n")) if (!line.trim().isEmpty()) lines.add(line.trim());
        if (lines.isEmpty() || !lines.get(0).matches("[A-Za-z0-9_-]{20,100}")) return null;
        List<Topic> topics = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            Topic topic = Topic.parse(line);
            if (topic != null) topics.add(topic);
        }
        if (topics.isEmpty()) topics.add(new Topic(DEFAULT_TOPIC, DEFAULT_TOPIC, true));
        return new Setup(lines.get(0), topics);
    }

    /** Unsplash's own address for a photo, cropped by its server to the panel; null for one not to show. */
    static String address(String raw, int photoW, int photoH, int width, int height) {
        if (raw == null || !raw.startsWith(IMAGES) || photoW < width || photoH < height) return null;
        return raw + (raw.contains("?") ? "&" : "?") + "w=" + width + "&h=" + height
                + "&fit=crop&crop=entropy&fm=jpg&q=80";
    }

    /** The photographer, after the place; of a full street address only its first part, and no name twice. */
    static String credit(String place, String author) {
        place = String.join(", ", new LinkedHashSet<>(Arrays.asList(place.split(",\\s*"))));
        if (place.length() > PLACE_MAX) place = place.split(",")[0].trim();
        if (place.length() > PLACE_MAX) place = "";
        String by = "Photo by " + author + " on Unsplash";
        return place.isEmpty() ? by : place + WebPhotos.SEPARATOR + by;
    }

    /** The next to show by name: the new one waiting longest, else the old one not shown for longest. */
    static String pick(List<String> names) {
        String best = null;
        for (String name : names) {
            if (best == null || name.startsWith(NEW) && !best.startsWith(NEW)
                    || name.startsWith(NEW) == best.startsWith(NEW) && name.compareTo(best) < 0) best = name;
        }
        return best;
    }

    /** new-1-ab.jpg or old-1-ab.jpg as shown at {@code now}: old-(now)-ab.jpg. The id may hold dashes. */
    static String shown(String name, long now) {
        return OLD + now + name.substring(name.indexOf('-', NEW.length()));
    }

    static List<File> list(File dir) {
        return Media.list(new File(dir, FOLDER));
    }

    /** Drops the photos not shown yet, so newly chosen searches show at once. Not while the slideshow runs. */
    static void forgetWaiting(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) return;
        for (File file : list(dir)) if (file.getName().startsWith(NEW)) remove(file);
    }

    /** Decoder thread: the next picture, marked as shown, or null when there is none at all. */
    synchronized File next() {
        String name = pick(names());
        if (name == null) return null;
        repeating = name.startsWith(OLD);
        File file = new File(folder, name);
        File now = new File(folder, shown(name, System.currentTimeMillis()));
        note(file).renameTo(note(now));
        if (file.renameTo(now)) file = now;
        List<String> old = new ArrayList<>();
        for (String other : names()) if (other.startsWith(OLD)) old.add(other);
        Collections.sort(old);
        for (int i = 0; i < old.size() - KEEP; i++) remove(new File(folder, old.get(i)));
        notifyAll();   // one fewer waiting: run() fetches another
        return file;
    }

    /** Whether a new picture should take the place of the one on screen at once; true once for each. */
    synchronized boolean overdue() {
        boolean was = repeating;
        repeating = false;
        return was;
    }

    synchronized void stop() {
        stopped = true;
        notifyAll();
    }

    /** Blocking until stop(): keeps AHEAD pictures waiting. */
    void run(Listener listener) {
        if (!folder.isDirectory() && !folder.mkdirs()) return;
        File[] files = folder.listFiles((d, name) -> name.endsWith(".part"));
        if (files != null) for (File file : files) file.delete();
        while (waitForRoom()) {
            try {
                if (queue.isEmpty()) ask();
                Photo photo = queue.poll();
                if (photo != null && fetch(photo)) listener.added();
                else if (photo == null) pause(RETRY_MS);
            } catch (IOException | JSONException | RuntimeException offline) {
                pause(RETRY_MS);   // the pictures shown before go round meanwhile
            }
        }
    }

    private synchronized boolean waitForRoom() {
        while (!stopped && waiting() >= AHEAD) if (!sleep(RETRY_MS)) return false;
        return !stopped;
    }

    private synchronized void pause(long ms) {
        if (!stopped) sleep(ms);
    }

    /** Holds the lock: waits, and false once the thread is interrupted. */
    private boolean sleep(long ms) {
        try {
            wait(ms);
            return true;
        } catch (InterruptedException e) {
            stopped = true;
            return false;
        }
    }

    private int waiting() {
        int n = 0;
        for (String name : names()) if (name.startsWith(NEW)) n++;
        return n;
    }

    private List<String> names() {
        String[] names = folder.list((d, name) -> Media.image(name) && (name.startsWith(NEW) || name.startsWith(OLD)));
        return names == null ? new ArrayList<>() : Arrays.asList(names);
    }

    /** A new round: photos of a few of the topics, shuffled together, one of each photographer. */
    private void ask() throws IOException, JSONException {
        List<String> topics = new ArrayList<>(searches);
        Collections.shuffle(topics, random);
        List<Photo> round = new ArrayList<>();
        Set<String> authors = new HashSet<>();
        for (String topic : topics.subList(0, Math.min(TOPICS, topics.size()))) ask(topic, round, authors);
        lastAuthors = authors;
        Collections.shuffle(round, random);
        queue.addAll(round);
    }

    private void ask(String topic, List<Photo> round, Set<String> authors) throws IOException, JSONException {
        JSONArray photos = new JSONArray(text("https://api.unsplash.com/photos/random?count=" + BATCH
                + "&orientation=landscape&content_filter=high&query=" + URLEncoder.encode(topic, "UTF-8")));
        Set<String> seen = seen();
        for (int i = 0; i < photos.length(); i++) {
            JSONObject photo = photos.getJSONObject(i);
            String id = photo.optString("id");
            String url = address(photo.getJSONObject("urls").optString("raw"), photo.optInt("width"),
                    photo.optInt("height"), width, height);
            if (url == null || !id.matches("[A-Za-z0-9_-]{1,40}") || seen.contains(id)) continue;
            if (photo.optInt("likes") < LIKES_MIN) continue;
            String author = photo.getJSONObject("user").optString("name").trim();
            if (lastAuthors.contains(author) || !authors.add(author)) continue;
            JSONObject location = photo.optJSONObject("location");
            String place = location == null || location.isNull("name") ? "" : location.optString("name").trim();
            round.add(new Photo(id, url, credit(place, author)));
        }
    }

    private boolean fetch(Photo photo) throws IOException {
        File part = new File(folder, photo.id + ".part");
        HttpURLConnection connection = open(photo.url, false);
        try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(part)) {
            copy(in, out, Media.IMAGE_MAX);
        } catch (IOException failed) {
            part.delete();
            throw failed;
        } finally {
            connection.disconnect();
        }
        remember(photo.id);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(part.getPath(), bounds);
        synchronized (this) {
            File picture = new File(folder, NEW + System.currentTimeMillis() + "-" + photo.id + ".jpg");
            if (stopped || bounds.outWidth <= 0) {
                part.delete();
                return false;
            }
            Files.write(note(picture).toPath(), photo.credit.getBytes(StandardCharsets.UTF_8));
            return part.renameTo(picture);
        }
    }

    private HttpURLConnection open(String url, boolean withKey) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", "photo-screensaver (Android TV)");
        if (withKey) {
            connection.setRequestProperty("Authorization", "Client-ID " + setup.key);
            connection.setRequestProperty("Accept-Version", "v1");
            connection.setInstanceFollowRedirects(false);   // the key goes to api.unsplash.com only
        }
        int code = connection.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("HTTP " + code);
        }
        return connection;
    }

    private String text(String url) throws IOException {
        HttpURLConnection connection = open(url, true);
        try (InputStream in = connection.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out, REPLY_MAX);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1; ) {
            total += n;
            if (total > max) throw new IOException("too large");
            out.write(buffer, 0, n);
        }
    }

    /** The photos fetched before, so a random pick does not repeat one soon. */
    private Set<String> seen() {
        return new LinkedHashSet<>(Arrays.asList(state.getString("seen", "").split(" ")));
    }

    private void remember(String id) {
        List<String> ids = new ArrayList<>(seen());
        ids.add(id);
        state.edit().putString("seen", String.join(" ",
                ids.subList(Math.max(0, ids.size() - SEEN_MAX), ids.size()))).apply();
    }

    private static File note(File picture) {
        String name = picture.getName();
        return new File(picture.getParentFile(), name.substring(0, name.lastIndexOf('.')) + ".txt");
    }

    private static void remove(File picture) {
        note(picture).delete();
        picture.delete();
    }
}
