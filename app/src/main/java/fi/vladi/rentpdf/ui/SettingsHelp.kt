package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import fi.vladi.rentpdf.R

/** Available for every plan; the published disclaimer is also included for offline reading. */
@Composable
internal fun SettingsHelp(l:Labels,openLink:(String)->Unit){
    val language=l.context.resources.configuration.locales[0].toLanguageTag()
    var showManual by rememberSaveable{mutableStateOf(false)}
    var showDisclaimer by rememberSaveable{mutableStateOf(false)}
    var failed by rememberSaveable{mutableStateOf(false)}
    fun open(url:String){
        failed=try{openLink(url);false}catch(_:Exception){true}
    }
    fun close(){showDisclaimer=false;failed=false}
    OutlinedButton(onClick={failed=false;showManual=true},modifier=Modifier.fillMaxWidth().testTag("open-manual")){
        Text(l.s(R.string.help_manual))
    }
    OutlinedButton(onClick={failed=false;showDisclaimer=true},modifier=Modifier.fillMaxWidth().testTag("open-disclaimer")){
        Text(l.s(R.string.help_disclaimer))
    }
    if(showManual)ManualDialog(l,language,failed,{open(HelpLinks.manual(language))},{showManual=false;failed=false})
    if(failed&&!showDisclaimer&&!showManual)Text(l.s(R.string.help_link_failed),color=MaterialTheme.colorScheme.error)
    if(showDisclaimer)AlertDialog(
        onDismissRequest={close()},
        title={Text(l.s(R.string.help_disclaimer_heading))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(l.s(R.string.help_disclaimer_body),modifier=Modifier.testTag("disclaimer-body"))
                if(failed)Text(l.s(R.string.help_link_failed),color=MaterialTheme.colorScheme.error)
            }
        },
        confirmButton={
            TextButton(onClick={close()},modifier=Modifier.testTag("close-disclaimer")){Text(l.s(R.string.back))}
        },
        dismissButton={
            TextButton(onClick={open(HelpLinks.disclaimer(language))},modifier=Modifier.testTag("open-disclaimer-site")){Text(l.s(R.string.help_open_site))}
        }
    )
}


@Composable
private fun ManualDialog(l:Labels,language:String,failed:Boolean,openSite:()->Unit,close:()->Unit) {
    val sections=remember(l.context,language){ManualContent.load(l.context,language)}
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
            Box(Modifier.fillMaxSize().safeDrawingPadding(),contentAlignment=Alignment.TopCenter){
                Column(Modifier.widthIn(max=760.dp).fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text(l.s(R.string.help_manual),style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                        TextButton(onClick=close,modifier=Modifier.testTag("close-manual")){Text(l.s(R.string.back))}
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).testTag("manual-body"),
                        verticalArrangement=Arrangement.spacedBy(12.dp)){
                        if(sections.isEmpty())Text(l.s(R.string.failed),color=MaterialTheme.colorScheme.error)
                        sections.forEach{section->
                            Text(section.title,style=MaterialTheme.typography.titleMedium,modifier=Modifier.testTag("manual-${section.id}"))
                            Text(section.body,style=MaterialTheme.typography.bodyMedium)
                            HorizontalDivider()
                        }
                    }
                    if(failed)Text(l.s(R.string.help_link_failed),color=MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick=openSite,modifier=Modifier.fillMaxWidth().testTag("open-manual-site")){Text(l.s(R.string.help_open_site))}
                }
            }
        }
    }
}
