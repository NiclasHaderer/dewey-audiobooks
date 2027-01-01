package io.dewey.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.splashscreen.SplashScreenViewProvider;
import androidx.lifecycle.Lifecycle;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.WebViewListener;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends BridgeActivity {

    private static final long LAUNCH_SCREEN_MAX_MS = 10_000;
    private static final long RETURN_SCREEN_MAX_MS = 1_000;

    private boolean rendererGone = false;

    private boolean pageRendered = false;
    private Runnable uncoverPage = () -> {};

    @Override
    public void onStart() {
        super.onStart();
        if (rendererGone) {
            rendererGone = false;
            recreate();
        }
    }

    // When the app comes back, Android shows a picture of its last screen until the window draws for the first time.
    // After 10 seconds in the background the WebView has dropped the painted page, and that first draw would be empty. So
    // the window waits for the page, but not for long, because a page that is stuck must not look like it still works.
    @Override
    public void onRestart() {
        super.onRestart();
        long giveUpAt = SystemClock.uptimeMillis() + RETURN_SCREEN_MAX_MS;
        AtomicBoolean pagePainted = new AtomicBoolean();
        afterPagePaint(() -> pagePainted.set(true));
        View content = findViewById(android.R.id.content);
        content.getViewTreeObserver().addOnPreDrawListener(
            new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (!pagePainted.get() && SystemClock.uptimeMillis() < giveUpAt) return false;
                    content.getViewTreeObserver().removeOnPreDrawListener(this);
                    return true;
                }
            }
        );
    }

    private void afterPagePaint(Runnable then) {
        bridge.getWebView().postVisualStateCallback(
            0,
            new WebView.VisualStateCallback() {
                @Override
                public void onComplete(long requestId) {
                    then.run();
                }
            }
        );
    }

    // The page has its content, but the WebView still has to paint it.
    void onPageRendered() {
        afterPagePaint(() -> {
            pageRendered = true;
            uncoverPage.run();
        });
    }

    // Android hands over the launch screen as a view on top of the page once the window has drawn for the first time. It
    // stays there until the page is painted. Holding back that first draw instead would leave the page without text and
    // images at first, because the WebView gets no memory to paint with before it.
    private void coverPage(SplashScreenViewProvider launchScreen, long giveUpAt) {
        // Without a fade, because the first draws of the page are slow, and a fade would take several of them.
        uncoverPage = launchScreen::remove;
        launchScreen.getView().postDelayed(uncoverPage, giveUpAt - SystemClock.uptimeMillis());
        if (pageRendered) onPageRendered();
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
        // Without this the launch screen goes away seconds before the page has rendered, and the screen is empty until
        // then. A page that fails to render must not hide behind the launch screen for good, so the wait is limited.
        long giveUpAt = SystemClock.uptimeMillis() + LAUNCH_SCREEN_MAX_MS;
        SplashScreen launchScreen = SplashScreen.installSplashScreen(this);
        // Android does not hand over the launch screen when it replaces a running activity. On Android 12, androidx resets
        // the colors of the system bars when it is handed over. In both cases the window waits for the page instead.
        boolean isReplacing = getLastNonConfigurationInstance() != null;
        boolean isAndroid12 = Build.VERSION.SDK_INT == Build.VERSION_CODES.S || Build.VERSION.SDK_INT == Build.VERSION_CODES.S_V2;
        if (isReplacing || isAndroid12) {
            launchScreen.setKeepOnScreenCondition(() -> !pageRendered && SystemClock.uptimeMillis() < giveUpAt);
        } else {
            launchScreen.setOnExitAnimationListener(view -> coverPage(view, giveUpAt));
        }
        registerPlugin(LaunchScreenPlugin.class);
        registerPlugin(AppStoragePlugin.class);
        registerPlugin(AppearancePlugin.class);
        registerPlugin(LocalNetworkPlugin.class);
        registerPlugin(BookFilesPlugin.class);
        registerPlugin(PlayStatesPlugin.class);
        registerPlugin(AudioPlugin.class);
        registerPlugin(CoversPlugin.class);
        // Before Android 12, the back button closes the activity, and that stops the book. The page handles back itself, but
        // only once it has loaded. Until then, move the app to the background like newer versions do. Added before the
        // plugins, because the callback added last goes first, and that has to be the one of the page.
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
        super.onCreate(savedInstanceState);
        // Until the page paints, the WebView shows its own background, which is not the page's.
        bridge.getWebView().setBackgroundColor(getColor(R.color.app_background));
        // Without this the WebView only paints text and images after the window has drawn, which is too late for
        // onRestart.
        bridge.getWebView().getSettings().setOffscreenPreRaster(true);
        // Android can kill the page's renderer to free memory while the app is in the background. If we don't handle
        // that, the whole app dies.
        //
        // The WebView can't be used after that, so the activity is recreated with a new one. In the background it is only
        // destroyed, because a new page would take back the memory Android just freed. Android creates it again when the
        // app is opened, and shows the launch screen until the new page has rendered. It refuses to destroy an activity
        // that is just being opened, which happens when a frozen app only hears about the renderer then.
        bridge.addWebViewListener(
            new WebViewListener() {
                @Override
                public boolean onRenderProcessGone(WebView webView, RenderProcessGoneDetail detail) {
                    if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                        recreate();
                    } else if (!releaseInstance()) {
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
    }
}
