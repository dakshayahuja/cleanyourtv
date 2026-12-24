package com.gathin.photodream;

import android.content.Intent;
import android.service.dreams.DreamService;
import android.view.KeyEvent;

/**
 * The system screensaver: the Scene. Right shows the next picture, Menu opens the settings, the volume and playback
 * buttons do their own work, and any other key wakes the TV back to where it was.
 */
public class PhotoDream extends DreamService {

    private Scene scene;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);   // or every key would close it before dispatchKeyEvent
        setFullscreen(true);
        scene = new Scene(this);
        setContentView(scene.root);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        switch (RemoteButton.of(event)) {
            case PASS:
                return super.dispatchKeyEvent(event);
            case NEXT:
                if (scene != null) scene.next();
                return true;
            case SETTINGS:
                startActivity(new Intent(this, PanelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                wakeUp();
                return true;
            case LEAVE:
                wakeUp();
                return true;
            default:
                return true;
        }
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (scene != null) scene.start();
    }

    @Override
    public void onDreamingStopped() {
        if (scene != null) scene.stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (scene != null) scene.stop();
        super.onDetachedFromWindow();
    }
}
