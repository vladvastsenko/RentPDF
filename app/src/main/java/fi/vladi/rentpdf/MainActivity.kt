package fi.vladi.rentpdf

import android.os.Bundle
import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.widget.Toast
import androidx.core.content.ContextCompat
import fi.vladi.rentpdf.security.AppLock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import fi.vladi.rentpdf.billing.PlayPremiumController
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.ui.*
import fi.vladi.rentpdf.media.PhotoStore
import fi.vladi.rentpdf.calendar.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity:AppCompatActivity(){
    companion object{private val cacheCleanupStarted=java.util.concurrent.atomic.AtomicBoolean(false)}
    private lateinit var appLock:AppLock
    private lateinit var premium:PlayPremiumController
    private val offReceiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(intent.action==Intent.ACTION_SCREEN_OFF)appLock.screenOff()}}
    override fun onStart(){super.onStart();appLock.onStart()}
    override fun onResume(){super.onResume();premium.refresh()}
    override fun onStop(){appLock.onStop();super.onStop()}
    override fun onDestroy(){unregisterReceiver(offReceiver);appLock.cancelAuthentication();premium.close();super.onDestroy()}
    private val incoming=IncomingExchangeQueue()
    private var incomingError by mutableStateOf(false)
    private fun receive(intent:Intent?){
        if(!incoming.receive(intent))incomingError=true
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);receive(intent)}
    override fun onSaveInstanceState(outState:Bundle){
        outState.putStringArrayList("pending_exchange_uris",incoming.save())
        super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null)receive(intent) else{
            val saved=savedInstanceState.getStringArrayList("pending_exchange_uris")
                ?:listOfNotNull(savedInstanceState.getString("pending_exchange_uri"))
            if(!incoming.restore(saved))incomingError=true
        }
        appLock=AppLock(this)
        premium=PlayPremiumController(applicationContext)
        ContextCompat.registerReceiver(this,offReceiver,IntentFilter(Intent.ACTION_SCREEN_OFF),ContextCompat.RECEIVER_NOT_EXPORTED)
        enableEdgeToEdge()
        val repo=Repository(RentDatabase.get(this))
        val settingsRepo=SettingsRepository(applicationContext)
        val store=PhotoStore(applicationContext)
        val connectivity=ConnectivityStatus(applicationContext)
        setContent{
            val actualPremiumState by premium.state.collectAsStateWithLifecycle()
            var previewFree by rememberSaveable{mutableStateOf(false)}
            val premiumState=if(BuildConfig.DEVELOPER_PREMIUM&&previewFree)
                actualPremiumState.copy(entitlement=Entitlement(Plan.FREE)) else actualPremiumState
            val online by connectivity.changes.collectAsStateWithLifecycle(initialValue=connectivity.online())
            LaunchedEffect(online){if(online)premium.refresh()}
            LaunchedEffect(Unit){
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
                    var ticks=0
                    while(true){
                        delay(60_000L);premium.tick()
                        if(++ticks%30==0)premium.refresh()
                    }
                }
            }
            LaunchedEffect(Unit){
                withContext(Dispatchers.IO){
                    // Stale plaintext work directories from an interrupted backup are private and removed.
                    cacheDir.listFiles().orEmpty().filter{it.isDirectory&&it.name.startsWith("rentbackup-")&&System.currentTimeMillis()-it.lastModified()>24L*60*60*1000}.forEach{it.deleteRecursively()}
                    // Expired encrypted staging files and shared copies are temporary.
                    java.io.File(cacheDir,"backup-pending").listFiles().orEmpty().filter{it.isFile&&System.currentTimeMillis()-it.lastModified()>24L*60*60*1000}.forEach{it.delete()}
                    java.io.File(cacheDir,"backup-share").listFiles().orEmpty().filter{it.isDirectory&&System.currentTimeMillis()-it.lastModified()>24L*60*60*1000}.forEach{it.deleteRecursively()}
                    if(cacheCleanupStarted.compareAndSet(false,true)){
                        val cutoff=System.currentTimeMillis()-24L*60*60*1000
                        listOf("exchange-stage","exchange-out","camera-captures").forEach{name->
                            java.io.File(cacheDir,name).listFiles().orEmpty().filter{it.lastModified()<cutoff}.forEach{it.deleteRecursively()}
                        }
                    }
                    repo.dao.unhashedPhotos().forEach{photo->
                    runCatching{val file=store.file(photo.original);repo.dao.fillPhotoMetadata(photo.id,store.hash(file),store.captureDate(file))}
                }}
            }
            val settings by settingsRepo.values.collectAsStateWithLifecycle(initialValue=Settings())
            LaunchedEffect(settings.remindersEnabled){Reminders.schedule(applicationContext,settings.remindersEnabled)}
            val dark=when(settings.theme){"dark"->true;"light"->false;else->isSystemInDarkTheme()}
            val colors=remember(dark){rentPdfColors(dark)}
            SideEffect{
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply{
                    isAppearanceLightStatusBars=!dark
                    isAppearanceLightNavigationBars=!dark
                }
            }
            val labels=remember(settings.language){Labels(localizedContext(this,settings.language))}
            LaunchedEffect(incomingError,appLock.locked){
                if(incomingError&&!appLock.locked){
                    Toast.makeText(this@MainActivity,labels.s(R.string.exchange_error),Toast.LENGTH_LONG).show()
                    incomingError=false
                }
            }
            MaterialTheme(colorScheme=colors){
                val showRegularWelcome=remember{!appLock.locked}
                ProtectionGate(appLock.locked,labels,appLock.authenticating,appLock.available(),{done->appLock.unlock(labels,done)},welcomeName=settings.name){
                    FreeOnlineGate(labels,!premiumState.entitlement.canWork(online),
                        exitFreePreview=if(BuildConfig.DEVELOPER_PREMIUM&&previewFree){{previewFree=false}}else null){
                        RentApp(repo,settingsRepo,settings,labels,store,if(appLock.locked)null else incoming.first,
                            entitlement=premiumState.entitlement,appLock=appLock,showInitialWelcome=showRegularWelcome,
                            premiumState=premiumState,onRestorePremium=premium::restore,
                            onBuyPremium={premium.buy(this@MainActivity,it)},onManagePremium={premium.manage(this@MainActivity)},
                            online=online,previewFree=previewFree,
                            changeFreePreview=if(BuildConfig.DEVELOPER_PREMIUM){{value:Boolean->previewFree=value}}else null,
                            consumed=incoming::consume)
                    }
                }
            }
        }
    }
}
