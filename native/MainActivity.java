package com.prsocial.automation;

import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.getcapacitor.BridgeActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Random;

public class MainActivity extends BridgeActivity {

    private WebView prWebView;
    private WebView igWebView;
    private LinearLayout browserOverlay;
    private FrameLayout browserContainer;
    private Button topActionBtn;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isRunning = false;
    private int completedTasks = 0;
    private int targetTasks = 50;
    private int stuckCounter = 0;
    private boolean waitingForIg = false;
    private Random random = new Random();

    private static final String REMOTE_ENGINE_URL =
            "https://raw.githubusercontent.com/qazxswqa0000-star/pr-social-apk/main/www/engine.js";

    private String cachedRemoteScript = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupWebViewsAndOverlay();
        this.bridge.getWebView().addJavascriptInterface(new EngineBridge(), "AndroidEngine");
    }

    private void setupWebViewsAndOverlay() {
        FrameLayout root = findViewById(android.R.id.content);

        prWebView = new WebView(this);
        igWebView = new WebView(this);

        configureMobileWebView(prWebView);
        configureMobileWebView(igWebView);

        prWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!cachedRemoteScript.isEmpty()) {
                    view.evaluateJavascript(cachedRemoteScript, null);
                }
                if (isRunning) {
                    sendLog("PR.SOCIAL loaded: " + url);
                }
            }
        });

        igWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (!cachedRemoteScript.isEmpty()) {
                    view.evaluateJavascript(cachedRemoteScript, null);
                }
                if (isRunning && waitingForIg && url.contains("instagram.com")) {
                    sendLog("Instagram target loaded. Executing...");
                    handler.postDelayed(() -> executeInstagramAction(url), 3200 + random.nextInt(1500));
                }
            }
        });

        browserOverlay = new LinearLayout(this);
        browserOverlay.setOrientation(LinearLayout.VERTICAL);
        browserOverlay.setBackgroundColor(Color.parseColor("#110f10"));
        browserOverlay.setVisibility(View.GONE);

        topActionBtn = new Button(this);
        topActionBtn.setText("DONE LOGIN — RETURN TO ENGINE");
        topActionBtn.setBackgroundColor(Color.parseColor("#d4af37"));
        topActionBtn.setTextColor(Color.parseColor("#110f10"));
        topActionBtn.setOnClickListener(v -> {
            if (isRunning) {
                isRunning = false;
                waitingForIg = false;
                notifyStopped();
                sendLog("Engine stopped by user.");
            }
            hideBrowserOverlay();
        });

        browserContainer = new FrameLayout(this);
        browserOverlay.addView(topActionBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        browserOverlay.addView(browserContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));

        browserContainer.addView(prWebView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        browserContainer.addView(igWebView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(browserOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void showPrView() {
        browserOverlay.setVisibility(View.VISIBLE);
        igWebView.setVisibility(View.GONE);
        prWebView.setVisibility(View.VISIBLE);
    }

    private void showIgView() {
        browserOverlay.setVisibility(View.VISIBLE);
        prWebView.setVisibility(View.GONE);
        igWebView.setVisibility(View.VISIBLE);
    }

    private void hideBrowserOverlay() {
        CookieManager.getInstance().flush();
        browserOverlay.setVisibility(View.GONE);
        topActionBtn.setText("DONE LOGIN — RETURN TO ENGINE");
        topActionBtn.setBackgroundColor(Color.parseColor("#d4af37"));
    }

    private void configureMobileWebView(WebView wv) {
        WebSettings settings = wv.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
    }

    private void sendLog(String msg) {
        String safe = msg.replace("'", "\\'").replace("\n", " ");
        handler.post(() -> bridge.getWebView().evaluateJavascript("window.onNativeLog('" + safe + "')", null));
    }

    private void updateCounter(int count) {
        handler.post(() -> {
            bridge.getWebView().evaluateJavascript("window.onNativeTaskDone(" + count + ")", null);
            if (isRunning) {
                String lim = targetTasks == 0 ? "INF" : String.valueOf(targetTasks);
                topActionBtn.setText("RUNNING (" + count + " / " + lim + ") — TAP TO STOP");
            }
        });
    }

    private void notifyStopped() {
        handler.post(() -> {
            bridge.getWebView().evaluateJavascript("window.onNativeStopped()", null);
            hideBrowserOverlay();
        });
    }

    private void fetchRemoteEngineAndStart() {
        new Thread(() -> {
            try {
                URL url = new URL(REMOTE_ENGINE_URL + "?t=" + System.currentTimeMillis());
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
                reader.close();
                cachedRemoteScript = sb.toString();
                sendLog("Engine synced with cloud script.");
            } catch (Exception e) {
                sendLog("Using cached engine script.");
            }

            handler.post(() -> {
                String lim = targetTasks == 0 ? "INF" : String.valueOf(targetTasks);
                topActionBtn.setText("RUNNING (0 / " + lim + ") — TAP TO STOP");
                topActionBtn.setBackgroundColor(Color.parseColor("#b62324"));
                showPrView();
                prWebView.loadUrl("https://pr.social/tasks");
                handler.postDelayed(MainActivity.this::runPrLoop, 4000);
            });
        }).start();
    }

    private void applyCookies(String rawInput, String defaultUrl, String defaultDomain) {
        CookieManager cm = CookieManager.getInstance();
        rawInput = rawInput.trim();
        if (rawInput.isEmpty()) return;

        try {
            if (rawInput.startsWith("[") || rawInput.startsWith("{")) {
                JSONArray arr = rawInput.startsWith("[") ? new JSONArray(rawInput) : new JSONArray("[" + rawInput + "]");
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.getJSONObject(i);
                    String name = obj.getString("name");
                    String val = obj.getString("value");
                    String domain = obj.optString("domain", defaultDomain);
                    String path = obj.optString("path", "/");
                    String cookieStr = name + "=" + val + "; Domain=" + domain + "; Path=" + path + "; Secure";
                    cm.setCookie(defaultUrl, cookieStr);
                }
            } else {
                cm.setCookie(defaultUrl, "sessionid=" + rawInput + "; Domain=" + defaultDomain + "; Path=/; Secure");
            }
            cm.flush();
        } catch (Exception e) {
            sendLog("Cookie warning: " + e.getMessage());
        }
    }

    private void runPrLoop() {
        if (!isRunning) return;

        if (targetTasks > 0 && completedTasks >= targetTasks) {
            sendLog("Target limit (" + targetTasks + ") reached. Completed!");
            isRunning = false;
            notifyStopped();
            return;
        }

        if (waitingForIg) {
            handler.postDelayed(this::runPrLoop, 2000);
            return;
        }

        String callJs = cachedRemoteScript + "\n(window.PR_REMOTE_ENGINE ? window.PR_REMOTE_ENGINE.runPrStep() : 'SCANNING');";

        prWebView.evaluateJavascript(callJs, value -> {
            if (!isRunning) return;
            String res = value != null ? value.replace("\"", "") : "SCANNING";

            if (res.equals("LOGIN_REQUIRED")) {
                sendLog("ERROR: PR.SOCIAL not logged in! Tap 'Open PR.SOCIAL Login'.");
                isRunning = false;
                notifyStopped();
                return;
            } else if (res.equals("REDIRECT_TASKS")) {
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2500);
            } else if (res.equals("NO_TASKS")) {
                sendLog("Standby: No active Instagram tasks right now...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 3500);
            } else if (res.equals("COUNTDOWN_WAIT")) {
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 1500);
            } else if (res.equals("RETRY") || res.equals("SKIPPED_FULL") || res.equals("CONTINUED_TASK")) {
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2000);
            } else if (res.equals("OPENED_MODAL")) {
                sendLog("Task modal opened. Clicking Start...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 1500);
            } else if (res.equals("CLICKED_START")) {
                sendLog("Started Task #" + (completedTasks + 1) + ". Opening Instagram...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 1800);
            } else if (res.startsWith("OPEN_IG|")) {
                String igUrl = res.split("\\|", 2)[1];
                stuckCounter = 0;
                waitingForIg = true;
                showIgView();
                igWebView.loadUrl(igUrl);
                handler.postDelayed(this::runPrLoop, 2500);
            } else {
                stuckCounter++;
                if (stuckCounter >= 8) {
                    sendLog("Refreshing PR.SOCIAL tasks...");
                    prWebView.loadUrl("https://pr.social/tasks");
                    stuckCounter = 0;
                    handler.postDelayed(this::runPrLoop, 3500);
                } else {
                    handler.postDelayed(this::runPrLoop, 2000);
                }
            }
        });
    }

    private void executeInstagramAction(String url) {
        if (!isRunning) return;

        boolean isPost = url.contains("/p/") || url.contains("/reel/") || url.contains("/tv/");
        String callJs = cachedRemoteScript + "\n(window.PR_REMOTE_ENGINE ? window.PR_REMOTE_ENGINE.runIgStep(" + isPost + ") : 'UNKNOWN');";

        igWebView.evaluateJavascript(callJs, value -> {
            String status = value != null ? value.replace("\"", "") : "UNKNOWN";
            if (status.equals("LOGIN_REQUIRED")) {
                sendLog("ERROR: Instagram not logged in! Tap 'Open Instagram Login'.");
                isRunning = false;
                waitingForIg = false;
                notifyStopped();
                return;
            }
            if (status.equals("CONTINUED")) {
                handler.postDelayed(() -> executeInstagramAction(url), 3000);
                return;
            }

            boolean success = status.equals("LIKED") || status.equals("FOLLOWED") || status.equals("ALREADY_LIKED") || status.equals("ALREADY_FOLLOWING");
            sendLog("Instagram result: " + status);

            handler.postDelayed(() -> verifyOnPrSocial(success), 2500);
        });
    }

    private void verifyOnPrSocial(boolean actionSuccess) {
        showPrView();
        handler.postDelayed(() -> {
            String checkJs = cachedRemoteScript + "\n(window.PR_REMOTE_ENGINE ? window.PR_REMOTE_ENGINE.runVerifyStep() : 'NO_CHECK');";
            prWebView.evaluateJavascript(checkJs, res -> {
                if (actionSuccess) {
                    completedTasks++;
                    updateCounter(completedTasks);
                    sendLog("Task #" + completedTasks + " verified and completed.");
                }
                handler.postDelayed(() -> {
                    String nextJs = cachedRemoteScript + "\nif(window.PR_REMOTE_ENGINE) window.PR_REMOTE_ENGINE.runNextStep();";
                    prWebView.evaluateJavascript(nextJs, null);
                    waitingForIg = false;
                    runPrLoop();
                }, 2500);
            });
        }, 1200);
    }

    public class EngineBridge {
        @JavascriptInterface
        public void showBrowser(String site) {
            handler.post(() -> {
                topActionBtn.setText("DONE LOGIN — RETURN TO ENGINE");
                topActionBtn.setBackgroundColor(Color.parseColor("#d4af37"));
                if ("ig".equals(site)) {
                    showIgView();
                    igWebView.loadUrl("https://www.instagram.com/accounts/login/");
                } else {
                    showPrView();
                    prWebView.loadUrl("https://pr.social/tasks");
                }
            });
        }

        @JavascriptInterface
        public void startAutomation(String prCookies, String igCookies, int target) {
            handler.post(() -> {
                targetTasks = target;
                completedTasks = 0;
                stuckCounter = 0;
                waitingForIg = false;
                isRunning = true;

                if (!prCookies.isEmpty() || !igCookies.isEmpty()) {
                    sendLog("Applying session cookies...");
                    applyCookies(prCookies, "https://pr.social", ".pr.social");
                    applyCookies(igCookies, "https://www.instagram.com", ".instagram.com");
                }

                sendLog("Syncing engine & loading PR.SOCIAL...");
                fetchRemoteEngineAndStart();
            });
        }

        @JavascriptInterface
        public void stopAutomation() {
            handler.post(() -> {
                isRunning = false;
                waitingForIg = false;
                hideBrowserOverlay();
                sendLog("Engine stopped by user.");
            });
        }
    }
}
