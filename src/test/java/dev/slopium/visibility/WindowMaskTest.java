package dev.slopium.visibility;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class WindowMaskTest {
    @Test void seamsAndHoles() {
        int[] rows=new int[9];
        rows[4]=16;
        assertTrue(WindowMask.contains(rows,.1,.1,.8,.8));
        assertFalse(WindowMask.contains(rows,-.1,.1,.8,.8));
        assertFalse(WindowMask.contains(rows,.1,.1,1,.8));
        rows[4]|=8;
        assertTrue(WindowMask.contains(rows,-.1,.1,.8,.8));
        java.util.Arrays.fill(rows,511);
        assertTrue(WindowMask.contains(rows,-3.9,-3.9,4.9,4.9));
        rows[3]&=~16;
        assertFalse(WindowMask.contains(rows,-3.9,-3.9,4.9,4.9));
        assertFalse(WindowMask.contains(rows,0,0,5,1));
        assertFalse(WindowMask.contains(rows,Double.NaN,0,1,1));
    }
}
