package com.gathin.tvhome;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.util.List;

/**
 * media_keeps_awake: holds the screen on while any app plays media sound, for music apps that let the system
 * screensaver start mid-song (Spotify on Google TV). Android calls back when playback starts or stops, so nothing
 * polls, and apps only see that something plays, never what or which app.
 */
final class MediaAwake extends AudioManager.AudioPlaybackCallback {
    private final AudioManager audio;
    private final PowerManager.WakeLock screen;

    // The only wake lock that keeps the screen on without a window: a service has none.
    // ON_AFTER_RELEASE restarts the idle timer when the sound stops. Without it the timer ran out during the music,
    // and the screensaver started the moment it was paused.
    @SuppressWarnings("deprecation")
    MediaAwake(Context context) {
        audio = context.getSystemService(AudioManager.class);
        screen = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ON_AFTER_RELEASE, "tvhome:media");
        screen.setReferenceCounted(false);
        audio.registerAudioPlaybackCallback(this, new Handler(Looper.getMainLooper()));
        onPlaybackConfigChanged(audio.getActivePlaybackConfigurations());   // already playing: no callback comes
    }

    @Override
    public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> active) {
        for (AudioPlaybackConfiguration playing : active) {
            if (playing.getAudioAttributes().getUsage() == AudioAttributes.USAGE_MEDIA) {
                screen.acquire();
                return;
            }
        }
        if (screen.isHeld()) screen.release();
    }

    void stop() {
        audio.unregisterAudioPlaybackCallback(this);
        if (screen.isHeld()) screen.release();
    }
}
