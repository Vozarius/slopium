package dev.slopium.visibility;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DistantWallTest {
    private static Matrix4f projection() {
        return new Matrix4f().perspective((float)Math.toRadians(90), 1.5f, .05f, 500);
    }

    @Test void viewportFootprintIncludesCornersNotJustCentre() {
        var inv=projection().invert();
        assertArrayEquals(new double[]{-3,-2,3,2},DistantWall.footprint(inv,2,-2),.0001);
        assertNull(DistantWall.footprint(inv,2,2));
        assertNull(DistantWall.footprint(inv,2,-.53));
        assertNull(DistantWall.footprint(inv,0,-1));
    }

    @Test void obliqueGrazingAndInvalidMatricesStayVisible() {
        var inv=projection().rotateY((float)Math.toRadians(45)).invert();
        assertNull(DistantWall.footprint(inv,2,-1));
        assertNull(DistantWall.footprint(new Matrix4f().zero(),2,-1));
    }

    @Test void cameraByPanelWallHitsFaceBeforeLeavingBottomRow() {
        var inv=new Matrix4f().perspective((float)Math.toRadians(70),2560f/1385,.05f,1024)
            .rotateX((float)Math.toRadians(10)).rotateY((float)(Math.PI/2)).invert();
        var front=DistantWall.footprint(inv,0,DistantWall.front(62,1)-59.8);
        var middle=DistantWall.footprint(inv,0,62.5-59.8);
        assertNotNull(front);
        assertNotNull(middle);
        assertTrue(194.62+front[0] > 192.01 && 194.62+front[2] < 197.99);
        assertTrue(123.5+front[1] > 114.01 && 123.5+front[3] < 131.99);
        assertTrue(194.62+middle[0]<192);
        assertEquals(-62.0625,DistantWall.front(-63,-1));
    }

    @Test void downwardAndOffsetViews() {
        var inv=projection().rotateX((float)Math.toRadians(90)).invert();
        assertArrayEquals(new double[]{-2,-3,2,3},DistantWall.footprint(inv,1,-2),.0001);
        inv=projection().translate(.1f,0,0).invert();
        assertArrayEquals(new double[]{-3.1,-2,2.9,2},DistantWall.footprint(inv,2,-2),.0001);
    }
}
