package io.dewey.app;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(WebBuildPlugin.class);
        registerPlugin(BookFilesPlugin.class);
        registerPlugin(AudioPlugin.class);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        // Before Android 12, back finishes the activity, which takes the page and with it the playing book. Sending
        // the app to the background instead is what later versions do.
        getOnBackPressedDispatcher().addCallback(
            this,
            new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    moveTaskToBack(true);
                }
            }
        );
    }
}
