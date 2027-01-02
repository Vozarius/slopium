package dev.slopium.visibility;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/**
 * Render-thread only. Mirror sleeping entries in encounter order to avoid
 * wrapper -> gate -> state pointer walks. A slot never authorizes a tick.
 * On any mismatch we fall back to the original iterator and distance check.
 */
public final class TickIndex {
    private static final int LIMIT = 131072;
    private static TickIndex current;
    private final Object[] wrappers, states;
    private final TickGate[] gates;
    private final BlockPos[] positions;
    private final BlockEntity[] owners;
    private final long[] starts, ends, revisions, packed;
    private final int[] intervals;
    private int index = -1, used;
    private Object candidate;
    private final WakeQueue sleeping=new WakeQueue();
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet columns=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    private CreateDistanceControl.Batch previous;
    private TickerList<TickingBlockEntity> source;
    private int changes;
    private long replacements,selection;
    private boolean jumping;
    public static long jumped;

    private boolean unchanged(TickerList<TickingBlockEntity> list) {
        return source==list && list.tracked() && list.changes()==changes && list.replacements()==replacements
            && selection==ProcessedBlocks.revision() && !SableGuard.failed();
    }

    private boolean reusable(CreateDistanceControl.Batch b) {
        var a=previous;
        if(a==null || a.world()!=b.world() || a.tick()+1!=b.tick() || a.city()!=b.city()
                || a.interval()!=b.interval() || a.radiusSq()!=b.radiusSq()
                || !a.eye().equals(b.eye()) || !a.player().equals(b.player())
                || !java.util.Objects.equals(a.target(),b.target())) return false;
        var it=columns.iterator();
        while(it.hasNext()) {
            long key=it.nextLong();
            if(b.column().protects(b.world(), BlockPos.getX(key),0,BlockPos.getZ(key))) return false;
        }
        return true;
    }

    public java.util.Iterator<TickingBlockEntity> cursor(TickerList<TickingBlockEntity> list) {
        var b=CreateDistanceControl.batch();
        if(!unchanged(list) || !reusable(b)) { sleeping.reset(); columns.clear(); }
        else sleeping.advance(b.tick());
        source=list;
        changes=list.changes();
        replacements=list.replacements();
        selection=ProcessedBlocks.revision();
        previous=b;
        jumping=true;
        return new java.util.Iterator<>() {
            int cursor;
            boolean removable;
            public boolean hasNext() {
                while(cursor<list.size()) {
                    if(jumping && !unchanged(list)) jumping=false;
                    if(jumping) {
                        int next=sleeping.next(cursor);
                        if(next>cursor) {
                            jumped+=next-cursor;
                            CreateDistanceControl.skipped(next-cursor);
                            cursor=next;
                            index=cursor-1;
                            continue;
                        }
                    }
                    if(index==cursor || !asleep(list.get(cursor))) return true;
                    if(jumping && intervals[index]<0) {
                        sleeping.sleep(index,b.tick(),ends[index]);
                        if(dev.slopium.client.Slopium.sableAvailable())
                            columns.add(packed[index] & BlockPos.asLong(-16,0,-16));
                    }
                    cursor++;
                }
                return false;
            }
            public TickingBlockEntity next() {
                if(index!=cursor && !hasNext()) throw new java.util.NoSuchElementException();
                removable=true;
                return list.get(cursor++);
            }
            public void remove() {
                if(!removable) throw new IllegalStateException();
                removable=false;
                jumping=false;
                list.remove(--cursor);
                index=cursor-1;
            }
        };
    }

    TickIndex(int size) {
        wrappers = new Object[size];
        states = new Object[size];
        positions = new BlockPos[size];
        owners = new BlockEntity[size];
        gates = new TickGate[size];
        packed = new long[size];
        starts = new long[size];
        ends = new long[size];
        revisions = new long[size];
        intervals = new int[size];
    }

    public static TickIndex begin(int size) {
        int n = Math.min(size, LIMIT);
        if (current == null || current.wrappers.length < n)
            current = new TickIndex(Math.min(LIMIT, Math.max(256, n + n / 4)));
        current.jumping=false;
        current.index = -1;
        return current;
    }

    public static void clear() { current = null; }

    static void finish() {
        if (current == null) return;
        var t = current;
        if(!t.jumping) t.previous=null;
        t.candidate = null;
        int from = Math.min(t.index + 1,t.wrappers.length);
        if (from < t.used) {
            Arrays.fill(t.wrappers, from, t.used, null);
            Arrays.fill(t.gates, from, t.used, null);
            Arrays.fill(t.owners, from, t.used, null);
            Arrays.fill(t.positions, from, t.used, null);
            Arrays.fill(t.states, from, t.used, null);
        }
        t.used = from;
        t.index = -1;
    }

    public boolean asleep(TickingBlockEntity ticker) {
        int i = ++index;
        candidate = ticker;
        if (i >= wrappers.length) return false;
        if (matches(i,ticker) && (intervals[i]<0
                ? CreateDistanceControl.compact(packed[i], starts[i], ends[i], revisions[i], -intervals[i])
                : CreateDistanceControl.asleep(owners[i], positions[i], starts[i], ends[i], revisions[i], states[i], intervals[i]))) return true;
        if (wrappers[i] != null) drop(i);
        return false;
    }

    static void cancel(TickGate gate) {
        var t = current;
        int i = gate.slot;
        if (t != null && i >= 0 && i < t.gates.length && t.gates[i] == gate) t.drop(i);
        gate.slot = -1;
    }

    boolean matches(int i, Object ticker) {
        return wrappers[i] == ticker && ticker != null;
    }

    private void drop(int i) {
        sleeping.cancel(i);
        gates[i] = null;
        owners[i] = null;
        wrappers[i] = states[i] = null;
        positions[i] = null;
    }

    private static boolean fitsXZ(int coordinate) { return coordinate>=-33554432 && coordinate<33554432; }

    static void remember(Object wrapper, TickGate gate, BlockEntity owner, BlockPos pos) {
        var t = current;
        if (t == null || t.candidate != wrapper || t.index < 0 || t.index >= t.wrappers.length) return;
        if (gate.slot >= 0) cancel(gate);
        int i = t.index;
        t.wrappers[i] = wrapper;
        t.gates[i] = gate;
        boolean compact=owner!=null && pos!=null && pos.getY()>=-2048 && pos.getY()<2048
                && fitsXZ(pos.getX()) && fitsXZ(pos.getZ()) && CreateDistanceControl.stable(owner);
        if(compact) t.packed[i]=pos.asLong();
        else {
            t.positions[i] = pos;
            t.owners[i] = owner;
            t.states[i] = gate.state;
        }
        t.starts[i] = gate.scheduled;
        t.ends[i] = gate.due;
        t.revisions[i] = gate.revision;
        t.intervals[i] = compact ? -gate.period : gate.period;
        gate.slot = i;
        // Enter the wheel immediately, including after a due tick. Mutations
        // and packet wakeups cancel the appointment through this same slot.
        if(compact && t.jumping && gate.due>gate.scheduled+1){
            t.sleeping.sleep(i,gate.scheduled,gate.due);
            if(dev.slopium.client.Slopium.sableAvailable())
                t.columns.add(t.packed[i] & BlockPos.asLong(-16,0,-16));
        }
    }
}
