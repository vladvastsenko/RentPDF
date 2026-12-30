package fi.vladi.rentpdf.exchange

import fi.vladi.rentpdf.data.CheckKind
import fi.vladi.rentpdf.data.Inspection
import org.json.JSONObject

/** Immutable link to the exact rental agreement, included in the appendix content hash. */
data class LeaseReference(val agreementId:String,val agreementRevision:Int,val agreementSha256:String,val kind:String){
    init{
        require(isUuid(agreementId)&&agreementRevision in 1..999999)
        sha(agreementSha256)
        require(kind in setOf(CheckKind.MOVE_IN.name,CheckKind.MOVE_OUT.name))
    }
    fun json()=obj("agreementId" to agreementId,"agreementRevision" to agreementRevision,
        "agreementSha256" to agreementSha256,"kind" to kind)
    fun matches(id:String,revision:Int,hash:String)=agreementId==id&&agreementRevision==revision&&agreementSha256==hash
    internal fun matchesProperty(inspection:Inspection,parent:Inspection)=
        inspection.propertyId==parent.propertyId&&inspection.address==parent.address&&
            inspection.propertyName==parent.propertyName&&inspection.owner==parent.owner&&inspection.tenant==parent.tenant
    internal fun verifies(parent:PortableSession,child:PortableSession):Boolean=
        matches(parent.id,parent.revision,parent.hash)&&parent.lease!=null&&parent.allSigned&&
            parent.status!=DocumentStatus.ANNULLED&&matchesProperty(child.current.inspection,parent.current.inspection)&&
            Canonical.encode(child.participants).contentEquals(Canonical.encode(parent.participants))
    companion object{
        fun decode(j:JSONObject):LeaseReference{
            require(j.keys().asSequence().toSet()==setOf("agreementId","agreementRevision","agreementSha256","kind"))
            require(j.get("agreementId") is String&&j.get("agreementRevision") is Int&&j.get("agreementSha256") is String&&j.get("kind") is String)
            return LeaseReference(j.id("agreementId"),j.getInt("agreementRevision"),j.text("agreementSha256"),j.text("kind"))
        }
    }
}
