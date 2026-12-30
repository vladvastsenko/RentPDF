package fi.vladi.rentpdf.ui

import androidx.compose.runtime.saveable.listSaver
import fi.vladi.rentpdf.data.Property
import fi.vladi.rentpdf.data.RoomSpec

// Save only form metadata, not media or database contents. Keep the original UUID on recreation.
private fun Property.fields()=listOf(id,name,address,type,area,owner,tenant,contact,leaseStart,leaseEnd,deposit,currency)
private fun property(fields:List<String>)=Property(fields[0],fields[1],fields[2],fields[3],fields[4],fields[5],fields[6],fields[7],fields[8],fields[9],fields[10],fields[11])

internal val PropertySaver=listSaver<Property,String>(
    save={it.fields()},restore={property(it)}
)
internal val NullablePropertySaver=listSaver<Property?,String>(
    save={it?.fields().orEmpty()},restore={if(it.isEmpty())null else property(it)}
)
internal val NullableRoomSpecSaver=listSaver<RoomSpec?,String>(
    save={it?.let{r->listOf(r.id,r.propertyId,r.kind,r.name)}.orEmpty()},
    restore={if(it.isEmpty())null else RoomSpec(it[0],it[1],it[2],it[3])}
)
