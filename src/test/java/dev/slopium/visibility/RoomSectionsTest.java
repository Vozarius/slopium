package dev.slopium.visibility;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoomSectionsTest {
    @Test void nearFaceMustCoverCornersAndStayBeyondNearPlane(){
        var inv=new Matrix4f().perspective((float)Math.toRadians(70),2560f/1385,.05f,1024).invert();
        var rect=DistantWall.footprint(inv,2,-.312,.08);
        assertNotNull(rect);
        assertTrue(RoomSections.inside(-12.5,rect[0],rect[2]));
        assertFalse(RoomSections.inside(-12.8,rect[0],rect[2]));
        assertNull(DistantWall.footprint(inv,2,-.10,.08));
        assertNull(DistantWall.footprint(inv,2,.30,.08));
    }
    @Test void sealedRoomOpeningAndCrossSectionModels(){
        var rooms=new RoomSections();
        var mask=rooms.flood(-16,-16,-16,(x,y,z)->Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))>=4?2:1);
        assertNotNull(mask);
        assertFalse(mask.excludes(new AABB(-1,-1,-1,1,1,1)));
        assertFalse(mask.excludes(new AABB(1,1,1,30,30,30)));
        assertTrue(mask.excludes(new AABB(7,7,7,25,25,25)));
        assertFalse(mask.excludes(null));
        assertNull(rooms.flood(-16,-16,-16,(x,y,z)->Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))>=4
                && !(x>=4 && y==2 && z==1)?2:1));
        assertNull(rooms.flood(-16,-16,-16,(x,y,z)->1));
    }
    @Test void dueTickRetainsGraceAndWakeups(){
        var gate=new TickGate();
        assertFalse(gate.skip(0,true,2,20,0));
        assertFalse(gate.settled(1,2));
        assertFalse(gate.skip(20,true,2,20,0));
        assertTrue(gate.settled(20,2));
        gate.schedule(20,20,0,1,null);
        assertTrue(gate.asleep(21));
        gate.wake(21,2);
        assertFalse(gate.asleep(22));
        assertFalse(gate.settled(22,2));
    }
}
