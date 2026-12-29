package dev.slopium.visibility;
import dev.slopium.client.*;
import dev.slopium.mixin.BlockEntityTypeBlocksAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.*;
/** Published once at client setup/settings changes. All consumers read the same dense ID table. */
public final class ProcessedBlocks {
    public record Entry(Block block,String id,boolean flywheel){}
    private static volatile boolean[] allowed=new boolean[1];
    private static List<Entry> catalog=List.of();
    private static volatile long revision;
    private ProcessedBlocks(){}
    public static void discover(){
        Map<Block,Boolean> blocks=new IdentityHashMap<>();
        for(var type:BuiltInRegistries.BLOCK_ENTITY_TYPE){
            boolean flywheel=Slopium.loaded("flywheel")&&dev.engine_room.flywheel.api.visualization.VisualizerRegistry.getVisualizer(type)!=null;
            boolean create=BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).getNamespace().equals("create");
            if(flywheel||create)for(Block block:((BlockEntityTypeBlocksAccess)type).slopium$blocks())blocks.merge(block,flywheel,(a,b)->a||b);
        }
        catalog=blocks.entrySet().stream().map(e->new Entry(e.getKey(),BuiltInRegistries.BLOCK.getKey(e.getKey()).toString(),e.getValue()))
            .sorted(Comparator.comparing(Entry::id)).toList();
        // The volatile array publication below also publishes these stable slot IDs.
        // Slots are catalog indices, independent of registry ID remapping on login.
        for(int i=0;i<catalog.size();i++) ((FilterSlot)catalog.get(i).block).slopium$filterSlot(i+1);
        rebuild();
        com.mojang.logging.LogUtils.getLogger().info("Slopium block catalog: {} blocks, {} with Flywheel visualizers",catalog.size(),catalog.stream().filter(Entry::flywheel).count());
    }
    public static List<Entry> catalog(){return catalog;}
    public static long revision(){return revision;}
    public static boolean all(){return SlopiumConfig.get().processedBlockMode==BlockSelectionMode.ALL;}
    public static void rebuild(){
        var c=SlopiumConfig.get();var next=new boolean[catalog.size()+1];
        var selected=new HashSet<>(c.processedBlockIds);
        for(int i=0;i<catalog.size();i++) next[i+1]=accept(c.processedBlockMode,selected.contains(catalog.get(i).id));
        allowed=next;revision++;
    }
    public static boolean accept(BlockSelectionMode mode,boolean listed){return mode.allows(listed);}
    public static boolean allows(BlockEntity be){return be!=null&&allows(be.getBlockState().getBlock());}
    public static boolean allows(Block block){
        var table=allowed;
        if (!(block instanceof FilterSlot slot)) return false;
        int id=slot.slopium$filterSlot();
        return id<table.length && table[id];
    }
}
