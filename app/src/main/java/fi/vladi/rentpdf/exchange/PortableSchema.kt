package fi.vladi.rentpdf.exchange

import org.json.JSONArray
import org.json.JSONObject

/**
 * v3 uses a closed wire schema for content presented for signature.
 * Never silently discard a new clause, observation, participant field or decision
 * attribute from a later writer. Older v1/v2 archives retain their existing reader.
 * A new material field requires a new supported wire version, not a local database change.
 */
internal object PortableSchema {
    private enum class Kind { TEXT, NULLABLE_TEXT, OBJECT, NULLABLE_OBJECT, ARRAY, BOOL, INT }

    private fun keys(obj:JSONObject, required:Map<String,Kind>, optional:Map<String,Kind> = emptyMap()){
        val actual=obj.keys().asSequence().toSet()
        require(required.keys.all{it in actual}&&actual.all{it in required||it in optional}){"Unsupported or missing portable field"}
        (required+optional).forEach{(key,kind)->
            if(key !in actual)return@forEach
            val v=obj.get(key)
            require(when(kind){
                Kind.TEXT->v is String
                Kind.NULLABLE_TEXT->v is String||v===JSONObject.NULL
                Kind.OBJECT->v is JSONObject
                Kind.NULLABLE_OBJECT->v is JSONObject||v===JSONObject.NULL
                Kind.ARRAY->v is JSONArray
                Kind.BOOL->v is Boolean
                Kind.INT->v is Int
            }){"Invalid portable field type"}
        }
    }
    private fun text(vararg keys:String)=keys.associateWith{Kind.TEXT}
    private fun photo(p:JSONObject){
        keys(p,text("id","path","sha256","addedAt"),mapOf("captureMetadata" to Kind.NULLABLE_TEXT))
    }
    private fun photos(j:JSONObject){j.getJSONArray("photos").objects().forEach(::photo)}
    private fun inspection(j:JSONObject){
        keys(j,text("id","propertyId","kind","propertyName","address","owner","tenant","createdAt")+
            mapOf("rooms" to Kind.ARRAY,"records" to Kind.ARRAY),text("observedDate"))
        j.getJSONArray("rooms").objects().forEach{r->
            keys(r,text("id","sourceId","kind","name")+mapOf("items" to Kind.ARRAY))
            r.getJSONArray("items").objects().forEach{i->
                keys(i,text("id","logicalId","kind","name","condition","comment","damageSize","repairCost","repairDue","repairStatus")+
                    mapOf("needsRepair" to Kind.BOOL,"photos" to Kind.ARRAY))
                photos(i)
            }
        }
        j.getJSONArray("records").objects().forEach{r->
            keys(r,text("id","logicalId","category","label","identifier","issued","returned","reading","unit","quantity","condition","note"),
                text("recordDate")+mapOf("photos" to Kind.ARRAY,"inventory" to Kind.OBJECT))
            if(r.has("photos"))photos(r)
            r.optJSONObject("inventory")?.let{keys(it,text("inventoryKind","manufacturer","model","serialNumber","barcode","estimatedValue","valueCurrency"))}
        }
    }

    fun validate(s:PortableSession){
        keys(s.manifest,text("documentId","contentSha256","createdAt","title","lifecycle","documentType")+
            mapOf("formatVersion" to Kind.INT,"revision" to Kind.INT,"ready" to Kind.BOOL,"sent" to Kind.BOOL),
            text("recipientId"))
        keys(s.document,text("signingPolicy")+mapOf("inspection" to Kind.OBJECT,"baseline" to Kind.NULLABLE_OBJECT,
            "attachments" to Kind.ARRAY,"annotations" to Kind.ARRAY,"history" to Kind.ARRAY),
            if(s.manifest.getInt("formatVersion")==4)mapOf("leaseReference" to Kind.OBJECT) else mapOf("leaseAgreement" to Kind.OBJECT))
        if(s.manifest.getInt("formatVersion")==4)LeaseReference.decode(s.document.getJSONObject("leaseReference"))
        inspection(s.document.getJSONObject("inspection"))
        s.document.optJSONObject("baseline")?.let(::inspection)
        s.document.getJSONArray("attachments").objects().forEach{a->keys(a,text("path","sha256"),text("id","name","mimeType"))}
        s.document.getJSONArray("annotations").objects().forEach{a->
            if(a.has("photoId")){
                keys(a,text("path","sha256","photoId","sourceSha256")+mapOf("marks" to Kind.ARRAY))
                a.getJSONArray("marks").objects().forEach{m->keys(m,text("kind","color","text")+mapOf("points" to Kind.ARRAY))}
            }else keys(a,text("path","sha256"))
        }
        s.document.getJSONArray("history").objects().forEach{e->
            keys(e,text("id","at","action")+mapOf("parentSha256" to Kind.NULLABLE_TEXT),mapOf("targetId" to Kind.NULLABLE_TEXT))
        }
        s.document.optJSONObject("leaseAgreement")?.let(LeaseTerms::decode)
        keys(s.participants,mapOf("participants" to Kind.ARRAY))
        s.parties.forEach{p->keys(p,text("id","name","role","customRole"))}
        keys(s.decisions,mapOf("decisions" to Kind.ARRAY))
        s.signed.forEach{d->
            keys(d,text("id","participantId","documentId","contentSha256","decision","at","reason","deviceTag")+
                mapOf("revision" to Kind.INT,"acknowledged" to Kind.BOOL,"path" to Kind.NULLABLE_TEXT,"sha256" to Kind.NULLABLE_TEXT))
        }
    }
}
