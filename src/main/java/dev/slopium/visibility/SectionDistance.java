package dev.slopium.visibility;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

final class SectionDistance {
    private SectionDistance() {}

    static boolean outside(BlockPos pos, Vec3 eye, double radiusSq) {
        double x = gap(pos.getX(),eye.x), y = gap(pos.getY(),eye.y), z = gap(pos.getZ(),eye.z);
        return x*x + y*y + z*z > radiusSq;
    }

    private static double gap(int block, double eye) {
        double start = (block & ~15) + 0.5;
        return Math.max(0, Math.max(start - eye, eye - (start + 15)));
    }
}
