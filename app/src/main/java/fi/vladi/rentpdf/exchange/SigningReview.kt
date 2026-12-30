package fi.vladi.rentpdf.exchange

import fi.vladi.rentpdf.media.MarkRenderer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * A local review receipt, never included in the portable file. Consent must
 * refer to the exact content and other decisions actually shown to the user.
 */
internal data class ReviewStamp(
    val documentId:String,
    val formatVersion:Int,
    val revision:Int,
    val contentHash:String,
    val decisionHash:String,
    val recipient:String?,
    val participantId:String
)

internal fun PortableSession.reviewStamp(participant:String):ReviewStamp{
    check(canDecide(participant))
    check(hash==contentHash()){"Document changed before review"}
    return ReviewStamp(id,manifest.getInt("formatVersion"),revision,hash,
        Canonical.hash(Canonical.encode(decisions)),recipient,participant)
}

internal class ReviewChanged:IllegalStateException("The reviewed document or its decisions changed")

internal fun PortableSession.requireReview(expected:ReviewStamp){
    val actual=try{reviewStamp(expected.participantId)}catch(_:Exception){throw ReviewChanged()}
    if(actual!=expected)throw ReviewChanged()
}

/** Check that every visible evidence image can actually be decoded on this device.
 * Header-only bounds validation during archive import does not guarantee display.
 * Do not change the original evidence; bound memory and dispose each bitmap.
 */
internal suspend fun PortableSession.verifyReviewEvidence(){
    val originals=listOfNotNull(current,baseline).flatMap{it.allPhotos()}.map{it.original}
    val annotationPaths=annotations.map{it.text("path")}
    val signaturePaths=signed.mapNotNull{it.nullString("path")}
    for(path in (originals+annotationPaths+signaturePaths).distinct()){
        currentCoroutineContext().ensureActive()
        val bitmap=MarkRenderer.oriented(file(path),1200)
        bitmap.recycle()
    }
}
