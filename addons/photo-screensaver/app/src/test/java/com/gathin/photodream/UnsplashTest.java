package com.gathin.photodream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class UnsplashTest {
    private static final String KEY = "abcdefghijklmnopqrstuvwxyz_-0123456789";

    @Test public void setupIsAKeyThenSearches() {
        Unsplash.Setup setup = Unsplash.parse(KEY + "\r\n\nmountains\n night sky \n");
        assertEquals(KEY, setup.key);
        assertEquals(Arrays.asList("mountains", "night sky"), setup.searches(Collections.emptyMap()));
        assertEquals(1, Unsplash.parse(KEY).searches(Collections.emptyMap()).size());
    }

    @Test public void aCategoryHasANameAndMayStartOff() {
        Unsplash.Topic topic = Unsplash.Topic.parse("- Night sky : milky way stars");
        assertEquals("Night sky", topic.name);
        assertEquals("milky way stars", topic.search);
        assertFalse(topic.usual);
        assertEquals("lakes", Unsplash.Topic.parse("lakes").name);
        assertNull(Unsplash.Topic.parse("-"));
        assertNull(Unsplash.Topic.parse("Name:"));
    }

    @Test public void theSettingsChooseAmongTheCategories() {
        Unsplash.Setup setup = Unsplash.parse(KEY + "\nmountains\n-Animals: wild animals\nlakes\n");
        assertEquals(Arrays.asList("mountains", "lakes"), setup.searches(Collections.emptyMap()));
        Map<String, Object> options = new HashMap<>();
        options.put("topic:mountains", false);
        options.put("topic:wild animals", true);
        assertEquals(Arrays.asList("wild animals", "lakes"), setup.searches(options));
        // All off: the usual ones, not nothing.
        options.put("topic:wild animals", false);
        options.put("topic:lakes", false);
        assertEquals(Arrays.asList("mountains", "lakes"), setup.searches(options));
        assertEquals(Collections.singletonList("cars"), Unsplash.parse(KEY + "\n-cars").searches(options));
    }

    @Test public void withoutAKeyItIsOff() {
        assertNull(Unsplash.parse(""));
        assertNull(Unsplash.parse("short"));
        assertNull(Unsplash.parse("a key with spaces in it, twenty long"));
    }

    @Test public void onlyLargePhotosFromUnsplashsOwnServer() {
        String raw = "https://images.unsplash.com/photo-1?ixid=abc";
        assertEquals(raw + "&w=3840&h=2160&fit=crop&crop=entropy&fm=jpg&q=80",
                Unsplash.address(raw, 6000, 4000, 3840, 2160));
        assertTrue(Unsplash.address("https://images.unsplash.com/p", 3840, 2160, 3840, 2160).contains("/p?w="));
        assertNull(Unsplash.address(raw, 3000, 2000, 3840, 2160));
        assertNull(Unsplash.address("https://plus.unsplash.com/p", 6000, 4000, 3840, 2160));
        assertNull(Unsplash.address("https://images.unsplash.com.example.com/p", 6000, 4000, 3840, 2160));
        assertNull(Unsplash.address(null, 6000, 4000, 3840, 2160));
    }

    @Test public void newOnesFirstThenTheOneShownLongestAgo() {
        assertEquals("new-5-a.jpg", Unsplash.pick(Arrays.asList("old-1-x.jpg", "new-7-b.jpg", "new-5-a.jpg")));
        assertEquals("old-1-x.jpg", Unsplash.pick(Arrays.asList("old-3-y.jpg", "old-1-x.jpg")));
        assertNull(Unsplash.pick(Collections.emptyList()));
    }

    @Test public void aShownPhotoKeepsItsId() {
        assertEquals("old-9-a-b_c-.jpg", Unsplash.shown("new-5-a-b_c-.jpg", 9));
        assertEquals("old-9--x.jpg", Unsplash.shown("old-5--x.jpg", 9));
    }

    @Test public void theSearchIsTheNotesSecondLine() {
        assertEquals("sports car", Unsplash.searchIn("Photo by Ann on Unsplash\nsports car"));
        assertEquals("", Unsplash.searchIn("Photo by Ann on Unsplash"));
    }

    @Test public void credits() {
        assertEquals("Photo by Ann on Unsplash", Unsplash.credit("", "Ann"));
        assertEquals("Oslo · Photo by Ann on Unsplash", Unsplash.credit("Oslo", "Ann"));
        assertEquals("Peru · Photo by Ann on Unsplash", Unsplash.credit("Peru, Peru", "Ann"));
        assertEquals("Oslo, Norway · Photo by Ann on Unsplash", Unsplash.credit("Oslo, Norway", "Ann"));
        assertEquals("Sewu Waterfall · Photo by Ann on Unsplash",
                Unsplash.credit("Sewu Waterfall, Jalan Raya Dampit, Sidomulyo, Lumajang Regency", "Ann"));
    }

    @Test public void theKeyFileIsItsOwnPath() {
        assertTrue(Media.isUnsplashSetup(Collections.singletonList("unsplash.txt")));
        assertFalse(Media.isUnsplashSetup(Arrays.asList("pictures", "unsplash.txt")));
        assertNull(Media.path(Collections.singletonList("unsplash.txt")));
    }
}
