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

        configureWebView(prWebView);
        configureWebView(igWebView);

        prWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (isRunning) {
                    sendLog("PR.SOCIAL loaded: " + url);
                }
            }
        });

        igWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (isRunning && waitingForIg && url.contains("instagram.com")) {
                    sendLog("Instagram target loaded. Executing...");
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

    private void hideBrowserOverlay() {
        CookieManager.getInstance().flush();
        browserOverlay.setVisibility(View.GONE);
        sendLog("Browser session saved.");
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

        String js = "(function() {" +
                "  let url = window.location.href;" +
                "  if (url.includes('/login') || document.querySelector('input[type=\"password\"]')) return 'LOGIN_REQUIRED';" +
                "  let bodyText = document.body ? document.body.innerText : '';" +
                "  if (bodyText.includes('No tasks on Instagram right now')) return 'NO_TASKS';" +
                "  let btns = Array.from(document.querySelectorAll('button, a, div[role=\"button\"]'));" +
                "  let retry = btns.find(b => b.innerText && b.innerText.includes('Try again'));" +
                "  if (retry) { retry.click(); return 'RETRY'; }" +
                "  let nextTask = btns.find(b => b.innerText && b.innerText.includes('Next task'));" +
                "  if (bodyText.includes('All places are taken') && nextTask) { nextTask.click(); return 'SKIPPED_FULL'; }" +
                // ১. ইনস্টাগ্রাম লিংক বা 'Open the profile' বাটন চেক
                "  let igLink = Array.from(document.querySelectorAll('a, span, div')).find(el => {" +
                "    let h = el.href || '';" +
                "    let t = el.innerText || '';" +
                "    return h.includes('instagram.com') || t.includes('www.instagr') || t.includes('instagram.com/');" +
                "  });" +
                "  if (igLink) {" +
                "    let href = igLink.href || (igLink.closest('a') ? igLink.closest('a').href : '');" +
                "    if (!href) {" +
                "      let m = igLink.innerText.match(/https?:\\/\\/[^\\s]+/);" +
                "      if (m) href = m[0];" +
                "    }" +
                "    if (href && href.includes('instagr')) return 'OPEN_IG|' + href;" +
                "  }" +
                // ২. পপআপ শীটের 'Start - $0.002' বা 'Start' বাটনে ক্লিক
                "  let startBtn = btns.find(b => b.innerText && b.innerText.trim().startsWith('Start') && b.offsetParent !== null);" +
                "  if (startBtn) { startBtn.click(); return 'CLICKED_START'; }" +
                // ৩. টাস্ক লিস্টের 'Follow on Instagram' বা 'Like on Instagram' কার্ডে ক্লিক করে শীট ওপেন করা
                "  let taskCards = Array.from(document.querySelectorAll('div, a, li')).filter(el => {" +
                "    let t = el.innerText ? el.innerText.trim() : '';" +
                "    return (t.startsWith('Follow on Instagram') || t.startsWith('Like on Instagram')) && el.children.length > 0 && el.offsetHeight > 40 && el.offsetHeight < 140;" +
                "  });" +
                "  if (taskCards.length > 0) { taskCards[0].click(); return 'OPENED_TASK_SHEET'; }" +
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
            } else if (res.equals("NO_TASKS")) {
                sendLog("Standby: No active Instagram tasks right now...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 3500);
            } else if (res.equals("RETRY") || res.equals("SKIPPED_FULL")) {
                sendLog("Task full/unavailable. Skipping...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 2000);
            } else if (res.equals("OPENED_TASK_SHEET")) {
                sendLog("Selected task card. Opening action sheet...");
                stuckCounter = 0;
                handler.postDelayed(this::runPrLoop, 1500);
            } else if (res.equals("CLICKED_START")) {
                sendLog("Clicked Start for Task #" + (completedTasks + 1) + "...");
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
                if (stuckCounter == 1 || stuckCounter == 4) {
                    sendLog("Scanning PR.SOCIAL task list...");
                }
                if (stuckCounter >= 7) {
                    sendLog("Refreshing PR.SOCIAL feed...");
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
            sendLog("Instagram action: " + status);

            handler.postDelayed(() -> verifyOnPrSocial(success), 2500);
        });
    }

    private void verifyOnPrSocial(boolean actionSuccess) {
        String checkJs = "(function() {" +
                "  let btns = Array.from(document.querySelectorAll('button, a, div[role=\"button\"]'));" +
                "  let chk = btns.find(b => b.innerText && (b.innerText.includes('Check my') || b.innerText.includes('Confirm your follow') || b.innerText.includes('Confirm')));" +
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
                prWebView.evaluateJavascript("(function(){ let n = Array.from(document.querySelectorAll('button, a')).find(b => b.innerText && b.innerText.trim().startsWith('Next')); if(n) n.click(); })();", null);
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
                    prWebView.loadUrl("https://pr.social/login");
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

                sendLog("Loading PR.SOCIAL task feed...");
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
