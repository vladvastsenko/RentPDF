package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.rentpdf.R
import fi.vladi.rentpdf.data.Property
import fi.vladi.rentpdf.exchange.LeaseTerms

/** Shared labels for review, the editor, and the signed PDF. User-authored terms are not translated. */
fun Labels.leaseLines(t:LeaseTerms)=listOf(
    s(R.string.property_type) to t.propertyType,s(R.string.area) to t.area,
    (s(R.string.owner)+" · "+s(R.string.contact)) to t.ownerContact,
    (s(R.string.tenant)+" · "+s(R.string.contact)) to t.tenantContact,
    s(R.string.lease_start) to dateOnly(t.start),s(R.string.lease_end) to dateOnly(t.end),
    s(R.string.lease_rent) to t.rent.takeIf{it.isNotBlank()}?.let{"$it "+t.currency}.orEmpty(),
    s(R.string.deposit) to t.deposit.takeIf{it.isNotBlank()}?.let{"$it "+t.currency}.orEmpty(),
    s(R.string.lease_payment) to t.payment,s(R.string.lease_utilities) to t.utilities,
    s(R.string.lease_termination) to t.termination,s(R.string.lease_terms) to t.terms
).filter{it.second.isNotBlank()}

// Preserve even temporarily invalid form values after Activity recreation.
private val LeaseTermsSaver=listSaver<LeaseTerms,String>(
    save={listOf(it.propertyType,it.area,it.ownerContact,it.tenantContact,it.start,it.end,it.rent,it.currency,it.deposit,it.payment,it.utilities,it.termination,it.terms)},
    restore={LeaseTerms(it[0],it[1],it[2],it[3],it[4],it[5],it[6],it[7],it[8],it[9],it[10],it[11],it[12])}
)

@Composable
internal fun LeaseEditor(l:Labels,initial:LeaseTerms,close:()->Unit,saveAllowed:Boolean=true,busy:Boolean=false,summary:List<Pair<String,String>> = emptyList(),failed:Boolean=false,save:(LeaseTerms)->Unit){
    var t by rememberSaveable(stateSaver=LeaseTermsSaver){mutableStateOf(initial)}
    @Composable fun field(label:String,value:String,limit:Int=1000,tag:String="",change:(String)->Unit){
        OutlinedTextField(value,{change(it.take(limit).let{v->if(v.lastOrNull()?.isHighSurrogate()==true)v.dropLast(1)else v})},label={Text(label)},modifier=Modifier.fillMaxWidth().then(if(tag.isNotEmpty())Modifier.testTag(tag) else Modifier),minLines=if(limit>1000)3 else 1)
    }
    @Composable fun actions(){
        AdaptiveFormActions(
            secondary={modifier->OutlinedButton(enabled=!busy,onClick=close,modifier=modifier){Text(l.s(R.string.cancel))}},
            primary={modifier->Button(enabled=t.valid()&&saveAllowed&&!busy,onClick={save(t)},modifier=modifier.testTag("lease-save")){Text(l.s(R.string.save))}}
        )
    }
    Dialog(onDismissRequest={if(!busy)close()},properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnClickOutside=false)){
        Surface(Modifier.fillMaxSize()){
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),contentAlignment=androidx.compose.ui.Alignment.TopCenter){
              val compactHeight=maxHeight<360.dp
              Column(Modifier.widthIn(max=760.dp).fillMaxWidth().fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                if(!compactHeight)Text(l.s(R.string.lease_agreement),style=MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).testTag("lease-editor-content"),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    if(compactHeight)Text(l.s(R.string.lease_agreement),style=MaterialTheme.typography.headlineSmall)
                    if(!saveAllowed)Text(l.s(R.string.premium))
                    if(failed)Text(l.s(R.string.exchange_error),color=MaterialTheme.colorScheme.error)
                    summary.filter{it.second.isNotBlank()}.forEach{(field,value)->Text("$field: $value",style=MaterialTheme.typography.bodyMedium)}
                    Text(l.s(R.string.lease_neutral),style=MaterialTheme.typography.bodySmall)
                    field(l.s(R.string.property_type),t.propertyType){t=t.copy(propertyType=it)}
                    field(l.s(R.string.area),t.area){t=t.copy(area=it)}
                    field(l.s(R.string.owner)+" · "+l.s(R.string.contact),t.ownerContact){t=t.copy(ownerContact=it)}
                    field(l.s(R.string.tenant)+" · "+l.s(R.string.contact),t.tenantContact){t=t.copy(tenantContact=it)}
                    DateField(l,R.string.lease_start,t.start){t=t.copy(start=it)}
                    DateField(l,R.string.lease_end,t.end){t=t.copy(end=it)}
                    field(l.s(R.string.lease_rent),t.rent,25,"lease-rent"){t=t.copy(rent=it.replace(',','.'))}
                    field(l.s(R.string.currency),t.currency,3){t=t.copy(currency=it.uppercase(java.util.Locale.ROOT))}
                    field(l.s(R.string.deposit),t.deposit,25){t=t.copy(deposit=it.replace(',','.'))}
                    field(l.s(R.string.lease_payment),t.payment,20000){t=t.copy(payment=it)}
                    field(l.s(R.string.lease_utilities),t.utilities,20000){t=t.copy(utilities=it)}
                    field(l.s(R.string.lease_termination),t.termination,20000){t=t.copy(termination=it)}
                    field(l.s(R.string.lease_terms),t.terms,20000,"lease-terms"){t=t.copy(terms=it)}
                    if(!t.valid())Text(l.s(R.string.lease_invalid),color=MaterialTheme.colorScheme.error)
                    if(compactHeight)actions()
                }
                if(!compactHeight)actions()
              }
            }
        }
    }
}

@Composable
internal fun LeasePropertyPicker(l:Labels,properties:List<Property>,close:()->Unit,choose:(Property)->Unit){
    AlertDialog(onDismissRequest=close,title={Text(l.s(R.string.properties))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
            properties.forEach{p->OutlinedButton(enabled=p.address.isNotBlank(),onClick={choose(p)},modifier=Modifier.fillMaxWidth()){
                Column{Text(p.name);Text(p.address,style=MaterialTheme.typography.bodySmall)}
            }}
        }
    },confirmButton={},dismissButton={TextButton(onClick=close){Text(l.s(R.string.cancel))}})
}
