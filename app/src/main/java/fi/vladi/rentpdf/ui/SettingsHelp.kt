package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import fi.vladi.rentpdf.R

/** Available for every plan; the published disclaimer is also included for offline reading. */
@Composable
internal fun SettingsHelp(l:Labels,openLink:(String)->Unit){
    val language=l.context.resources.configuration.locales[0].toLanguageTag()
    var showDisclaimer by rememberSaveable{mutableStateOf(false)}
    var failed by rememberSaveable{mutableStateOf(false)}
    fun open(url:String){
        failed=try{openLink(url);false}catch(_:Exception){true}
    }
    fun close(){showDisclaimer=false;failed=false}
    OutlinedButton(onClick={open(HelpLinks.manual(language))},modifier=Modifier.fillMaxWidth().testTag("open-manual")){
        Text(l.s(R.string.help_manual))
    }
    OutlinedButton(onClick={failed=false;showDisclaimer=true},modifier=Modifier.fillMaxWidth().testTag("open-disclaimer")){
        Text(l.s(R.string.help_disclaimer))
    }
    if(failed&&!showDisclaimer)Text(l.s(R.string.help_link_failed),color=MaterialTheme.colorScheme.error)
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
