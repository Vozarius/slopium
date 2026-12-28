package dev.slopium.visibility;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class BlockShadowTest {
    @Test void seamNeedsBothCellsAndCameraMotionCanLeaveLocalPatch() {
        int mask=BlockShadow.slice(-4,1,.5, 5,.5,.1, 6,1.5,.9);
        assertEquals((1<<4)|(1<<5),mask);
        assertEquals(0,BlockShadow.slice(-4,6,.5,5,.5,.1,6,1.5,.9));
        assertEquals(0,BlockShadow.slice(2,1,.5,5,.5,.1,6,1.5,.9));
        assertEquals(0,BlockShadow.slice(-4,1,.5,.1,.5,.1,6,1.5,.9));
    }
    @Test void projectedCornersNeedAllFourCells() {
        assertEquals(16+32+128+256, BlockShadow.slice(6,1,1,-7,.5,.5,-6,1.5,1.5));
    }
    private boolean behind(double ey,double targetMinY,double targetMaxY){
        return BlockShadow.covers(1,-1,-1,1.1,1,1, 4,targetMinY,-.2,5,targetMaxY,.2, 0,ey,0);
    }
    @Test void closedWallProvesAllCorners(){assertTrue(behind(0,-.2,.2));}
    @Test void walkingPastCornerRevealsModel(){assertFalse(behind(2,-.2,.2));}
    @Test void partialModelMustStayVisible(){assertFalse(behind(0,-.2,6));}
    @Test void touchingOrInsideBlockerNeverHides(){
        assertFalse(BlockShadow.covers(1,-1,-1,2,1,1,2,-.2,-.2,3,.2,.2,0,0,0));
        assertFalse(BlockShadow.covers(1,-1,-1,2,1,1,4,-.2,-.2,5,.2,.2,1.5,0,0));
    }
    @Test void openingCannotBeFilledByCombinedShapeBounds(){
        assertFalse(BlockShadow.covers(1,1,-1,1.1,2,1,4,-.2,-.2,5,.2,.2,0,0,0));
        assertFalse(BlockShadow.covers(1,-2,-1,1.1,-1,1,4,-.2,-.2,5,.2,.2,0,0,0));
    }
    @Test void nonFiniteDataFailsOpen(){assertFalse(behind(Double.NaN,-.2,.2));}
}
