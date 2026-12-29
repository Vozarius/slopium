package dev.slopium.visibility;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Last three exact rotations of a native panel segment, in call order.
 * Misses go through Create. No model data, textures or world references retained. */
public final class PanelRotation {
    public interface Buffer {
        PanelRotation slopium$nextRotation();
    }

    public static final class Sequence {
        private final PanelRotation[] slots = {new PanelRotation(), new PanelRotation(), new PanelRotation()};
        private int index;
        public PanelRotation next() {
            int i = index;
            index = i == 2 ? 0 : i + 1;
            return slots[i];
        }
    }

    private final Matrix4f input = new Matrix4f(), output = new Matrix4f();
    private final Matrix3f normal = new Matrix3f(), rotated = new Matrix3f();
    private int axis = -1, angle;
    private boolean ready;

    public boolean apply(PoseStack.Pose pose, float radians, int direction) {
        int bits = Float.floatToRawIntBits(radians);
        if (ready && axis == direction && angle == bits
                && input.equals(pose.pose()) && normal.equals(pose.normal())) {
            pose.pose().set(output);
            pose.normal().set(rotated);
            return true;
        }
        ready = false;
        axis = direction;
        angle = bits;
        input.set(pose.pose());
        normal.set(pose.normal());
        return false;
    }

    public void remember(PoseStack.Pose pose) {
        output.set(pose.pose());
        rotated.set(pose.normal());
        ready = true;
    }
}
