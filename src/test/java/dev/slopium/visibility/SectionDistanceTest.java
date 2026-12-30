package dev.slopium.visibility;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class SectionDistanceTest {
    @Test void planeNeverRejectsAnIntersectingBox() {
        var random = new Random(36);
        for (int i=0; i<20000; i++) {
            double x=random.nextDouble(-128,128), y=random.nextDouble(-128,128), z=random.nextDouble(-128,128);
            var box=new net.minecraft.world.phys.AABB(-1,-1,-1,1,1,1).inflate(random.nextInt(80));
            int axis=SectionDrawBudget.plane(-x,-y,-z,18);
            if(SectionDrawBudget.beyond(box,axis,x,y,z,18))
                assertTrue(RenderBudget.outside(box,x,y,z,18));
        }
        var touching=new net.minecraft.world.phys.AABB(18,0,0,64,1,1);
        assertFalse(SectionDrawBudget.beyond(touching,1,0,0,0,18));
        assertFalse(SectionDrawBudget.beyond(touching.inflate(64),1,0,0,0,18));
    }

    @Test void negativeCoordinatesAndTouchingRadiusRemainProtected() {
        var p = new BlockPos(-1, -3, -17);
        assertFalse(SectionDistance.outside(p, new Vec3(47.5,-.5,-16.5), 48*48));
        assertTrue(SectionDistance.outside(p, new Vec3(47.51,-.5,-16.5), 48*48));
        assertFalse(SectionDistance.outside(p, new Vec3(-8,-8,-24), 0));
    }

    @Test void farProofNeverIncludesAnEligibleCentre() {
        var random = new Random(28);
        for (int i=0;i<120;i++) {
            var point = new BlockPos(random.nextInt(256)-128,random.nextInt(128)-64,random.nextInt(256)-128);
            var eye = new Vec3(random.nextDouble()*180-90,random.nextDouble()*120-60,random.nextDouble()*180-90);
            int radius = switch (i%3) { case 0 -> 8; case 1 -> 48; default -> 72; };
            if (!SectionDistance.outside(point,eye,radius*radius)) continue;
            for (int x=0;x<16;x++) for (int y=0;y<16;y++) for (int z=0;z<16;z++) {
                var cell = new BlockPos((point.getX() & ~15)+x,(point.getY() & ~15)+y,(point.getZ() & ~15)+z);
                assertTrue(cell.distToCenterSqr(eye)>radius*radius);
            }
        }
    }
}
