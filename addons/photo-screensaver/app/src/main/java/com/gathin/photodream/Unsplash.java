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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.IntConsumer;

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
    static final int KEEP = 60;
    /** Fewer photos than this of the chosen categories, and all the kept ones go round when there is nothing new. */
    private static final int REPEAT_MIN = 5;
    private static final String NEW = "new-";
    private static final String OLD = "old-";
    /**
     * A round mixes TOPICS searches of BATCH photos each: one search alone is many of the same kind in a row.
     * At 30 seconds a photo that is about 11 requests an hour, of the 50 a free key has.
     */
    private static final int TOPICS = 3;
    private static final int BATCH = 30;   // the most Unsplash gives for one request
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
        final String id, url, credit, search;

        Photo(String id, String url, String credit, String search) {
            this.id = id;
            this.url = url;
            this.credit = credit;
            this.search = search;
        }
    }

    private final Setup setup;
    private final List<String> searches;
    private final File folder;
    private final SharedPreferences state;
    private final int width;
    private final int height;
    private final Random random = new Random();
    /** What is left of the round. Kept while the app lives, so opening the photos again does not cost a new one. */
    private static final Deque<Photo> queue = new ConcurrentLinkedDeque<>();
    /** Who took the photos of the round before, so a new round does not open with the same name. */
    private static volatile Set<String> lastAuthors = new HashSet<>();
    /** Searches switched on since the last round: the next one starts with them. */
    private static final Set<String> wanted = ConcurrentHashMap.newKeySet();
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

    /**
     * A category was switched. Off: its photos leave the queue, which costs no request. On: a new round is asked for,
     * starting with it. Not while the slideshow runs.
     */
    static void switched(Context context, Topic topic, boolean on) {
        File dir = context.getExternalFilesDir(null);
        if (on) wanted.add(topic.search);
        else wanted.remove(topic.search);
        queue.removeIf(photo -> on || photo.search.equals(topic.search));
        if (dir != null) shelve(dir, on ? null : topic.search);
    }

    /** Counts the waiting photos of a search, or of all, as shown: they are only for when there is nothing new. */
    private static void shelve(File dir, String search) {
        for (File file : list(dir)) {
            if (file.getName().startsWith(NEW) && (search == null || search.equals(searchOf(file)))) markShown(file);
        }
    }

    private static File markShown(File file) {
        File now = new File(file.getParentFile(), shown(file.getName(), System.currentTimeMillis()));
        note(file).renameTo(note(now));
        return file.renameTo(now) ? now : file;
    }

    /** The search that found a photo: the second line of its note, after the credit; "" when it is not known. */
    private static String searchOf(File picture) {
        try {
            return searchIn(new String(Files.readAllBytes(note(picture).toPath()), StandardCharsets.UTF_8));
        } catch (IOException e) {
            return "";
        }
    }

    static String searchIn(String note) {
        int line = note.indexOf('\n');
        return line < 0 ? "" : note.substring(line + 1).trim();
    }

    /** Decoder thread: the next picture, marked as shown, or null when there is none at all. */
    synchronized File next() {
        List<String> names = names();
        String name = pick(names);
        if (name == null) return null;
        repeating = name.startsWith(OLD);
        if (repeating) {
            // Nothing new: those of the chosen categories go round, unless there are too few to be worth it.
            List<String> chosen = new ArrayList<>();
            for (String old : names) if (searches.contains(searchOf(new File(folder, old)))) chosen.add(old);
            if (chosen.size() >= REPEAT_MIN) name = pick(chosen);
        }
        File file = markShown(new File(folder, name));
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
                if (queue.isEmpty()) queue.addAll(ask());
                Photo photo = queue.poll();
                if (photo != null && fetch(photo)) listener.added();
                else if (photo == null) pause(RETRY_MS);
            } catch (IOException | JSONException | RuntimeException offline) {
                pause(RETRY_MS);   // the pictures shown before go round meanwhile
            }
        }
    }

    /** Unsplash turned the request down: the hour's requests are used up. */
    static final class LimitReached extends IOException {
        LimitReached(int code) {
            super("HTTP " + code);
        }
    }

    /**
     * Blocking, for the settings' button: a new round in the place of the photos waiting, which stay when it cannot be
     * had. {@code ready} gets how many of the AHEAD photos are there as each lands; false when there was nothing new.
     */
    boolean refresh(IntConsumer ready) throws IOException, JSONException {
        if (!folder.isDirectory() && !folder.mkdirs()) return false;
        List<Photo> round = ask();
        if (round.isEmpty()) return false;
        synchronized (this) {
            if (stopped) return false;
            queue.clear();
            shelve(folder.getParentFile(), null);
            queue.addAll(round);
        }
        int landed = 0;
        for (Photo photo; landed < AHEAD && (photo = queue.poll()) != null; ) {
            if (fetch(photo)) ready.accept(++landed);
            synchronized (this) {
                if (stopped) break;
            }
        }
        return landed > 0;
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
    private List<Photo> ask() throws IOException, JSONException {
        List<String> topics = new ArrayList<>(searches);
        Collections.shuffle(topics, random);
        topics.sort(Comparator.comparing(topic -> !wanted.contains(topic)));   // keeps the shuffle otherwise
        topics = topics.subList(0, Math.min(TOPICS, topics.size()));
        List<Photo> round = new ArrayList<>();
        Set<String> authors = new HashSet<>();
        for (String topic : topics) {
            try {
                ask(topic, round, authors);
            } catch (IOException e) {
                if (round.isEmpty()) throw e;
                break;   // the hour's requests ran out half-way: what came is a round too
            }
        }
        wanted.removeAll(topics);
        lastAuthors = authors;
        Collections.shuffle(round, random);
        return round;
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
            round.add(new Photo(id, url, credit(place, author), topic));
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
            Files.write(note(picture).toPath(), (photo.credit + "\n" + photo.search).getBytes(StandardCharsets.UTF_8));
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
            if (withKey && (code == 403 || code == 429)) throw new LimitReached(code);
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
