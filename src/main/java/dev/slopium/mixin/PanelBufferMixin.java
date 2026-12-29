package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.slopium.visibility.PanelRotation;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Catnip 1.0.82 resets to a single working copy of its identity root.
 * Only reuse that exact copy for native panel segments. All colour, UV,
 * overlay and lighting reset code still runs in Catnip. */
@Mixin(value=ShadeSeparatingSuperByteBuffer.class, remap=false)
public abstract class PanelBufferMixin implements PanelRotation.Buffer {
    @Unique private PanelRotation.Sequence slopium$rotations;
    @Unique private PoseStack.Pose slopium$working;
    @Unique private boolean slopium$segment, slopium$reuse;

    @Override public PanelRotation slopium$nextRotation() {
        if (slopium$rotations == null) slopium$rotations = new PanelRotation.Sequence();
        slopium$segment = true;
        return slopium$rotations.next();
    }

    @WrapOperation(method="reset", at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/vertex/PoseStack;clear()Z"))
    private boolean slopium$resetPose(PoseStack stack, Operation<Boolean> original) {
        slopium$reuse = slopium$segment && slopium$working != null && stack.last() == slopium$working;
        slopium$segment = false;
        if (!slopium$reuse) return original.call(stack);
        stack.setIdentity();
        return true;
    }

    @WrapOperation(method="reset", at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V"))
    private void slopium$workingPose(PoseStack stack, Operation<Void> original) {
        if (slopium$reuse) {
            slopium$reuse = false;
            return;
        }
        original.call(stack);
        // Only track buffers that have been used for panel segments.
        if (slopium$rotations != null) {
            var top = stack.last();
            slopium$working = top.pose().equals(new org.joml.Matrix4f())
                    && top.normal().equals(new org.joml.Matrix3f()) ? top : null;
        }
    }
}
