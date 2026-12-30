package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.rentpdf.R

/** Keep any in-progress form in composition when the network drops. A new offline
 * Free session does not start the working screens or consume an incoming file. */
@Composable
internal fun FreeOnlineGate(l:Labels,blocked:Boolean,exitFreePreview:(()->Unit)?=null,content:@Composable ()->Unit){
    var entered by rememberSaveable{mutableStateOf(!blocked)}
    if(!blocked){SideEffect{entered=true}}
    if(entered||!blocked)content()
    if(blocked){
        val browser=LocalUriHandler.current
        Dialog(onDismissRequest={},properties=DialogProperties(
            dismissOnBackPress=false,dismissOnClickOutside=false,usePlatformDefaultWidth=false
        )){
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
                Box(Modifier.fillMaxSize().safeDrawingPadding(),contentAlignment=Alignment.Center){
                    Column(Modifier.widthIn(max=480.dp).fillMaxWidth().padding(24.dp).verticalScroll(rememberScrollState()).testTag("free-offline-gate"),
                        verticalArrangement=Arrangement.spacedBy(16.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Text(l.s(R.string.plan_online),style=MaterialTheme.typography.headlineSmall)
                        Text(l.s(R.string.free_offline_message),style=MaterialTheme.typography.bodyMedium)
                        // The help/disclaimer remain local even when work is unavailable.
                        SettingsHelp(l,browser::openUri)
                        if(exitFreePreview!=null)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text(l.s(R.string.dev_preview_free),modifier=Modifier.weight(1f))
                            Switch(checked=true,onCheckedChange={if(!it)exitFreePreview()},modifier=Modifier.testTag("exit-free-preview"))
                        }
                    }
                }
            }
        }
    }
}
