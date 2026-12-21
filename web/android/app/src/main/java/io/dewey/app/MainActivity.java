package io.dewey.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.splashscreen.SplashScreen;
import androidx.lifecycle.Lifecycle;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.WebViewListener;

public class MainActivity extends BridgeActivity {

    private static final long LAUNCH_SCREEN_MAX_MS = 10_000;
    private static final long PAGE_CHECK_MS = 100;

    private boolean rendererGone = false;

    private boolean pageShown = false;

    @Override
    public void onStart() {
        super.onStart();
        if (rendererGone) {
            rendererGone = false;
            recreate();
        }
    }

    // Android takes the launch screen down at the activity's first frame, but the page only paints once it has loaded
    // its code and what the app keeps, which takes seconds when the app starts from scratch, and until then only the
    // WebView's empty background shows. So the launch screen stays until the page has put something on screen. A page
    // that never renders is still shown after a while, so it does not hide behind the launch screen for good.
    private void waitForPage(long giveUpAt) {
        bridge
            .getWebView()
            .evaluateJavascript("document.getElementById('root')?.childElementCount > 0", painted -> {
                if ("true".equals(painted)) pageShown = true;
                else if (SystemClock.uptimeMillis() < giveUpAt) bridge
                    .getWebView()
                    .postDelayed(() -> waitForPage(giveUpAt), PAGE_CHECK_MS);
            });
    }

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
        long giveUpAt = SystemClock.uptimeMillis() + LAUNCH_SCREEN_MAX_MS;
        SplashScreen.installSplashScreen(this).setKeepOnScreenCondition(
            () -> !pageShown && SystemClock.uptimeMillis() < giveUpAt
        );
        registerPlugin(AppStoragePlugin.class);
        registerPlugin(LocalNetworkPlugin.class);
        registerPlugin(BookFilesPlugin.class);
        registerPlugin(AudioPlugin.class);
        super.onCreate(savedInstanceState);
        // Until the page paints, the WebView shows its own background, which is not the page's.
        bridge.getWebView().setBackgroundColor(getColor(R.color.app_background));
        waitForPage(giveUpAt);
        // Android can kill the page's renderer to free memory while the app is in the background. If we don't handle
        // that, the whole app dies.
        //
        // The WebView can't be used after that, so the activity is recreated with a new one. In the background this
        // waits until the app is shown again. Plugins don't answer a page in a stopped activity, and a new page would
        // take back the memory Android just freed.
        bridge.addWebViewListener(
            new WebViewListener() {
                @Override
                public boolean onRenderProcessGone(WebView webView, RenderProcessGoneDetail detail) {
                    if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                        recreate();
                    } else {
                        rendererGone = true;
                    }
                    return true;
                }
            }
        );
        EdgeToEdge.enable(this);
        // From Android 17 on, an app needs this to reach anything on the local network, and a server at home usually is.
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
        ) {
            askForLocalNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        // Before Android 12, the back button closes the activity, and that stops the book. Newer versions only move the
        // app to the background, so do the same here.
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
