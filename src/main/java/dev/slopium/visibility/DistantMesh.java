package dev.slopium.visibility;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Metadata only. DH owns all buffers and their locks. No vertex data survives upload. */
public final class DistantMesh {
    public interface Source { DistantMesh slopium$mesh(); }
    public static long submitted, omitted, discardedBuffers, buffers;
    private static final int STRIDE=16, QUAD=4*STRIDE, GROUP=256;
    private final int quads;
    private final int[] bounds;
    private static final int WIDTH=7;
    // Render-thread cache. The key belongs to one exact pass transform and
    // uniforms. Buffer replacement creates a different DistantMesh.
    private Object lastView;
    private float lastX,lastY,lastZ;
    private int lastRuns, lastKept;
    private int[] saved;

    private DistantMesh(int quads) {
        this.quads=quads;
        bounds=new int[((quads+GROUP-1)/GROUP)*WIDTH];
    }

    /** DH 3.3.3 GL layout. One index pattern (012,230), unsigned shorts for xyz.
     * Only a planar, consistently wound rectangle receives a direction. */
    public static DistantMesh build(ByteBuffer source,int vertices) {
        if(source==null || vertices<4 || (vertices&3)!=0 || source.remaining()!=vertices*(long)STRIDE
                || source.order()!=ByteOrder.nativeOrder()) return null;
        var mesh=new DistantMesh(vertices/4);
        int[] box=mesh.bounds;
        int offset=source.position();
        for(int i=0;i<box.length;i+=WIDTH) {
            int end=offset+Math.min(GROUP*QUAD,source.limit()-offset);
            int minX=65535,minY=65535,minZ=65535,maxX=0,maxY=0,maxZ=0, face=-1;
            for(;offset<end;offset+=QUAD) {
                for(int p=offset;p<offset+QUAD;p+=STRIDE) {
                    int x=source.getChar(p),y=source.getChar(p+2),z=source.getChar(p+4);
                    minX=Math.min(minX,x); maxX=Math.max(maxX,x);
                    minY=Math.min(minY,y); maxY=Math.max(maxY,y);
                    minZ=Math.min(minZ,z); maxZ=Math.max(maxZ,z);
                }
                if(face!=0) {
                    int normal=normal(source,offset);
                    face=face<0 || face==normal ? normal : 0;
                }
            }
            box[i]=minX; box[i+1]=minY; box[i+2]=minZ;
            box[i+3]=maxX; box[i+4]=maxY; box[i+5]=maxZ;
            box[i+6]=face;
        }
        return mesh;
    }

    // DH 3.5.0 NeoForge, terrain_decode.glsl. Four vertices share one 32-byte
    // texture record. Box faces use column units horizontally, blocks vertically.
    private static final int[] RECORD_FACE={4,3,6,5,2,1};
    public static DistantMesh records(ByteBuffer bytes,int vertices) {
        if(bytes==null || vertices<4 || (vertices&3)!=0 || bytes.remaining()!=vertices*8L
                || ByteOrder.nativeOrder()!=ByteOrder.LITTLE_ENDIAN) return null;
        var src=bytes.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        var mesh=new DistantMesh(vertices/4);
        int[] box=mesh.bounds;
        int p=src.position();
        for(int i=0;i<box.length;i+=WIDTH) {
            int end=p+Math.min(GROUP*32,src.limit()-p);
            int minX=Integer.MAX_VALUE,minY=minX,minZ=minX,maxX=0,maxY=0,maxZ=0,face=-1;
            boolean model=false;
            for(;p<end;p+=32) {
                int flags=src.get(p+29)&255, dir=flags&7, detail=src.get(p+30)&255;
                // Custom models use a separate corner table, including foliage
                // offsets and flat decals. Keep the entire group unconditionally.
                if((flags&40)!=0) { model=true; p=end; break; }
                if(dir>=6 || detail>12 || (flags&192)!=0) return null;
                int x=src.getChar(p)<<detail,y=src.getChar(p+2),z=src.getChar(p+4)<<detail;
                int w=src.getChar(p+8),h=src.getChar(p+10);
                boolean lowered=src.getInt(p+20)!=0;
                minX=Math.min(minX,x); minY=Math.min(minY,y-(lowered?1:0)); minZ=Math.min(minZ,z);
                maxX=Math.max(maxX,x+(dir<4?w<<detail:0));
                maxY=Math.max(maxY,y+(dir>=2?h:0));
                maxZ=Math.max(maxZ,z+((dir<2?h:dir>=4?w:0)<<detail));
                // Sloping water tops do not share the box normal.
                int normal=lowered || w==0 || h==0 ? 0 : RECORD_FACE[dir];
                face=face==-1 ? normal : face==normal ? face : 0;
            }
            if(model) { box[i+6]=-1; continue; }
            box[i]=minX; box[i+1]=minY; box[i+2]=minZ;
            box[i+3]=maxX; box[i+4]=maxY; box[i+5]=maxZ;
            box[i+6]=face;
        }
        return mesh;
    }

    private static int normal(ByteBuffer b,int p) {
        // DH's shader changes x/z by up to 0.01. Require the exact same
        // micro offset on the constant axis of all four vertices.
        int meta=b.getChar(p+6);
        int diff=(meta^b.getChar(p+22))|(meta^b.getChar(p+38))|(meta^b.getChar(p+54));
        for(int a=0;a<3;a++) {
            if((diff & (a==0?0x300:a==2?0x3000:0))!=0) continue;
            int k=p+2*a, plane=b.getChar(k);
            if(plane!=b.getChar(k+16) || plane!=b.getChar(k+32) || plane!=b.getChar(k+48)) continue;
            int u=p+2*((a+1)%3), v=p+2*((a+2)%3);
            int x=b.getChar(u), y=b.getChar(v);
            int dx=b.getChar(u+32)-x, dy=b.getChar(v+32)-y;
            if(dx==0 || dy==0) return 0;
            int x1=b.getChar(u+16)-x,y1=b.getChar(v+16)-y;
            int x3=b.getChar(u+48)-x,y3=b.getChar(v+48)-y;
            if(x1==dx && y1==0 && x3==0 && y3==dy) return 1+2*a+((dx^dy)<0?1:0);
            if(x1==0 && y1==dy && x3==dx && y3==0) return 1+2*a+((dx^dy)<0?0:1);
            return 0;
        }
        return 0;
    }

    /** Exact program uniforms once per pass. The perspective eye is the
     * preimage of clip (0,0,1,0). TAA xy jitter cannot change the winding. */
    public static final class View {
        private float eyeX,eyeY,eyeZ,clipSq;
        private Object stamp;
        private TerrainScreen screen;
        public void screens(boolean enabled) {
            TerrainScreen next=enabled?TerrainScreen.current():null;
            if(next!=screen) { stamp=null; screen=next; }
        }
        private float lastWidth,lastHeight,lastClip, minRadius;
        private final float[] lastMatrix=new float[16];
        private final Matrix4f matrix=new Matrix4f();
        private final Vector4f eye=new Vector4f();
        private final org.joml.FrustumIntersection frustum=new org.joml.FrustumIntersection();
        public boolean setup(float[] m,float clip,float width,float height) {
            return setup(m,clip,width,height,0);
        }
        public boolean setup(float[] m,float clip,float width,float height,float radius) {
            if(radius!=0 && !(radius>=4096 && radius<=8_000_000)) return false;
            if(!(width>=32 && height>=32 && clip>=0 && clip<32768)) return false;
            if(stamp!=null && minRadius==radius && lastWidth==width && lastHeight==height && lastClip==clip &&
                    java.util.Arrays.equals(m,lastMatrix)) return true;
            matrix.set(m);
            float det=m[3]*(m[4]*m[9]-m[8]*m[5])+m[7]*(m[8]*m[1]-m[0]*m[9])+m[11]*(m[0]*m[5]-m[4]*m[1]);
            if(!(det<-.00001f) || !matrix.isFinite()) return false;
            matrix.invert().transform(eye.set(0,0,1,0));
            if(!eye.isFinite() || Math.abs(eye.w)<1e-8f) return false;
            eye.div(eye.w);
            if(!eye.isFinite() || Math.abs(eye.x)+Math.abs(eye.y)+Math.abs(eye.z)>64) return false;
            eyeX=eye.x; eyeY=eye.y; eyeZ=eye.z;
            // Expand by more than two pixels for the DH TAA jitter.
            frustum.set(matrix.set(m).scaleLocal(width/(width+6),height/(height+6),1));
            clipSq=Math.max(0,clip-1)*Math.max(0,clip-1);
            System.arraycopy(m,0,lastMatrix,0,16);
            lastWidth=width; lastHeight=height; lastClip=clip; minRadius=radius;
            stamp=new Object();
            return true;
        }

        boolean reject(float x,float y,float z,float X,float Y,float Z,int face) {
            float dx=Math.max(Math.abs(x),Math.abs(X)),dy=Math.max(Math.abs(y),Math.abs(Y)),dz=Math.max(Math.abs(z),Math.abs(Z));
            if(minRadius>0) {
                // DH bends each vertex by phi=d/R. For positive R the drop is
                // <= d²/(2R), and |1-sinc(phi)| <= phi²/6. Include micro offsets,
                // float trig error and water. Flat winding/clip tests don't apply.
                double d2=(dx+1.)*(dx+1.)+(dz+1.)*(dz+1.);
                double phi2=d2/((double)minRadius*minRadius);
                if(phi2>1) return false;
                float drop=(float)(d2/(2*minRadius));
                float pad=2+minRadius*0.000002f;
                // For |phi|<=1, 1-cos(phi) >= 11 phi²/24. Base height
                // and face height are unsigned shorts, bounding localRadius.
                if(screen!=null) {
                    double nx=Math.max(0,Math.max(x,-X)-1), nz=Math.max(0,Math.max(z,-Z)-1);
                    Y-=(float)(.45*(nx*nx+nz*nz)/(minRadius+131080.));
                }
                float ax=2+(float)((dx+1)*phi2/6), az=2+(float)((dz+1)*phi2/6);
                return !frustum.testAab(x-ax,y-drop-pad,z-az,X+ax,Y+pad,Z+az)
                    || screen!=null && Math.abs(eyeX)+Math.abs(eyeY)+Math.abs(eyeZ)<.02f && screen.hidden(x-ax,y-drop-pad,z-az,X+ax,Y+pad,Z+az);
            }
            if(dx*dx+dy*dy+dz*dz<clipSq) return true;
            float margin=1+.003f*Math.max(dx,Math.max(dy,dz));
            if(switch(face) {
                case 1 -> x>eyeX+margin;
                case 2 -> X<eyeX-margin;
                case 3 -> y>eyeY+margin;
                case 4 -> Y<eyeY-margin;
                case 5 -> z>eyeZ+margin;
                case 6 -> Z<eyeZ-margin;
                default -> false;
            }) return true;
            return !frustum.testAab(x-1,y-1,z-1,X+1,Y+1,Z+1);
        }
    }

    /** Stable subsequence, never reorder transparent primitives. */
    public int ranges(View view,int vertices,float x,float y,float z,int[] first,int[] counts) {
        if(vertices!=quads*4 || !Float.isFinite(x+y+z) || Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)))>32768) return -1;
        if(view.stamp==null) return -1;
        if(lastView==view.stamp && lastX==x && lastY==y && lastZ==z) {
            if(lastRuns>0) {
                if(lastRuns>first.length || lastRuns>counts.length) return -1;
                System.arraycopy(saved,0,first,0,lastRuns);
                System.arraycopy(saved,lastRuns,counts,0,lastRuns);
            }
            return count(lastRuns,lastKept);
        }
        int runs=0, kept=0;
        for(int i=0,q=0;i<bounds.length;i+=WIDTH,q+=GROUP) {
            if(bounds[i+6]>=0 && view.reject(x+bounds[i],y+bounds[i+1],z+bounds[i+2],
                    x+bounds[i+3],y+bounds[i+4],z+bounds[i+5],bounds[i+6])) continue;
            int n=Math.min(GROUP,quads-q);
            if(runs>0 && first[runs-1]+counts[runs-1]==q) counts[runs-1]+=n;
            else {
                if(runs>=first.length || runs>=counts.length) return -1;
                first[runs]=q; counts[runs++]=n;
            }
            kept+=n;
        }
        if(kept==quads) runs=-1;
        if(runs>0) {
            if(saved==null || saved.length<runs*2) saved=new int[Math.max(8,runs*2)];
            System.arraycopy(first,0,saved,0,runs);
            System.arraycopy(counts,0,saved,runs,runs);
        }
        lastRuns=runs; lastKept=kept; lastView=view.stamp;
        lastX=x; lastY=y; lastZ=z;
        return count(runs,kept);
    }

    private int count(int runs,int kept) {
        buffers++;
        submitted+=quads;
        if(runs==0) discardedBuffers++;
        omitted+=quads-kept;
        return runs;
    }
}
