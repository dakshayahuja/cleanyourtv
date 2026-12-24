package com.gathin.photodream;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;

/**
 * The photos from a button on the remote: the first press opens them, each further one shows the next. A launcher maps
 * the button to com.gathin.photodream/.ButtonActivity.
 *
 * Not the system screensaver, because TCL's firmware closes that on its app buttons before any app gets the key
 * (TclPhoneWindowManagerEx: "wakenDreams!"). It does not keep the screen on either: once the TV is idle long enough the
 * screensaver takes over, with the TV's own sleep timer, and this closes underneath it.
 */
public class ButtonActivity extends Activity {

    private Scene scene;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scene = new Scene(this);
        setContentView(scene.root);
        scene.start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        scene.next();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        switch (RemoteButton.of(event)) {
            case PASS:
                return super.dispatchKeyEvent(event);
            case NEXT:
                scene.next();
                return true;
            case SETTINGS:
                startActivity(new Intent(this, PanelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
                return true;
            case LEAVE:
                finish();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        finish();
    }

    @Override
    protected void onDestroy() {
        scene.stop();
        super.onDestroy();
    }
}
