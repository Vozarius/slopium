package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/** Observe real loads and a separate group of temporary client-only test loads during warmup. */
final class BeltProbe {
    private record Sample(BeltBlockEntity owner,float prior,float current) {}
    private final List<BeltBlockEntity> belts=new ArrayList<>();
    private IdentityHashMap<TransportedItemStack,Sample> previous=new IdentityHashMap<>();
    private final java.util.Set<BlockPos> moving=new java.util.HashSet<>();
    private final IdentityHashMap<TransportedItemStack,BeltBlockEntity> probes=new IdentityHashMap<>();
    private int probeAdvances, probeRepeats, probeSamples;
    private int ticks, samples, repeated, backwards, discontinuities, advances, stationary;
    void tick(Minecraft mc, List<BlockPos> positions) {
        if(ticks>=100 || mc.level==null || mc.player==null) return;
        if(ticks++==0) {
            for(var p:positions) {
                if(mc.level.getBlockEntity(p) instanceof BeltBlockEntity b && b.isController()
                        && b.getSpeed()!=0 && p.distToCenterSqr(mc.player.position())>144)
                    belts.add(b);
            }
        }
        if(ticks==1) {
            for(var belt:belts) {
                if(probes.size()>=24) break;
                if(belt.beltLength<5 || !belt.getInventory().getTransportedItems().isEmpty()) continue;
                var load=new TransportedItemStack(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
                load.prevBeltPosition=load.beltPosition=belt.beltLength*.5f;
                belt.getInventory().getTransportedItems().add(load);
                probes.put(load,belt);
            }
        }
        var current=new IdentityHashMap<TransportedItemStack,Sample>();
        for(var belt:belts) {
            if(belt.isRemoved() || !belt.isController() || belt.getSpeed()==0) continue;
            for(var load:belt.getInventory().getTransportedItems()) {
                var old=previous.get(load);
                current.put(load,new Sample(belt,load.prevBeltPosition,load.beltPosition));
                if(old==null || old.owner!=belt) continue;
                if(probes.containsKey(load)) {
                    probeSamples++;
                    if((load.beltPosition-old.current)*belt.getDirectionAwareBeltMovementSpeed()>0) probeAdvances++;
                    if(old.prior!=old.current && old.prior==load.prevBeltPosition && old.current==load.beltPosition) probeRepeats++;
                    continue;
                }
                samples++;
                if(old.current!=load.prevBeltPosition) discontinuities++;
                if(old.current==load.beltPosition) {
                    stationary++;
                    if(old.prior!=old.current && old.prior==load.prevBeltPosition) repeated++;
                    continue;
                }
                if((load.beltPosition-old.current)*belt.getDirectionAwareBeltMovementSpeed()<0) backwards++;
                else { advances++; moving.add(belt.getBlockPos()); }
            }
        }
        previous=current;
        for(var pair:probes.entrySet()) {
            var load=pair.getKey();
            var b=pair.getValue();
            if(ticks>=20 || load.beltPosition<1.6f || load.beltPosition>b.beltLength-1.6f) {
                if(!b.isRemoved() && b.isController()) b.getInventory().getTransportedItems().remove(load);
            }
        }
        if(ticks==20) {
            LogUtils.getLogger().info("FACTORY artificial loads={} samples={} advances={} repeatedLerp={}",probes.size(),probeSamples,probeAdvances,probeRepeats);
            probes.clear();
        }
        if(ticks==100) {
            LogUtils.getLogger().info("FACTORY belt probe controllers={} moving={} comparisons={} advances={} stationary={} repeatedLerp={} backwards={} brokenLerp={} serverSpeed={}",
                belts.size(),moving.size(),samples,advances,stationary,repeated,backwards,discontinuities,
                com.simibubi.create.foundation.utility.ServerSpeedProvider.get());
            previous.clear();
            belts.clear();
        }
    }
}
