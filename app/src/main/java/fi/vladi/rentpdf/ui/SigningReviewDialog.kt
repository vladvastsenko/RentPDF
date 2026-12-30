package fi.vladi.rentpdf.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fi.vladi.rentpdf.R
import fi.vladi.rentpdf.data.*
import fi.vladi.rentpdf.exchange.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Read-only full-document review, independent of the creator's PDF settings.
 * It displays both original snapshots, not only the comparison summary.
 */
@Composable
internal fun SigningReviewDialog(
    l:Labels,s:PortableSession,participant:String,dismiss:()->Unit,
    openedAttachments:MutableList<Int>,
    openAttachment:suspend (JSONObject)->Unit,proceed:(ReviewStamp)->Unit
){
    val current=remember(s){s.current}
    val baseline=remember(s){s.baseline}
    val lease=remember(s){s.lease}
    val attachments=remember(s){s.document.getJSONArray("attachments").objects()}
    val receipt=remember(s,participant){runCatching{s.reviewStamp(participant)}.getOrNull()}
    var imagesOk by remember(s,participant){mutableStateOf<Boolean?>(null)}
    var attachmentBusy by remember(s){mutableStateOf(false)}
    var attachmentError by remember(s){mutableStateOf(false)}
    var attachmentsReviewed by remember(s){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    LaunchedEffect(s,participant){
        imagesOk=try{
            withContext(Dispatchers.IO){s.verifyReviewEvidence()}
            true
        }catch(e:CancellationException){throw e}catch(_:Exception){false}
    }
    Dialog(onDismissRequest=dismiss,properties=DialogProperties(usePlatformDefaultWidth=false,dismissOnClickOutside=false)){
        Surface(Modifier.fillMaxSize().testTag("signing-review"),color=MaterialTheme.colorScheme.background){
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(l.s(R.string.exchange_review_title),style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
                    TextButton(onClick=dismiss,modifier=Modifier.testTag("signing-review-cancel")){Text(l.s(R.string.cancel))}
                }
                Text(s.party(participant).let{it.text("name")+" · "+l.partyRole(it)},style=MaterialTheme.typography.titleMedium)
                Text(l.s(R.string.revision_number,s.revision),style=MaterialTheme.typography.bodyMedium)
                if(imagesOk==null)LinearProgressIndicator(Modifier.fillMaxWidth())
                if(imagesOk==false||receipt==null)Text(l.s(R.string.exchange_review_failed),color=MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("signing-review-content"),
                    verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=12.dp)){
                    item{
                        Text(l.s(R.string.exchange_disclaimer),style=MaterialTheme.typography.bodySmall)
                        Text(l.s(if(lease!=null)R.string.lease_neutral else R.string.neutral_note),style=MaterialTheme.typography.bodySmall)
                    }
                    s.leaseReference?.let{ref->item{
                        Text(l.s(R.string.lease_appendix)+" · "+l.kind(ref.kind),style=MaterialTheme.typography.titleLarge)
                        ReviewLine(l.s(R.string.lease_agreement),"ID: "+ref.agreementId)
                        ReviewLine(l.s(R.string.revision_number,ref.agreementRevision),ref.agreementSha256)
                    }}
                    item{Text(l.s(R.string.exchange_participants),style=MaterialTheme.typography.titleLarge)}
                    s.parties.forEach{p->
                        item{
                            val d=s.decision(p.id("id"))
                            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                                Text(p.text("name")+" · "+l.partyRole(p),style=MaterialTheme.typography.titleMedium)
                                Text(when(d?.text("decision")){"SIGN"->l.s(R.string.exchange_copy_signed)+" "+p.text("name");"REJECT"->l.s(R.string.exchange_rejected);else->l.s(R.string.exchange_waiting)})
                                d?.let{v->Text(v.text("at"));if(v.text("decision")=="SIGN"){
                                    Text(l.s(R.string.exchange_ack));PortableImage(l,s.file(v.text("path")),100)
                                }else Text(v.text("reason"))}
                            }}
                        }
                    }
                    if(lease!=null){
                        item{
                            InspectionReviewHeader(l,current.inspection,false)
                            Text(l.s(R.string.lease_agreement),style=MaterialTheme.typography.titleLarge)
                        }
                        l.leaseLines(lease).forEach{(field,value)->item{ReviewLine(field,value)}}
                    }else{
                        baseline?.let{snapshot(l,s,it,R.string.before)}
                        snapshot(l,s,current,if(baseline==null)R.string.exchange_content else R.string.after)
                    }
                    s.annotations.filterNot{it.has("photoId")}.forEach{a->
                        item{Text(l.s(R.string.mark_annotated));PortableImage(l,s.file(a.text("path")),220)}
                    }
                    if(attachments.isNotEmpty()){
                        item{Text(l.s(R.string.documents),style=MaterialTheme.typography.titleLarge)}
                        attachments.forEachIndexed{index,a->item{
                            val name=a.optString("name",a.text("path"))
                            OutlinedButton(enabled=!attachmentBusy,onClick={
                                attachmentBusy=true;attachmentError=false
                                scope.launch{
                                    try{openAttachment(a);if(index !in openedAttachments)openedAttachments.add(index)}
                                    catch(e:CancellationException){throw e}catch(_:Exception){attachmentError=true}
                                    finally{attachmentBusy=false}
                                }
                            },modifier=Modifier.fillMaxWidth()){Text(name)}
                        }}
                        item{
                            if(attachmentError)Text(l.s(R.string.failed),color=MaterialTheme.colorScheme.error)
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Checkbox(checked=attachmentsReviewed,enabled=openedAttachments.size==attachments.size,onCheckedChange={attachmentsReviewed=it},modifier=Modifier.testTag("signing-review-attachments"))
                                Text(l.s(R.string.exchange_review_attachments),modifier=Modifier.weight(1f))
                            }
                        }
                    }
                    item{
                        Button(enabled=imagesOk==true&&receipt!=null&&!attachmentBusy&&(attachments.isEmpty()||(openedAttachments.size==attachments.size&&attachmentsReviewed)),
                            onClick={receipt?.let(proceed)},modifier=Modifier.fillMaxWidth().testTag("signing-review-next")){
                            Text(l.s(R.string.next))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewLine(label:String,value:String){
    if(value.isNotBlank()){
        Text(label,style=MaterialTheme.typography.labelMedium)
        Text(value,style=MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun InspectionReviewHeader(l:Labels,i:Inspection,showKind:Boolean=true){
    Text(i.propertyName,style=MaterialTheme.typography.titleMedium)
    ReviewLine(l.s(R.string.address),i.address)
    ReviewLine(l.s(R.string.owner),i.owner)
    ReviewLine(l.s(R.string.tenant),i.tenant)
    if(showKind){
        ReviewLine(l.s(R.string.check_kind),l.kind(i.kind))
        ReviewLine(l.s(R.string.inspection_date),l.dateOnly(i.portableDate()))
    }
}

private fun LazyListScope.snapshot(l:Labels,s:PortableSession,d:InspectionDetails,heading:Int){
    item{
        HorizontalDivider()
        Text(l.s(heading),style=MaterialTheme.typography.titleLarge)
        InspectionReviewHeader(l,d.inspection)
    }
    d.rooms.forEach{r->
        item{Text(l.signedRoom(r.room.kind,r.room.name),style=MaterialTheme.typography.titleMedium)}
        r.items.forEach{entry->
            item{
                val i=entry.item
                Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(l.signedElement(i),style=MaterialTheme.typography.titleMedium)
                    ReviewLine(l.s(R.string.condition),l.condition(i.condition))
                    ReviewLine(l.s(R.string.comment),i.comment)
                    ReviewLine(l.s(R.string.damage_size),i.damageSize)
                    if(i.needsRepair)Text(l.s(R.string.repair_needed))
                    ReviewLine(l.s(R.string.repair_cost),i.repairCost)
                    ReviewLine(l.s(R.string.repair_due),l.dateOnly(i.repairDue))
                    ReviewLine(l.s(R.string.repair_status),i.repairStatus)
                    entry.photos.forEach{p->PortablePhoto(l,s,p,220)}
                }}
            }
        }
    }
    if(d.records.isNotEmpty())item{Text(l.s(R.string.handover),style=MaterialTheme.typography.titleLarge)}
    d.records.forEach{r->
        item{
            Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(l.recordKind(r.category)+" · "+r.label,style=MaterialTheme.typography.titleMedium)
                l.recordLines(r).forEach{(field,value)->ReviewLine(field,value)}
                d.photosFor(r.id).forEach{p->PortablePhoto(l,s,p,220)}
            }}
        }
    }
}
