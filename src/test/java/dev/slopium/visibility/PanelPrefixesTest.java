package dev.slopium.visibility;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PanelPrefixesTest {
    @Test void colourAndDepthChangesPreserveDrawOrder() {
        var runs = new PanelPrefixes();
        runs.begin(5);
        assertEquals(0, runs.covered(5, 0, 3, 5, 1));
        assertEquals(5, runs.covered(5, 0, 3, 8, 1));
        assertEquals(0, runs.covered(5, 0, 3, 3, 1L << 32 | 1));
        assertEquals(3, runs.covered(5, 0, 3, 5, 1L << 32 | 1));
        assertEquals(0, runs.covered(5, 0, 3, 3, 1));
        assertEquals(0, runs.covered(5, 0, 3, 5, 2));
    }

    @Test void shorterAndLongerLinksSubmitOnlyOneCopyOfEachStraightSegment() {
        var runs = new PanelPrefixes();
        runs.begin(5);
        var submitted = new boolean[16];
        for (int length : new int[]{8, 2, 14, 12, 4, 16, 6, 8}) {
            int from = runs.covered(5, 0, 3, length, 1L);
            for (int i = from; i < length; i++) {
                assertFalse(submitted[i]);
                submitted[i] = true;
            }
        }
        for (boolean drawn : submitted) assertTrue(drawn);
    }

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
