package fi.vladi.rentpdf

import fi.vladi.rentpdf.ui.HelpLinks
import fi.vladi.rentpdf.ui.supportedLanguages
import org.junit.Assert.*
import org.junit.Test

class HelpLinksTest {
    @Test fun allSupportedInterfaceLanguagesHaveAWebsiteManualAndDisclaimer(){
        assertEquals(25,supportedLanguages.size)
        supportedLanguages.forEach{language->
            val manual="https://vladi.fi/rentpdf/manual/$language/"
            assertEquals(manual,HelpLinks.manual(language))
            assertEquals(manual+"#usage-disclaimer",HelpLinks.disclaimer(language))
        }
    }

    @Test fun regionalTagsAndUnknownLocalesAreNormalizedWithoutArbitraryURLs(){
        assertEquals("https://vladi.fi/rentpdf/manual/ru/",HelpLinks.manual("ru-RU"))
        assertEquals("https://vladi.fi/rentpdf/manual/nb/",HelpLinks.manual("no_NO"))
        assertEquals("https://vladi.fi/rentpdf/manual/es/",HelpLinks.manual("es-ES"))
        listOf("zh-CN","system","", "../", "https://example.com").forEach{
            assertEquals("https://vladi.fi/rentpdf/manual/en/",HelpLinks.manual(it))
        }
    }
}
