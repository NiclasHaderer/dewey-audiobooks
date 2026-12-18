package io.dewey.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.splashscreen.SplashScreen;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    // The page starts talking to the server before the answer comes, so it is loaded again once access is granted.
    private final ActivityResultLauncher<String> askForLocalNetwork = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(),
        granted -> {
            if (granted) {
                bridge.reload();
            } else {
                Toast.makeText(
                    this,
                    "Without access to the local network the app cannot reach a server at home.",
                    Toast.LENGTH_LONG
                ).show();
            }
        }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        WebBuildPluginKt.forgetBuildsOfEarlierInstalls(this);
        registerPlugin(WebBuildPlugin.class);
        registerPlugin(LocalNetworkPlugin.class);
        registerPlugin(BookFilesPlugin.class);
        registerPlugin(AudioPlugin.class);
        super.onCreate(savedInstanceState);
        bridge.setWebViewClient(new MediaWebViewClient(bridge));
        // Until the page paints, the WebView shows its own background, which is not the page's.
        bridge.getWebView().setBackgroundColor(getColor(R.color.app_background));
        EdgeToEdge.enable(this);
        // From Android 17 on, an app needs this to reach anything on the local network, and a server at home usually is.
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            askForLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        // Before Android 12, back finishes the activity, which takes the page and with it the playing book. Later
        // versions send the app to the background themselves.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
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
}
