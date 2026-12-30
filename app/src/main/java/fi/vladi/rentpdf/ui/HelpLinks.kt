package fi.vladi.rentpdf.ui

import java.util.Locale

/** Shared website address contract; no device-specific query or user data. */
internal object HelpLinks {
    fun manual(languageTag:String):String {
        val language=Locale.forLanguageTag(languageTag.replace('_','-')).language
            .let{if(it=="no")"nb" else it}
            .takeIf{it in supportedLanguages}?:"en"
        return "https://vladi.fi/rentpdf/manual/$language/"
    }
    fun disclaimer(languageTag:String):String=manual(languageTag)+"#usage-disclaimer"
}
