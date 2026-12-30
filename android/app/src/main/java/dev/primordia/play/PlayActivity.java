package dev.primordia.play;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import dev.primordia.link.Connection;
import dev.primordia.link.Link;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * The whole app: one web view. It shows the app's own start page ({@code assets/start}) until the phone is on the owner's network,
 * and the phone page of the owner's computer from then on.
 *
 * <p>The start page asks for things by going to {@code app://…}, which is only listened to while the start page is up, so the phone
 * page has no way into the app.
 */
public final class PlayActivity extends Activity {
    private static final String START = "file:///android_asset/start/index.html";
    private static final long SLOW = 20_000, AWAY = 5 * 60_000;
    private static final int OLDEST_WEB_VIEW = 90;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Opening and closing the connection may take a moment and must keep their order. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable watch = this::watch, away = this::leave;

    private SharedPreferences saved;
    private WebView web;
    private FrameLayout frame;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenDone;

    private volatile Connection connection;
    private volatile String interfaceName = "";
    private volatile int opened;  // the attempt that the connection belongs to
    private int attempt;          // counts up so that an answer for an earlier try is not taken for this one's
    private long since;
    private boolean onStartPage, startPageReady, playing, left;
    private String screen = "welcome", detail = "";

    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override public void onLinkPropertiesChanged(Network n, LinkProperties p) {
            changed(p.getInterfaceName() == null ? "" : p.getInterfaceName());
        }

        @Override public void onLost(Network n) { changed(""); }

        private void changed(String name) {
            interfaceName = name;
            Connection c = connection;
            if (c != null) c.networkChanged(name);
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        saved = getSharedPreferences("invite", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.ink));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " PrimordiaApp/1");
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new Fullscreen());
        WebView.setWebContentsDebuggingEnabled(BuildInfo.DEBUG);

        frame = new FrameLayout(this);
        frame.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        if (android.os.Build.VERSION.SDK_INT >= 30) { // behind the camera too: the pages keep clear of it by themselves
            WindowManager.LayoutParams look = getWindow().getAttributes();
            look.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            getWindow().setAttributes(look);
        }
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(network);

        showStart("connecting", "");
        if (!take(getIntent())) connect();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        take(intent);
    }

    /** @return whether the intent held an invite */
    private boolean take(Intent intent) {
        if (!Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null
                || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;
        join(intent.getData().toString());
        return true;
    }

    /** Joins with a new invite, in place of whatever this phone had joined before. */
    private void join(String text) {
        Invite invite = Invite.read(text);
        if (invite == null) {
            if (!playing) {
                disconnect(); // or it would go on to say how the old one is doing
                showStart("welcome", "That isn't a Primordia invite.");
            }
            return;
        }
        // The same invite tapped again: the key is spent, but this phone is already in.
        if (invite.key().equals(saved.getString("key", null))) {
            if (connection == null || !playing) connect();
            return;
        }
        String old = saved.getString("dir", null);
        saved.edit().putString("computer", invite.computer()).putString("key", invite.key()).putString("name", invite.name())
                .putString("dir", "link-" + System.currentTimeMillis()).apply();
        connect();
        if (old != null) worker.execute(() -> delete(new File(getFilesDir(), old)));
    }

    private static void delete(File file) {
        File[] inside = file.listFiles();
        if (inside != null) for (File f : inside) delete(f);
        file.delete();
    }

    private void connect() {
        disconnect();
        String computer = saved.getString("computer", null), dir = saved.getString("dir", null);
        if (computer == null || dir == null) {
            showStart("welcome", "");
            return;
        }
        if (tooOld()) {
            showStart("old", "");
            return;
        }
        String key = saved.getString("key", ""), name = saved.getString("name", "primordia-friend");
        int mine = attempt;
        since = System.currentTimeMillis();
        showStart("connecting", "");
        watch(); // from now, not from when the connection opens: that may be what takes long
        worker.execute(() -> {
            try {
                File home = new File(getFilesDir(), dir);
                home.mkdirs();
                Connection c = Link.open(home.getPath(), name, key, computer, BuildInfo.control(this), new AndroidPhone());
                opened = mine;
                connection = c;
                c.networkChanged(interfaceName);
            } catch (Exception e) {
                main.post(() -> { if (mine == attempt) showStart("failed", String.valueOf(e.getMessage())); });
            }
        });
    }

    /** Web views from before 2021 cannot see the phone's networks from an app like this one, and so never start the picture. */
    private static boolean tooOld() {
        PackageInfo view = WebView.getCurrentWebViewPackage();
        if (view == null || view.versionName == null) return false;
        try {
            return Integer.parseInt(view.versionName.split("\\.")[0]) < OLDEST_WEB_VIEW;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void updateWebView() {
        PackageInfo view = WebView.getCurrentWebViewPackage();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + (view == null ? "com.google.android.webview" : view.packageName))));
        } catch (ActivityNotFoundException e) {
            connect();
        }
    }

    private void disconnect() {
        attempt++;
        playing = false;
        main.removeCallbacks(watch);
        worker.execute(() -> {
            Connection c = connection;
            connection = null;
            if (c != null) c.close();
        });
    }

    /** Follows the connection, from the first try to the end of play. */
    private void watch() {
        main.removeCallbacks(watch);
        Connection c = connection;
        if (opened != attempt) c = null; // still the one before, on its way out
        String state = c == null ? Link.StateStarting : c.state();
        if (state.equals(Link.StateReady)) {
            if (!playing) {
                playing = true;
                onStartPage = false;
                web.loadUrl(c.url());
            }
        } else if (state.equals(Link.StateRefused)) {
            playing = false;
            showStart("refused", c.detail());
        } else if (state.equals(Link.StateFailed)) {
            playing = false;
            showStart("failed", c.detail());
        } else if (!playing && System.currentTimeMillis() - since > SLOW) {
            showStart("slow", "");
        }
        main.postDelayed(watch, playing ? 2000 : 250);
    }

    private void showStart(String name, String more) {
        boolean same = onStartPage && screen.equals(name) && detail.equals(more);
        screen = name;
        detail = more;
        if (!onStartPage) {
            onStartPage = true;
            startPageReady = false;
            web.loadUrl(START);
        } else if (startPageReady && !same) {
            tellStart();
        }
    }

    private void tellStart() {
        web.evaluateJavascript("show(" + JSONObject.quote(screen) + "," + JSONObject.quote(detail) + ")", null);
    }

    private void paste() {
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        join(clip == null || clip.getItemCount() == 0 ? "" : String.valueOf(clip.getItemAt(0).coerceToText(this)));
    }

    private final class Pages extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri to = request.getUrl();
            if ("app".equals(to.getScheme())) {
                if (onStartPage) {
                    if ("paste".equals(to.getHost())) paste();
                    else if ("update".equals(to.getHost())) updateWebView();
                    else if ("retry".equals(to.getHost())) connect();
                }
                return true;
            }
            // The view stays on this phone's door to the owner's computer.
            Connection c = connection;
            return onStartPage || c == null || !to.getAuthority().equals(Uri.parse(c.url()).getAuthority());
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (onStartPage && url.startsWith(START)) {
                startPageReady = true;
                tellStart();
            }
            view.clearHistory();
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse answer) {
            if (request.isForMainFrame() && !onStartPage) asleep();
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame() && !onStartPage) asleep();
        }

        @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail gone) {
            // Android stops a page's process when memory is short, or it crashes. Not at once again if it keeps happening.
            frame.removeView(web);
            main.postDelayed(PlayActivity.this::recreate, 1000);
            return true;
        }

        /** The phone is on the network and the computer does not answer. */
        private void asleep() {
            disconnect();
            showStart("asleep", "");
        }
    }

    private final class Fullscreen extends WebChromeClient {
        @Override public void onShowCustomView(View view, CustomViewCallback done) {
            onHideCustomView();
            fullscreen = view;
            fullscreenDone = done;
            frame.addView(view, new FrameLayout.LayoutParams(-1, -1));
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); // the page asks for it, and a web view cannot
        }

        @Override public void onHideCustomView() {
            if (fullscreen == null) return;
            frame.removeView(fullscreen);
            fullscreen = null;
            fullscreenDone.onCustomViewHidden();
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        main.removeCallbacks(away);
        web.onResume();
        if (left || screen.equals("old")) connect();
        left = false;
    }

    /** Away for long: let the connection go, and with it the battery it uses. */
    private void leave() {
        left = true;
        disconnect();
    }

    @Override protected void onStop() {
        super.onStop();
        web.onPause(); // the page sees that it is hidden, as it would in a browser
        main.postDelayed(away, AWAY);
    }

    @Override protected void onDestroy() {
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
        main.removeCallbacksAndMessages(null);
        disconnect();
        worker.shutdown();
        web.destroy();
        super.onDestroy();
    }

    /** The phone page may take Back for itself, by {@code preventDefault()} on the event. If it does not, the app steps aside. */
    @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() {
        if (onStartPage) super.onBackPressed();
        else web.evaluateJavascript("dispatchEvent(new CustomEvent('primordia-back', {cancelable: true}))",
                free -> { if (!"false".equals(free)) moveTaskToBack(true); });
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideBars();
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
}
