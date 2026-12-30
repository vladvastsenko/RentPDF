package fi.vladi.rentpdf

import fi.vladi.rentpdf.data.DateOnly
import fi.vladi.rentpdf.data.Inspection
import fi.vladi.rentpdf.data.portableDate
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import java.util.TimeZone

class DateOnlyTest{
    @Test fun calendarDatesDoNotShiftAcrossTimeZones(){
        val date=LocalDate.of(2028,2,29)
        val old=TimeZone.getDefault()
        try{
            for(zone in listOf("Pacific/Kiritimati","America/Los_Angeles","Europe/Helsinki")){
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                assertEquals("2028-02-29",DateOnly.fromPickerMillis(DateOnly.toPickerMillis(date)))
            }
        }finally{TimeZone.setDefault(old)}
    }
    @Test fun oldPortableInspectionDateIsStableAcrossTimeZones(){
        val value=Inspection(propertyId="property",kind="MOVE_IN",propertyName="Test",address="",owner="",tenant="",
            createdAt=Instant.parse("2028-02-29T23:45:00Z").toEpochMilli())
        val old=TimeZone.getDefault()
        try{
            for(zone in listOf("Pacific/Kiritimati","America/Los_Angeles","Europe/Helsinki")){
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                assertEquals("2028-02-29",value.portableDate())
                assertEquals("2028-03-01",value.copy(observedDate="2028-03-01").portableDate())
            }
        }finally{TimeZone.setDefault(old)}
    }
    @Test fun localizedDatesAndLegacyValuesArePreserved(){
        assertTrue(DateOnly.valid("2028-02-29"))
        assertFalse(DateOnly.valid("2027-02-29"))
        assertFalse(DateOnly.valid("29.2.2028"))
        assertEquals(LocalDate.of(2028,2,29),DateOnly.legacy("29.2.2028"))
        assertEquals("unknown",DateOnly.display("unknown",Locale.US))
        assertEquals("01/02/2028",DateOnly.display("01/02/2028",Locale.US))
        assertNotEquals(DateOnly.display("2028-02-29",Locale.US),DateOnly.display("2028-02-29",Locale.GERMANY))
    }
}
