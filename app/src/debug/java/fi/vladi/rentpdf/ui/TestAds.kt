package fi.vladi.rentpdf.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import fi.vladi.rentpdf.R

// This entire source set is exclusive to the .dev variant. Never use live ad IDs here.
private const val DEMO_BANNER="ca-app-pub-3940256099942544/6300978111"
private const val ENABLED="enabled"
private fun Context.adsPreferences()=applicationContext.getSharedPreferences("debug_test_ads",Context.MODE_PRIVATE)
private tailrec fun Context.activity():Activity?=when(this){
    is Activity->this
    is ContextWrapper->baseContext.activity()
    else->null
}

@Composable
internal fun TestAdsSettings(l:Labels){
    val context=LocalContext.current
    val prefs=remember(context){context.adsPreferences()}
    var enabled by remember{mutableStateOf(prefs.getBoolean(ENABLED,false))}
    val activity=context.activity()
    val consent=remember(context){UserMessagingPlatform.getConsentInformation(context)}
    var privacyRequired by remember{mutableStateOf(consent.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED)}
    var failed by remember{mutableStateOf(false)}
    OutlinedCard(Modifier.fillMaxWidth()){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(l.s(R.string.test_ads_title),modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                Switch(checked=enabled,onCheckedChange={enabled=it;prefs.edit().putBoolean(ENABLED,it).apply()},modifier=Modifier.testTag("test-ads-switch"))
            }
            Text(l.s(R.string.test_ads_notice),style=MaterialTheme.typography.bodySmall)
            if(privacyRequired&&activity!=null)TextButton(onClick={
                UserMessagingPlatform.showPrivacyOptionsForm(activity){error->
                    failed=error!=null
                    privacyRequired=consent.privacyOptionsRequirementStatus==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                }
            }){Text(l.s(R.string.test_ads_privacy))}
            if(failed)Text(l.s(R.string.test_ads_unavailable),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        }
    }
}

/** Home-only demo banner. Offline and consent failures cannot block navigation or documents. */
@Composable
internal fun TestAdBanner(l:Labels){
    val context=LocalContext.current
    val enabled=remember(context){context.adsPreferences().getBoolean(ENABLED,false)}
    if(!enabled)return
    val activity=context.activity()?:return
    var ready by remember{mutableStateOf(false)}
    var unavailable by remember{mutableStateOf(false)}
    DisposableEffect(activity){
        var disposed=false
        var starting=false
        val consent=UserMessagingPlatform.getConsentInformation(activity)
        fun finishConsent(){
            if(disposed||starting)return
            if(!consent.canRequestAds()){unavailable=true;return}
            starting=true
            runCatching{
                MobileAds.initialize(activity){activity.runOnUiThread{if(!disposed)ready=true}}
            }.onFailure{if(!disposed)unavailable=true}
        }
        runCatching{
            consent.requestConsentInfoUpdate(activity,ConsentRequestParameters.Builder().build(),{
                if(!disposed)UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity){finishConsent()}
            },{finishConsent()})
        }.onFailure{unavailable=true}
        onDispose{disposed=true}
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding(),horizontalAlignment=Alignment.CenterHorizontally){
        if(unavailable)Text(l.s(R.string.test_ads_unavailable),Modifier.padding(4.dp),style=MaterialTheme.typography.bodySmall)
        if(ready)DemoBanner(l,activity)
    }
}

@Composable
private fun DemoBanner(l:Labels,activity:Activity){
    BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
        // A fixed-size demo unit fits phones, tablets and most folded layouts.
        if(maxWidth<320.dp)return@BoxWithConstraints
        var loaded by remember{mutableStateOf(false)}
        var failed by remember{mutableStateOf(false)}
        val owner=LocalLifecycleOwner.current
        val ad=remember(activity){
            AdView(activity).apply{
                adUnitId=DEMO_BANNER
                setAdSize(AdSize.BANNER)
                adListener=object:AdListener(){
                    override fun onAdLoaded(){loaded=true;failed=false}
                    override fun onAdFailedToLoad(error:LoadAdError){loaded=false;failed=true}
                }
            }
        }
        DisposableEffect(ad,owner){
            val observer=LifecycleEventObserver{_,event->
                when(event){Lifecycle.Event.ON_RESUME->ad.resume();Lifecycle.Event.ON_PAUSE->ad.pause();else->Unit}
            }
            owner.lifecycle.addObserver(observer)
            runCatching{ad.loadAd(AdRequest.Builder().addNetworkExtrasBundle(AdMobAdapter::class.java,Bundle().apply{putString("npa","1")}).build())}
                .onFailure{failed=true}
            onDispose{owner.lifecycle.removeObserver(observer);ad.adListener=object:AdListener(){};ad.destroy()}
        }
        // Keep the view attached while it loads, so the SDK can render and report failures.
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            if(loaded)Text(l.s(R.string.test_ads_title),style=MaterialTheme.typography.labelSmall)
            if(failed)Text(l.s(R.string.test_ads_unavailable),Modifier.padding(4.dp),style=MaterialTheme.typography.bodySmall)
            AndroidView(factory={ad},modifier=Modifier.size(320.dp,if(failed)0.dp else 50.dp).testTag("test-ad-banner"))
        }
    }
}
