package dev.slopium.visibility;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PanelRotationTest {
    @Test void replaysThreeNativeRotationsWithIdenticalNormalsAndPosition() {
        var rotations = new PanelRotation.Sequence();
        var nativePose = new PoseStack();
        var replay = new PoseStack();
        for (int pass=0; pass<2; pass++) {
            var stack = pass == 0 ? nativePose : replay;
            for (int i=0; i<3; i++) {
                float angle = (i+1)*1.5707964f;
                int axis = i % 2;
                var entry = rotations.next();
                if (entry.apply(stack.last(),angle,axis)) {
                    assertEquals(1,pass);
                    continue;
                }
                assertEquals(0,pass);
                stack.translate(.5,.5,.5);
                stack.mulPose(new Quaternionf().rotateAxis(angle,axis,1-axis,0));
                stack.translate(-.5,-.5,-.5);
                entry.remember(stack.last());
            }
        }
        assertEquals(nativePose.last().pose(),replay.last().pose());
        assertEquals(nativePose.last().normal(),replay.last().normal());
    }

    @Test void rejectsChangesToEitherMatrixAngleOrAxis() {
        var entry = new PanelRotation();
        var stack = new PoseStack();
        for (int i=0; i<4; i++) {
            stack.setIdentity();
            assertFalse(entry.apply(stack.last(),1,2));
            entry.remember(stack.last());
            if (i==0) stack.translate(0,.01,0);
            if (i==1) stack.last().normal().rotateX(.1f);
            assertFalse(entry.apply(stack.last(),i==2 ? -1 : 1,i==3 ? 5 : 2));
        }
    }
}
