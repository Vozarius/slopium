package dev.slopium.visibility;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PanelPrefixesTest {
    @Test void overlapsOnlyMergeWithinOneBoardSlotDirectionAndPass() {
        var runs = new PanelPrefixes();
        runs.begin(5);
        assertEquals(0, runs.covered(5, 0, 3, 5));
        assertEquals(3, runs.covered(5, 0, 3, 3));
        assertEquals(5, runs.covered(5, 0, 3, 8));
        assertEquals(8, runs.covered(5, 0, 3, 8));
        assertEquals(0, runs.covered(5, 1, 3, 8));
        assertEquals(0, runs.covered(5, 0, 2, 8));
        assertEquals(0, runs.covered(6, 0, 3, 8));
        runs.end();
        assertEquals(0, runs.covered(5, 0, 3, 8));
        runs.begin(5);
        assertEquals(0, runs.covered(5, 0, 3, 8));
    }
}
