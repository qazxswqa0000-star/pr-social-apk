package com.prsocial.automation;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import com.getcapacitor.BridgeActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Random;

public class MainActivity extends BridgeActivity {

    private WebView prWebView;
    private WebView igWebView;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isRunning = false;
    private int completedTasks = 0;
    private int targetTasks = 50;
    private int stuckCounter = 0;
    private boolean waitingForIg = false;
    private Random random = new Random();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setupHiddenWebViews();
        this.bridge.getWebView().addJavascriptInterface(new EngineBridge(), "AndroidEngine");
    }

    private void setupHiddenWebViews() {
        FrameLayout root = findViewById(android.R.id.content);

        prWebView = new WebView(this);
        igWebView = new WebView(this);

        configureWebView(prWebView);
        configureWebView(igWebView);

        FrameLayout.LayoutParams hiddenParams = new FrameLayout.LayoutParams(1, 1);
        root.addView(prWebView, 0, hiddenParams);
        root.addView(igWebView, 0, hiddenParams);

        igWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (isRunning && waitingForIg && url.contains("instagram.com")) {
                    handler.postDelayed(() -> executeInstagramAction(url), 3000 + random.nextInt(1500));
                }
            }
        });
    }

    private void configureWebView(WebView wv) {
        WebSettings settings = wv.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);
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
            sendLog("Cookie parse warning: " + e.getMessage());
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

        String js = "(function() {" +
                "  let bodyText = document.body ? document.body.innerText : '';" +
                "  if (bodyText.includes('No tasks on Instagram right now')) return 'NO_TASKS';" +
                "  let btns = Array.from(document.querySelectorAll('button, a, div[role=\"button\"]'));" +
                "  let retry = btns.find(b => b.innerText && b.innerText.includes('Try again'));" +
                "  if (retry) { retry.click(); return 'RETRY'; }" +
                "  let nextTask = btns.find(b => b.innerText && b.innerText.includes('Next task'));" +
                "  if (bodyText.includes('All places are taken') && nextTask) { nextTask.click(); return 'SKIPPED_FULL'; }" +
                "  let igLink = Array.from(document.querySelectorAll('a, span, div')).find(el => el.innerText && el.innerText.includes('www.instagr'));" +
                "  if (igLink) {" +
                "    let href = igLink.href || (igLink.closest('a') ? igLink.closest('a').href : '');" +
                "    if (!href) {" +
                "      let m = igLink.innerText.match(/https?:\\/\\/[^\\s]+/);" +
                "      if (m) href = m[0];" +
                "    }" +
                "    if (href) return 'OPEN_IG|' + href;" +
                "  }" +
                "  let startBtn = btns.find(b => b.innerText && b.innerText.trim() === 'Start');" +
                "  if (startBtn) { startBtn.click(); return 'CLICKED_START'; }" +
                "  let igTab = btns.find(b => b.innerText && b.innerText.trim() === 'Instagram');" +
                "  if (igTab && !bodyText.includes('Follow on Instagram') && !bodyText.includes('Like on Instagram')) { igTab.click(); return 'CLICKED_TAB'; }" +
                "  return 'IDLE';" +
                "})();";

        prWebView.evaluateJavascript(js, value -> {
            if (!isRunning) return;
            String res = value != null ? value.replace("\"", "") : "IDLE";

            if (res.equals("NO_TASKS")) {
                sendLog("Standby: No active Instagram tasks. Waiting...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 3500);
            } else if (res.equals("RETRY") || res.equals("SKIPPED_FULL")) {
                sendLog("Task unavailable or full. Skipping to next...");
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
                sendLog("Opening Instagram target...");
                igWebView.loadUrl(igUrl);
                handler.postDelayed(this::runPrLoop, 2500);
            } else {
                stuckCounter++;
                if (stuckCounter >= 7) {
                    sendLog("Refreshing PR.SOCIAL workspace...");
                    prWebView.reload();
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
                sendLog("ERROR: Instagram session expired. Update cookies.");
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
        public void startAutomation(String prCookies, String igCookies, int target) {
            handler.post(() -> {
                targetTasks = target;
                completedTasks = 0;
                stuckCounter = 0;
                waitingForIg = false;
                isRunning = true;

                sendLog("Injecting session cookies into mobile WebView...");
                applyCookies(prCookies, "https://pr.social", ".pr.social");
                applyCookies(igCookies, "https://www.instagram.com", ".instagram.com");

                sendLog("Loading PR.SOCIAL task feed...");
                prWebView.loadUrl("https://pr.social/tasks");
                handler.postDelayed(MainActivity.this::runPrLoop, 4500);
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
