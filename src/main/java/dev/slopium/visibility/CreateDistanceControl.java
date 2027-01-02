package dev.slopium.visibility;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.client.SlopiumStats;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Broad experimental client cadence, not a claim that arbitrary behaviours are cosmetic. */
public final class CreateDistanceControl {
    private CreateDistanceControl() {}
    /** One snapshot per client BE pass. Never shared with the integrated server. */
    record Batch(net.minecraft.client.multiplayer.ClientLevel world, long tick,
                         net.minecraft.world.phys.Vec3 eye, net.minecraft.world.phys.Vec3 player,
                         net.minecraft.core.BlockPos target, double radiusSq, boolean city,
                         int interval, int grace, boolean diagnostics, boolean direct, Column column) {}

    private static Batch current;
    static Batch batch() { return current; }
    static void skipped(int count) {
        if(current.diagnostics) {
            compactSkipped+=count;
            bankSkipped+=count;
            SlopiumStats.distanceCreateTicksSkipped+=count;
        }
    }
    private static BlockEntity approved;
    public static long earlyDeferrals, bankSkipped, cargoTicks;
    private static boolean bank;
    public static long compactSkipped;
    private static final ClassValue<Boolean> STABLE=new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            if(!type.getName().startsWith("com.simibubi.create.") ||
                    com.simibubi.create.content.kinetics.belt.BeltBlockEntity.class.isAssignableFrom(type)) return false;
            try {
                for(String name : new String[]{"getLevel","isRemoved","getBlockState"})
                    if(type.getMethod(name).getDeclaringClass()!=BlockEntity.class) return false;
                return type.getMethod("isVirtual").getDeclaringClass()==SmartBlockEntity.class;
            } catch(ReflectiveOperationException | SecurityException ex) { return false; }
        }
    };
    static boolean stable(BlockEntity be) { return STABLE.get(be.getClass()); }

    // Same guards as asleep(), for fixed, initialized Create blocks with
    // mutation hooks only. No reads through an owner pointer on the hot path.
    static boolean compact(long packed,long scheduled,long due,long revision,int period) {
        Batch b=current;
        if(b==null || b.tick<=scheduled || b.tick>=due || revision!=ProcessedBlocks.revision()
                || b.target!=null && b.target.asLong()==packed) return false;
        int x=net.minecraft.core.BlockPos.getX(packed),y=net.minecraft.core.BlockPos.getY(packed),z=net.minecraft.core.BlockPos.getZ(packed);
        double distance=b.eye.distanceToSqr(x+.5,y+.5,z+.5);
        if(distance<=b.radiusSq || b.player.distanceToSqr(x+.5,y+.5,z+.5)<=64
                || period!=(b.city ? TickGate.cityInterval(distance,b.interval) : b.interval)
                || b.column.protects(b.world,x,y,z)) return false;
        if(b.diagnostics) { compactSkipped++; bankSkipped++; SlopiumStats.distanceCreateTicksSkipped++; }
        return true;
    }

    public static boolean bankActive(net.minecraft.client.multiplayer.ClientLevel world) {
        return bank && current!=null && current.world==world;
    }

    // Validate the actual binding, selection, wakeups and the current distance band.
    // Moving to a different band immediately returns to the ordinary decision.
    public static boolean asleep(BlockEntity be,net.minecraft.core.BlockPos pos,TickGate gate) {
        return asleep(be,pos,gate.scheduled,gate.due,gate.revision,gate.state,gate.period);
    }

    static boolean asleep(BlockEntity be,net.minecraft.core.BlockPos pos,long scheduled,long due,
                          long revision,Object state,int period) {
        Batch b=current;
        if(b==null || scheduled==Long.MIN_VALUE || b.tick<=scheduled || b.tick>=due || b.world!=be.getLevel() || be.isRemoved()
                || be.getBlockState()!=state || revision!=ProcessedBlocks.revision()
                || pos.equals(b.target) || !((CreateState)be).slopium$initialized()
                || ((SmartBlockEntity)be).isVirtual() || b.column.protects(b.world,pos)) return false;
        double distance=pos.distToCenterSqr(b.eye);
        if(be instanceof com.simibubi.create.content.kinetics.belt.BeltBlockEntity belt && belt.isController()) return false;
        if(distance<=b.radiusSq || pos.distToCenterSqr(b.player)<=64
                || period!=(b.city ? TickGate.cityInterval(distance,b.interval) : b.interval)) return false;
        if(b.diagnostics) { bankSkipped++; SlopiumStats.distanceCreateTicksSkipped++; }
        return true;
    }

    public static boolean cargo(BlockEntity be) {
        if(!(be instanceof com.simibubi.create.content.kinetics.belt.BeltBlockEntity belt)
                || !belt.isController() || belt.beltLength==0) return false;
        var inventory=belt.getInventory();
        if(inventory==null) return true;
        var pending=(dev.slopium.mixin.BeltInventoryAccess)inventory;
        return !inventory.getTransportedItems().isEmpty() || inventory.getLazyClientItem()!=null
            || !pending.slopium$pendingInsertion().isEmpty() || !pending.slopium$pendingRemoval().isEmpty();
    }

    public static boolean defer(Object wrapper, BlockEntity be, net.minecraft.core.BlockPos fixed, TickGate gate) {
        Batch batch = current;
        if (batch == null || !batch.direct || batch.world != be.getLevel() || be.isRemoved()) return false;
        if (approved!=null) approved = null;
        if (ProcessedBlocks.allows(be)) {
            boolean skip=fixed==null ? evaluate(be,batch) : evaluate(be,batch,fixed,gate);
            if (bank && gate!=null && gate.scheduled==batch.tick && SlopiumConfig.get().linearTicks)
                TickIndex.remember(wrapper,gate,be,fixed);
            if (skip) {
                if (batch.diagnostics) earlyDeferrals++;
                return true;
            }
        }
        // Only the matching bound ticker can consume this pass-local decision.
        approved = be;
        return false;
    }

    // Sable 2.0.5 and 2.0.7 inBounds(BlockPos) tests only the chunk X/Z. Reuse a
    // negative result within one BE pass, only with a verified column layout.
    static final class Column {
        private int x = Integer.MIN_VALUE, z;
        private long section = Long.MIN_VALUE;
        private boolean distant;

        // A whole section can share the outermost cadence only if every
        // possible block centre clears BOTH the player and camera guards.
        boolean distant(Batch batch, net.minecraft.core.BlockPos pos) {
            long key = net.minecraft.core.SectionPos.asLong(pos);
            if (section != key) {
                section = key;
                distant = SectionDistance.outside(pos, batch.eye, Math.max(48 * 48, batch.radiusSq))
                    && SectionDistance.outside(pos, batch.player, 64);
            }
            return distant;
        }

        private final net.minecraft.core.BlockPos.MutableBlockPos cursor=new net.minecraft.core.BlockPos.MutableBlockPos();
        boolean protects(net.minecraft.client.multiplayer.ClientLevel world, int px,int py,int pz) {
            if(!dev.slopium.client.Slopium.sableAvailable()) return false;
            if((px>>4)==x && (pz>>4)==z && !SableGuard.failed()) return false;
            return protects(world,cursor.set(px,py,pz));
        }

        boolean protects(net.minecraft.client.multiplayer.ClientLevel world, net.minecraft.core.BlockPos pos) {
            if (!dev.slopium.client.Slopium.sableAvailable()) return false;
            if (!SableGuard.columnBounds()) return SableGuard.protects(world,pos);
            int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
            if (cx == x && cz == z && !SableGuard.failed()) return false;
            if (SableGuard.protects(world,pos)) return true;
            x = cx;
            z = cz;
            return false;
        }
    }

    public static void begin(net.minecraft.client.multiplayer.ClientLevel world) {
        if (current != null) end();
        var c = SlopiumConfig.get();
        if (!c.linearTicks || !c.enabled || !c.distanceCreateTicks || !c.tickerBank || c.occludeCreateTicks
                || c.freezeCreateClientTicks) TickIndex.clear();
        if (!c.enabled || !c.distanceCreateTicks || c.occludeCreateTicks || c.freezeCreateClientTicks) return;
        current = snapshot(world,c);
        bank=current!=null && current.direct && c.tickerBank && SableGuard.columnBounds();
    }

    private static Batch snapshot(net.minecraft.client.multiplayer.ClientLevel world, SlopiumConfig c) {
        var client = Minecraft.getInstance();
        if (world != client.level || client.player == null) return null;
        double radius = RenderBudget.radius(c.createTickDistance) + 4.0;
        var target = client.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit ? hit.getBlockPos() : null;
        return new Batch(world,world.getGameTime(),client.gameRenderer.getMainCamera().getPosition(),
            client.player.position(),target,radius*radius,c.cityCadence,c.createTickInterval,
            TickGate.grace(c.cityCadence,c.createTickInterval,c.hiddenGraceTicks),c.diagnostics,c.batchCreateTicks || c.tickerBank,new Column());
    }

    public static void end() { TickIndex.finish(); current = null; approved = null; bank=false; }

    public static boolean skip(BlockEntity be, SlopiumConfig c) {
        return ProcessedBlocks.allows(be) && skipSelected(be, c);
    }
    public static boolean skipSelected(BlockEntity be, SlopiumConfig c) {
        if (!(be.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel level)) return false;
        Batch batch = current;
        if (batch == null || batch.world != level) batch = snapshot(level,c);
        return evaluate(be,batch);
    }

    /** -1 delegates to the legacy path for other worlds, configs and nested passes. */
    public static int decision(BlockEntity be) {
        Batch batch = current;
        if (batch == null || !batch.direct || batch.world != be.getLevel()) return -1;
        if (approved == be) {
            approved = null;
            return 0;
        }
        return ProcessedBlocks.allows(be) && evaluate(be,batch) ? 1 : 0;
    }

    private static boolean evaluate(BlockEntity be, Batch batch) {
        return evaluate(be,batch,be.getBlockPos(),((TrackedBlockEntity)be).slopium$tickGate());
    }

    // Bound wrappers retain exactly the same gate that packet wakeups modify.
    private static boolean evaluate(BlockEntity be, Batch batch, net.minecraft.core.BlockPos pos, TickGate gate) {
        double distanceSq = Double.POSITIVE_INFINITY;
        if (batch == null || ((SmartBlockEntity) be).isVirtual() || !((CreateState) be).slopium$initialized()
                || pos.equals(batch.target)
                || ((!batch.direct || !batch.column.distant(batch,pos))
                    && ((distanceSq = pos.distToCenterSqr(batch.eye)) <= batch.radiusSq
                        || pos.distToCenterSqr(batch.player) <= 64.0))
                || batch.column.protects(batch.world, pos)) {
            gate.resetHidden();
            return false;
        }
        if(cargo(be)) {
            if(batch.diagnostics) cargoTicks++;
            gate.resetHidden();
            return false;
        }
        int interval = batch.city ? TickGate.cityInterval(distanceSq,batch.interval) : batch.interval;
        boolean skip = gate.skip(batch.tick,true,batch.grace,interval,pos.hashCode());
        // Controllers can receive a new stack between two packets. Never park them.
        if(bank && (skip || SlopiumConfig.get().wakeQueue && interval>1 && gate.settled(batch.tick,batch.grace)
                && stable(be)) && batch==current && !(be instanceof com.simibubi.create.content.kinetics.belt.BeltBlockEntity belt && belt.isController()))
            gate.schedule(batch.tick,interval,pos.hashCode(),ProcessedBlocks.revision(),be.getBlockState());
        if (skip && batch.diagnostics) SlopiumStats.distanceCreateTicksSkipped++;
        return skip;
    }
}
