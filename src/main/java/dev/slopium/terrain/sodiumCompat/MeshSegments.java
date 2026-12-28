// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.sodiumCompat;
/** Sodium 0.8 stores (vertex count, facing) pairs in physical buffer order. */
public final class MeshSegments {
    /** Sodium's low three bits are [cutoff:2, mip:1], NV uses [mip:1, cutoff:2]. */
    public static byte flags(int material) {
        return (byte)(((material & 1) << 2) | ((material >> 1) & 3));
    }
    public record Range(int vertexStart,int vertexCount){}
    public static boolean supportsGeometryBytes(long bytes) {
        return bytes >= 0 && bytes <= 65535L * 64 && bytes % 64 == 0;
    }
    public static Range[] decode(int[] segments){
        if(segments.length%2!=0)throw new IllegalArgumentException("Odd segment list");
        var ranges=new Range[7];int start=0;
        for(int i=0;i<segments.length;i+=2){int count=segments[i],facing=segments[i+1];
            if(count==0)continue;
            if(count<0||count%4!=0||facing<0||facing>=7||ranges[facing]!=null)throw new IllegalArgumentException("Unsupported segment layout");
            ranges[facing]=new Range(start,count);start=Math.addExact(start,count);
        }
        return ranges;
    }
    /** Face culling assumes vertices stay in their section. Keep overhanging models in the
     * unassigned range so a camera across the section boundary cannot lose a visible face. */
    public static void preserveOverhangingFaces(short[] counts, boolean overhang) {
        if (!overhang) return;
        int total = 0;
        for (int i = 0; i < 7; i++) {
            total += Short.toUnsignedInt(counts[i]);
            counts[i] = 0;
        }
        if (total > 65535) throw new IllegalArgumentException("Too many opaque quads");
        counts[6] = (short) total;
    }
}
