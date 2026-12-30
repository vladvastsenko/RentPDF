package fi.vladi.rentpdf

import fi.vladi.rentpdf.ui.appendLeaseClause
import org.junit.Assert.*
import org.junit.Test

class LeaseClauseTest {
    @Test fun onlyExplicitlyAgreedNonEmptyClausesAreAdded(){
        assertNull(appendLeaseClause("Existing","Pets"," "))
        assertNull(appendLeaseClause("Existing","","By agreement"))
        assertEquals("Existing\n\nPets: One cat by agreement",appendLeaseClause("Existing","Pets","One cat by agreement"))
        assertNull(appendLeaseClause("x".repeat(20000),"Pets","Agreed"))
    }
}
