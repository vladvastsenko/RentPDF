package fi.vladi.rentpdf.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** A connected Wi-Fi access point or captive portal alone does not count as internet. */
internal class ConnectivityStatus(context:Context){
    private val manager=requireNotNull(context.applicationContext.getSystemService(ConnectivityManager::class.java))
    fun online():Boolean=runCatching{
        val caps=manager.getNetworkCapabilities(manager.activeNetwork)
        caps!=null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    val changes=callbackFlow<Boolean>{
        fun update(){trySend(online())}
        val callback=object:ConnectivityManager.NetworkCallback(){
            override fun onAvailable(network:Network)=update()
            override fun onLost(network:Network)=update()
            override fun onCapabilitiesChanged(network:Network,capabilities:NetworkCapabilities)=update()
            override fun onUnavailable()=update()
        }
        val registered=runCatching{manager.registerDefaultNetworkCallback(callback)}.isSuccess
        update()
        awaitClose{if(registered)runCatching{manager.unregisterNetworkCallback(callback)}}
    }.distinctUntilChanged()
}
