package com.spywell.ads

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

object Ads {
    /** Google's public sample IDs. Safe to click; they never earn money. */
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"

    /** True once consent has been handled and the SDK has been started. */
    val ready = mutableStateOf(false)

    /** True while a banner is on screen. */
    val bannerVisible = mutableStateOf(false)

    private var started = false

    private const val PREFS = "spywell_ads"
    private const val KEY_FREE_UNTIL = "adFreeUntil"

    /** Bumps whenever ad-free time changes so banners re-check. */
    val adFreeTick = mutableStateOf(0)

    fun isAdFree(ctx: Context): Boolean {
        adFreeTick.value // read, so composables refresh
        return System.currentTimeMillis() < ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_FREE_UNTIL, 0L)
    }

    fun adFreeUntil(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_FREE_UNTIL, 0L)

    /** Adds [ms] of banner-free time (stacks on what is left). */
    fun grantAdFree(ctx: Context, ms: Long) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val base = maxOf(System.currentTimeMillis(), sp.getLong(KEY_FREE_UNTIL, 0L))
        sp.edit().putLong(KEY_FREE_UNTIL, base + ms).apply()
        adFreeTick.value++
    }

    private var rewarded: RewardedAd? = null
    private var loading = false

    /** Starts loading a rewarded video so it is ready when the user asks. */
    fun preloadRewarded(ctx: Context, unitId: String) {
        if (rewarded != null || loading || !ready.value) return
        loading = true
        RewardedAd.load(ctx.applicationContext, unitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                rewarded = ad
                loading = false
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                rewarded = null
                loading = false
            }
        })
    }

    /** Shows the rewarded video; [onReward] runs only if the user watched it to the end. */
    fun showRewarded(activity: Activity, unitId: String, onReward: () -> Unit) {
        val ad = rewarded
        if (ad == null) {
            Toast.makeText(activity, "Video abhi ready nahi hai, thodi der baad try karo", Toast.LENGTH_SHORT).show()
            preloadRewarded(activity, unitId)
            return
        }
        rewarded = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadRewarded(activity, unitId)
            }
        }
        ad.show(activity) { onReward() }
    }

    /** Call once from the main Activity's onCreate. */
    fun init(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                // Shows the consent form only where the law needs one (e.g. Europe).
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    if (info.canRequestAds()) start(activity)
                }
            },
            {
                // Couldn't reach the consent service: only go on if consent was already given before.
                if (info.canRequestAds()) start(activity)
            },
        )
        // Consent given in an earlier run: don't make the user wait for the network.
        if (info.canRequestAds()) start(activity)
    }

    private fun start(ctx: Context) {
        if (started) return
        started = true
        MobileAds.initialize(ctx.applicationContext) { }
        ready.value = true
    }
}

/** Adaptive banner. Takes no space until an ad has loaded, and none at all if loading fails. */
@Composable
fun AdBanner(unitId: String, modifier: Modifier = Modifier) {
    if (!Ads.ready.value) return
    if (Ads.isAdFree(LocalContext.current)) return
    val widthDp = LocalConfiguration.current.screenWidthDp
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx ->
            AdView(ctx).apply {
                visibility = View.GONE
                setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, widthDp))
                adUnitId = unitId
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        visibility = View.VISIBLE
                        Ads.bannerVisible.value = true
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        visibility = View.GONE
                        Ads.bannerVisible.value = false
                    }
                }
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = {
            it.destroy()
            Ads.bannerVisible.value = false
        },
    )
}

/**
 * Puts [content] above a banner. The banner sits at the very bottom, under the nav bar inset,
 * and the content is told that inset is already used so it does not pad twice.
 */
@Composable
fun WithBanner(unitId: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth().then(
                if (Ads.bannerVisible.value) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier
            )
        ) { content() }
        AdBanner(unitId, Modifier.navigationBarsPadding())
    }
}
