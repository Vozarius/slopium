package dev.slopium.visibility;

import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CameraCellsTest {
    @Test void negativeCoordinatesAndLifetime() {
        var index = new CameraCells();
        var cell = index.join(-1, -8, 7);
        assertSame(cell, index.join(-8, -1, 0));
        assertNotSame(cell, index.join(0, -8, 7));
        assertNotSame(cell, index.join(-9, -8, 7));
        index.leave(cell);
        assertEquals(1,cell.members);
        index.leave(cell);
        assertNotSame(cell,index.join(-1,-8,7));
        var after = index.join(3,3,3);
        index.clear();
        assertNotSame(after,index.join(3,3,3));
    }

    @Test void onlyContainedBoundsCanReuseAnOffscreenResult() {
        var index = new CameraCells();
        var cell = index.join(0,0,0);
        var small = new AABB(-.25,-.25,-.25,1.25,1.25,1.25);
        cell.outside = true;
        cell.revision = 42;
        assertFalse(cell.excludes(small,null,42,false));
        for (int i=1;i<=3;i++) index.join(i,0,0);
        assertTrue(cell.excludes(small,null,42,false));
        assertFalse(cell.excludes(new AABB(-2,0,0,1,1,1),null,42,false));
        assertFalse(cell.excludes(new AABB(1,1,1,30,2,2),null,42,false));
    }
}
