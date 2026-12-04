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
import java.util.Random;

public class MainActivity extends BridgeActivity {

    private WebView prWebView;
    private WebView igWebView;
    private LinearLayout browserOverlay;
    private FrameLayout browserContainer;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isRunning = false;
    private int completedTasks = 0;
    private int targetTasks = 50;
    private int stuckCounter = 0;
    private boolean waitingForIg = false;
    private Random random = new Random();

    // Windows 10 Chrome Desktop User-Agent
    private static final String DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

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

        configureDesktopWebView(prWebView);
        configureDesktopWebView(igWebView);

        prWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                injectDesktopViewport(view);
                if (isRunning) {
                    sendLog("Desktop PR.SOCIAL loaded: " + url);
                }
            }
        });

        igWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                injectDesktopViewport(view);
                if (isRunning && waitingForIg && url.contains("instagram.com")) {
                    sendLog("Desktop Instagram target loaded. Executing...");
                    handler.postDelayed(() -> executeInstagramAction(url), 3000 + random.nextInt(1500));
                }
            }
        });

        browserOverlay = new LinearLayout(this);
        browserOverlay.setOrientation(LinearLayout.VERTICAL);
        browserOverlay.setBackgroundColor(Color.parseColor("#110f10"));
        browserOverlay.setVisibility(View.GONE);

        Button closeBtn = new Button(this);
        closeBtn.setText("DONE LOGIN — RETURN TO ENGINE");
        closeBtn.setBackgroundColor(Color.parseColor("#d4af37"));
        closeBtn.setTextColor(Color.parseColor("#110f10"));
        closeBtn.setOnClickListener(v -> hideBrowserOverlay());

        browserContainer = new FrameLayout(this);
        browserOverlay.addView(closeBtn, new LinearLayout.LayoutParams(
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

    private void configureDesktopWebView(WebView wv) {
        WebSettings settings = wv.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(DESKTOP_USER_AGENT);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        wv.setInitialScale(50);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
    }

    private void injectDesktopViewport(WebView wv) {
        String js = "var meta = document.querySelector('meta[name=\"viewport\"]');" +
                "if (!meta) { meta = document.createElement('meta'); meta.name = 'viewport'; document.head.appendChild(meta); }" +
                "meta.content = 'width=1280, initial-scale=0.5';";
        wv.evaluateJavascript(js, null);
    }

    private void hideBrowserOverlay() {
        CookieManager.getInstance().flush();
        browserOverlay.setVisibility(View.GONE);
        sendLog("Desktop browser session saved.");
    }

    private void sendLog(String msg) {
        String safe = msg.replace("'", "\\'").replace("\n", " ");
        handler.post(() -> bridge.getWebView().evaluateJavascript("window.onNativeLog('" + safe + "')", null));
    }

    private void updateCounter(int count) {
        handler.post(() -> bridge.getWebView().evaluateJavascript("window.onNativeTaskDone(" + count + ")", null));
    }

    private void notifyStopped() {
        handler.post(() -> bridge.getWebView().evaluateJavascript("window.onNativeStopped()", null));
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
            sendLog("Target limit (" + targetTasks + ") reached. Stopping.");
            isRunning = false;
            notifyStopped();
            return;
        }

        if (waitingForIg) {
            handler.postDelayed(this::runPrLoop, 2000);
            return;
        }

        // হুবহু ডেস্কটপ সাইটের লজিক (pr_bot_gui.py অনুযায়ী)
        String js = "(function() {" +
                "  let url = window.location.href;" +
                "  if (url.includes('/login') || document.querySelector('input[type=\"password\"]')) return 'LOGIN_REQUIRED';" +
                "  if (url.includes('/my-tasks')) { window.location.href = 'https://pr.social/tasks'; return 'REDIRECT_TASKS'; }" +
                "  let bodyText = document.body ? document.body.innerText : '';" +
                "  if (bodyText.includes('No tasks on Instagram right now')) return 'NO_TASKS';" +
                "  let btns = Array.from(document.querySelectorAll('button, a, div[role=\"button\"]'));" +
                "  let retry = btns.find(b => b.innerText && b.innerText.includes('Try again'));" +
                "  if (retry) { retry.click(); return 'RETRY'; }" +
                "  let nextTask = btns.find(b => b.innerText && b.innerText.includes('Next task'));" +
                "  if (bodyText.includes('All places are taken') && nextTask) { nextTask.click(); return 'SKIPPED_FULL'; }" +
                "  let igLink = Array.from(document.querySelectorAll('a, span, div')).find(el => {" +
                "    let t = el.innerText || '';" +
                "    let h = el.href || '';" +
                "    return (t.includes('www.instagr') || h.includes('instagram.com/')) && el.offsetParent !== null;" +
                "  });" +
                "  if (igLink) {" +
                "    let href = igLink.href || (igLink.closest('a') ? igLink.closest('a').href : '');" +
                "    if (!href) {" +
                "      let m = igLink.innerText.match(/https?:\\/\\/[^\\s]+/);" +
                "      if (m) href = m[0];" +
                "    }" +
                "    if (href && href.includes('instagr')) return 'OPEN_IG|' + href;" +
                "  }" +
                "  let startBtn = btns.find(b => b.innerText && b.innerText.trim() === 'Start' && !b.disabled && b.offsetParent !== null);" +
                "  if (startBtn) { startBtn.click(); return 'CLICKED_START'; }" +
                "  let igTab = btns.find(b => b.innerText && b.innerText.trim() === 'Instagram');" +
                "  if (igTab && !bodyText.includes('Follow on Instagram') && !bodyText.includes('Like on Instagram')) { igTab.click(); return 'CLICKED_TAB'; }" +
                "  return 'SCANNING';" +
                "})();";

        prWebView.evaluateJavascript(js, value -> {
            if (!isRunning) return;
            String res = value != null ? value.replace("\"", "") : "SCANNING";

            if (res.equals("LOGIN_REQUIRED")) {
                sendLog("ERROR: PR.SOCIAL not logged in! Tap 'Open PR.SOCIAL Login'.");
                isRunning = false;
                notifyStopped();
                return;
            } else if (res.equals("REDIRECT_TASKS")) {
                sendLog("Navigating to Desktop Tasks feed...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 3000);
            } else if (res.equals("NO_TASKS")) {
                sendLog("Standby: No active Instagram tasks right now...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 3500);
            } else if (res.equals("RETRY") || res.equals("SKIPPED_FULL")) {
                sendLog("Task full/unavailable. Skipping to next...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2000);
            } else if (res.equals("CLICKED_TAB")) {
                sendLog("Selected Instagram category tab...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2000);
            } else if (res.equals("CLICKED_START")) {
                sendLog("Initiating Task #" + (completedTasks + 1) + "...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2000);
            } else if (res.startsWith("OPEN_IG|")) {
                String igUrl = res.split("\\|", 2)[1];
                stuckCounter = 0;
                waitingForIg = true;
                sendLog("Opening Instagram desktop target...");
                igWebView.loadUrl(igUrl);
                handler.postDelayed(this::runPrLoop, 2500);
            } else {
                stuckCounter++;
                if (stuckCounter == 2 || stuckCounter == 5) {
                    sendLog("Scanning Desktop PR.SOCIAL feed...");
                }
                if (stuckCounter >= 7) {
                    sendLog("Refreshing Desktop workspace...");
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
        String js = "(function() {" +
                "  if (window.location.href.includes('/accounts/login')) return 'LOGIN_REQUIRED';" +
                "  let cont = Array.from(document.querySelectorAll('button, div[role=\"button\"]')).find(b => b.innerText && b.innerText.trim() === 'Continue');" +
                "  if (cont) { cont.click(); return 'CONTINUED'; }" +
                (isPost ?
                "  let unlike = document.querySelector('svg[aria-label=\"Unlike\"]');" +
                "  if (unlike) return 'ALREADY_LIKED';" +
                "  let likeSvg = document.querySelector('svg[aria-label=\"Like\"]');" +
                "  if (likeSvg) {" +
                "    let btn = likeSvg.closest('[role=\"button\"]') || likeSvg.closest('button') || likeSvg.parentElement;" +
                "    if (btn) { btn.click(); return 'LIKED'; }" +
                "  }" +
                "  return 'LIKE_NOT_FOUND';"
                :
                "  let btns = Array.from(document.querySelectorAll('header button, main button, div[role=\"button\"]'));" +
                "  let followBtn = btns.find(b => b.innerText && (b.innerText.trim() === 'Follow' || b.innerText.trim() === 'Follow Back'));" +
                "  if (followBtn) { followBtn.click(); return 'FOLLOWED'; }" +
                "  let following = btns.find(b => b.innerText && (b.innerText.trim() === 'Following' || b.innerText.trim() === 'Requested'));" +
                "  if (following) return 'ALREADY_FOLLOWING';" +
                "  return 'FOLLOW_NOT_FOUND';"
                ) +
                "})();";

        igWebView.evaluateJavascript(js, value -> {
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
            sendLog("Desktop Instagram action: " + status);

            handler.postDelayed(() -> verifyOnPrSocial(success), 2500);
        });
    }

    private void verifyOnPrSocial(boolean actionSuccess) {
        String checkJs = "(function() {" +
                "  let btns = Array.from(document.querySelectorAll('button, a'));" +
                "  let chk = btns.find(b => b.innerText && (b.innerText.includes('Check my') || b.innerText.includes('Confirm')));" +
                "  if (chk) { chk.click(); return 'CHECKED'; }" +
                "  return 'NO_CHECK';" +
                "})();";

        prWebView.evaluateJavascript(checkJs, res -> {
            if (actionSuccess) {
                completedTasks++;
                updateCounter(completedTasks);
                sendLog("Task #" + completedTasks + " verified and completed.");
            }
            handler.postDelayed(() -> {
                prWebView.evaluateJavascript("(function(){ let n = Array.from(document.querySelectorAll('button, a')).find(b => b.innerText && b.innerText.trim() === 'Next'); if(n) n.click(); })();", null);
                waitingForIg = false;
                runPrLoop();
            }, 2500);
        });
    }

    public class EngineBridge {
        @JavascriptInterface
        public void showBrowser(String site) {
            handler.post(() -> {
                browserOverlay.setVisibility(View.VISIBLE);
                if ("ig".equals(site)) {
                    prWebView.setVisibility(View.GONE);
                    igWebView.setVisibility(View.VISIBLE);
                    igWebView.loadUrl("https://www.instagram.com/accounts/login/");
                } else {
                    igWebView.setVisibility(View.GONE);
                    prWebView.setVisibility(View.VISIBLE);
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

                sendLog("Loading Desktop PR.SOCIAL task feed...");
                prWebView.loadUrl("https://pr.social/tasks");
                handler.postDelayed(MainActivity.this::runPrLoop, 4000);
            });
        }

        @JavascriptInterface
        public void stopAutomation() {
            handler.post(() -> {
                isRunning = false;
                waitingForIg = false;
                sendLog("Engine stopped by user.");
            });
        }
    }
}
