package dev.slopium.visibility;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SsrdTypesTest {
    @Test void preservesSsrdSubstringSemantics() {
        for(String name : new String[]{"abstractcontraptionentity", "carriage", "propeller",
                "seatentity", "airship", "hull", "ownership"})
            assertTrue(SsrdTypes.matches("example."+name), name);
        assertFalse(SsrdTypes.matches("example.minecart"));
        assertFalse(SsrdTypes.matches("example.player"));
    }
}
