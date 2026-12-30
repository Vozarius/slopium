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
        current.index = -1;
        return current;
    }

    public static void clear() { current = null; }

    static void finish() {
        if (current == null) return;
        var t = current;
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
    }
}
