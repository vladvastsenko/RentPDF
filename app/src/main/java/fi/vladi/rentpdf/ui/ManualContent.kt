package fi.vladi.rentpdf.ui

import android.content.Context
import org.json.JSONArray
import java.util.Locale

/** Static, platform-neutral content; no WebView, external resources or network. */
internal data class ManualSection(val id:String,val title:String,val body:String)

internal object ManualContent {
    fun language(tag:String):String=Locale.forLanguageTag(tag.replace('_','-')).language
        .let{if(it=="no")"nb" else it}.takeIf{it in supportedLanguages}?:"en"

    fun load(context:Context,languageTag:String):List<ManualSection> {
        fun read(code:String):List<ManualSection> {
            val array=JSONArray(context.assets.open("manual/$code.json").bufferedReader(Charsets.UTF_8).use{it.readText()})
            return List(array.length()){i->
                val section=array.getJSONObject(i)
                ManualSection(section.getString("id"),section.getString("title"),section.getString("body"))
            }.also{require(it.map(ManualSection::id)==listOf("usage-disclaimer")+(1..10).map{"step-$it"})}
        }
        val code=language(languageTag)
        return runCatching{read(code)}.getOrElse{if(code=="en")emptyList() else runCatching{read("en")}.getOrDefault(emptyList())}
    }
}
