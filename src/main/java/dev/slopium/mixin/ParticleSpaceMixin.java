package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.slopium.visibility.ParticleSpace;
import java.util.List;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Particle.class)
abstract class ParticleSpaceMixin {
    // Preserve the outer particle move method, Sable transforms and all contacts.
    @WrapOperation(method="move",require=0,at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 slopium$air(Entity entity, Vec3 motion, AABB box, Level world, List<VoxelShape> extra, Operation<Vec3> original) {
        if(entity==null && extra.isEmpty() && ParticleSpace.clear(world,box,motion)) {
            if(ParticleSpace.verify) {
                Vec3 vanilla=original.call(entity,motion,box,world,extra);
                if(!motion.equals(vanilla)) throw new AssertionError("Unexpected particle contact in "+box);
                ParticleSpace.verified++;
            }
            return motion;
        }
        return original.call(entity,motion,box,world,extra);
    }
}
