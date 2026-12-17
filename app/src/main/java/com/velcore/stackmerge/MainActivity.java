package com.velcore.stackmerge;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

public class MainActivity extends Activity {
    private WebView web;
    private FrameLayout topBox;
    private AdView topBanner;
    private RewardedAd rewarded;
    private ConsentInformation consent;
    private boolean started, loading, destroyed;
    private volatile boolean ready, privacyRequired;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(16, 20, 38));
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        topBox = new FrameLayout(this);
        root.addView(topBox, new LinearLayout.LayoutParams(-1, (int) (56 * getResources().getDisplayMetrics().density)));
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Ads");
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        web.loadUrl("file:///android_asset/index.html");

        consent = UserMessagingPlatform.getConsentInformation(this);
        consent.requestConsentInfoUpdate(this, new ConsentRequestParameters.Builder().build(),
            () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, error -> startAds()),
            error -> startAds());
        startAds();
    }

    private void startAds() {
        privacyRequired = consent.getPrivacyOptionsRequirementStatus()
            == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
        if (started || destroyed || !(BuildConfig.DEBUG || consent.canRequestAds())) return;
        started = true;
        MobileAds.initialize(this, status -> {});
        topBanner = makeBanner(topBox);
        loadRewarded();
    }

    private AdView makeBanner(FrameLayout box) {
        AdView v = new AdView(this);
        v.setAdUnitId(BuildConfig.BANNER_ID);
        v.setAdSize(AdSize.BANNER);
        box.addView(v, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        v.loadAd(new AdRequest.Builder().build());
        return v;
    }

    private void loadRewarded() {
        if (!started || loading || rewarded != null || destroyed) return;
        loading = true;
        RewardedAd.load(this, BuildConfig.REWARDED_ID, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override public void onAdLoaded(RewardedAd ad) { loading = false; rewarded = ad; ready = true; }
            @Override public void onAdFailedToLoad(LoadAdError e) {
                loading = false;
                web.postDelayed(MainActivity.this::loadRewarded, 30000);
            }
        });
    }

    private void showRewarded() {
        RewardedAd ad = rewarded;
        if (ad == null) return;
        rewarded = null;
        ready = false;
        final boolean[] earned = {false};
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() {
                if (earned[0]) web.evaluateJavascript("window.onReward()", null);
                loadRewarded();
            }
            @Override public void onAdFailedToShowFullScreenContent(AdError e) { loadRewarded(); }
        });
        ad.show(this, item -> earned[0] = true);
    }

    class Bridge {
        @JavascriptInterface public boolean ready() { return ready; }
        @JavascriptInterface public boolean privacyRequired() { return privacyRequired; }
        @JavascriptInterface public void showRewarded() { runOnUiThread(MainActivity.this::showRewarded); }
        @JavascriptInterface public void showPrivacy() {
            runOnUiThread(() -> UserMessagingPlatform.showPrivacyOptionsForm(MainActivity.this, e -> {}));
        }
    }

    @Override protected void onPause() {
        if (topBanner != null) topBanner.pause();
        web.onPause();
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        web.onResume();
        if (topBanner != null) topBanner.resume();
    }
    @Override protected void onDestroy() {
        destroyed = true;
        if (topBanner != null) topBanner.destroy();
        super.onDestroy();
    }
}
