package com.gathin.photodream;

import static org.junit.Assert.assertEquals;

import android.view.KeyEvent;

import org.junit.Test;

public class RemoteButtonTest {

    @Test public void onlyThePressCounts() {
        assertEquals(RemoteButton.NEXT, RemoteButton.of(KeyEvent.KEYCODE_DPAD_RIGHT, true));
        assertEquals(RemoteButton.NEXT, RemoteButton.of(4020, true));
        assertEquals(RemoteButton.NOTHING, RemoteButton.of(KeyEvent.KEYCODE_DPAD_RIGHT, false));
        assertEquals(RemoteButton.LEAVE, RemoteButton.of(KeyEvent.KEYCODE_BACK, true));
        assertEquals(RemoteButton.NOTHING, RemoteButton.of(KeyEvent.KEYCODE_BACK, false));
        assertEquals(RemoteButton.SETTINGS, RemoteButton.of(KeyEvent.KEYCODE_MENU, true));
        assertEquals(RemoteButton.SETTINGS, RemoteButton.of(KeyEvent.KEYCODE_DPAD_DOWN, true));
    }

    @Test public void theVolumeNeverClosesThePhotos() {
        for (boolean press : new boolean[] {true, false}) {
            assertEquals(RemoteButton.PASS, RemoteButton.of(KeyEvent.KEYCODE_VOLUME_UP, press));
            assertEquals(RemoteButton.PASS, RemoteButton.of(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, press));
        }
    }
}
