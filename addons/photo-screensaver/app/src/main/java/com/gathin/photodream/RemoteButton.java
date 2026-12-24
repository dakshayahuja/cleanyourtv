package com.gathin.photodream;

import android.view.KeyEvent;

/** What a button does while the photos show, the same for the screensaver and for ButtonActivity. */
enum RemoteButton {
    NEXT, SETTINGS, LEAVE,
    /** The volume and playback buttons: their own work, without closing anything. */
    PASS,
    /** Releases and repeats: only the press counts, or letting go of the button that started it would end it. */
    NOTHING;

    /** From here up the TV's maker numbers its own buttons, TCL's SonyLIV (4166) and TCL Channel (4020) among them. */
    private static final int VENDOR = 1000;

    static RemoteButton of(KeyEvent event) {
        return of(event.getKeyCode(), event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0);
    }

    static RemoteButton of(int code, boolean press) {
        if (code >= VENDOR) return press ? NEXT : NOTHING;
        switch (code) {
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE: case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                return PASS;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return press ? NEXT : NOTHING;
            // Down as well as Menu: TCL's firmware keeps the remote's menu button for its own quick settings.
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_SETTINGS: case KeyEvent.KEYCODE_NOTIFICATION:
                return press ? SETTINGS : NOTHING;
            default:
                return press ? LEAVE : NOTHING;
        }
    }
}
