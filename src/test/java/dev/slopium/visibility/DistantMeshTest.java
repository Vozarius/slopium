package dev.slopium.visibility;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DistantMeshTest {
    @Test void curvedBoundsRetainProjectedVerticesAndInvalidateFlatResults() {
        var view=new DistantMesh.View();
        float[] projection=new Matrix4f().perspective(1,1.5f,.05f,100000).get(new float[16]);
        assertTrue(view.setup(projection,0,1920,1080));
        assertTrue(view.reject(10,0,-300,11,1,-299,1));
        assertTrue(view.setup(projection,0,1920,1080,42000));
        assertFalse(view.reject(10,0,-300,11,1,-299,1));
        assertTrue(view.reject(1000,0,-100,1001,1,-99,0));
        var rnd=new java.util.Random(237);
        for(int i=0;i<10000;i++) {
            float x=rnd.nextFloat(-20000,20000),y=rnd.nextFloat(-128,2048),z=rnd.nextFloat(-30000,-32);
            double radius=42004+y+128,phi=Math.hypot(x,z)/radius,s=Math.sin(phi)/phi;
            if(Math.abs(x*s)<-z*s*.81 && Math.abs(y+(Math.cos(phi)-1)*radius)<-z*s*.54)
                assertFalse(view.reject(x,y,z,x+1,y+1,z+1,1+i%6));
        }
        assertFalse(view.setup(projection,0,1920,1080,Float.NaN));
        assertFalse(view.setup(projection,0,1920,1080,-1));
    }
    private static void records(ByteBuffer b,int dir,int level,int x,int y,int z,int w,int h,int drops,int count) {
        for(int i=0;i<count;i++) b.putInt(x|(y<<16)).putInt(z).putInt(w|(h<<16))
            .putLong(0).putInt(drops).putInt(0).putInt((level<<16)|(dir<<8));
    }

    @Test void recordsUseColumnUnitsAndKeepTailAndModelGroups() {
        ByteBuffer b=ByteBuffer.allocate(32*513+5).order(ByteOrder.LITTLE_ENDIAN);
        b.position(5);
        records(b,3,3,12,4,0,2,2,0,256);
        records(b,3,3,48,4,0,2,2,0,256);
        records(b,8,0,400,4,0,0,0,0,1);
        b.flip().position(5);
        var m=DistantMesh.records(b,513*4);
        assertEquals(5,b.position());
        int[] first=new int[2], counts=new int[2];
        assertEquals(2,m.ranges(view(0),513*4,-100,-5,-30,first,counts));
        assertArrayEquals(new int[]{0,512},first);
        assertArrayEquals(new int[]{256,1},counts);
        assertEquals(1,m.ranges(view(64),513*4,-100,-5,-30,first,counts));
        assertEquals(512,first[0]);
    }

    @Test void recordsCheckEachNormalAndConservativelyKeepLoweredWater() {
        for(int dir=0;dir<6;dir++) {
            var b=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
            records(b,dir,0,0,0,0,2,2,0,1);
            var m=DistantMesh.records(b.flip(),4);
            float x=dir>=4?5:0,y=dir<=1?5:0;
            boolean away=dir==1||dir==2||dir==5;
            assertEquals(away?0:-1,m.ranges(view(0),4,x,y,-20,new int[1],new int[1]),"direction "+dir);
        }
        var water=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
        records(water,1,1,0,0,0,3,1,0xff00,1);
        assertEquals(-1,DistantMesh.records(water.flip(),4).ranges(view(0),4,0,5,-20,new int[1],new int[1]));
    }

    @Test void recordFormatRefusesMalformedInput() {
        var b=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
        assertNull(DistantMesh.records(null,4));
        assertNull(DistantMesh.records(b,8));
        assertNull(DistantMesh.records(b,3));
        records(b,7,0,0,0,0,1,1,0,1);
        assertNull(DistantMesh.records(b.flip(),4));
        b.put(29,(byte)3).put(30,(byte)20);
        assertNull(DistantMesh.records(b,4));
    }

    @Test void frontFacingLodBoxesSurviveScaleRotationAndClipping() {
        var rng=new java.util.Random(0x350);
        int[] axes={1,1,2,2,0,0};
        for(int dir=0;dir<6;dir++) for(int level=0;level<=6;level++) {
            for(int sample=0;sample<32;sample++) {
                int x=rng.nextInt(64),y=rng.nextInt(320),z=rng.nextInt(64);
                int w=1+rng.nextInt(64),h=1+rng.nextInt(32);
                int axis=axes[dir], scale=1<<level;
                var b=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
                records(b,dir,level,x,y,z,w,h,0,1);
                var m=DistantMesh.records(b.flip(),4);
                float[] center={x*scale,y,z*scale};
                if(axis==0) { center[2]+=w*scale*.5f;center[1]+=h*.5f; }
                if(axis==1) { center[0]+=w*scale*.5f;center[2]+=h*scale*.5f; }
                if(axis==2) { center[0]+=w*scale*.5f;center[1]+=h*.5f; }
                var target=new org.joml.Vector3f(rng.nextFloat()*2-1,rng.nextFloat()*2-1,rng.nextFloat()*2-1);
                target.setComponent(axis,dir%2==0?1:-1).normalize().mul(64+rng.nextInt(3000));
                var up=axis==1 ? new org.joml.Vector3f(0,0,1) : new org.joml.Vector3f(0,1,0);
                var view=new DistantMesh.View();
                assertTrue(view.setup(new Matrix4f().perspective(.85f,1.8f,.1f,8000f)
                    .lookAt(new org.joml.Vector3f(),target,up).get(new float[16]),target.length()-1,2560,1385));
                assertEquals(-1,m.ranges(view,4,target.x-center[0],target.y-center[1],
                        target.z-center[2],new int[1],new int[1]));
            }
        }
    }

    private static void plane(ByteBuffer b,int z,boolean reverse,int count) {
        for(int i=0;i<count;i++) for(int k=0;k<4;k++) {
            int v=reverse ? (4-k)%4 : k;
            b.putShort((short)(v==1 || v==2 ? 10 : 0)).putShort((short)(v>=2 ? 10 : 0)).putShort((short)z)
                .putShort((short)0).putLong(0);
        }
    }

    private static DistantMesh.View view(float clip) {
        var v=new DistantMesh.View();
        assertTrue(v.setup(new Matrix4f().perspective(1.2f,1.6f,.1f,4000).get(new float[16]),clip,2560,1385));
        return v;
    }

    @Test void rejectBackFacesWithoutReorderingOrEatingTail() {
        var data=ByteBuffer.allocate(64*519).order(ByteOrder.nativeOrder());
        plane(data,20,false,256);
        plane(data,40,true,256);
        plane(data,80,false,7);
        data.flip();
        var mesh=DistantMesh.build(data,519*4);
        int[] first=new int[2],counts=new int[2];
        assertEquals(2,mesh.ranges(view(0),519*4,-5,-5,-160,first,counts));
        assertArrayEquals(new int[]{0,512},first);
        assertArrayEquals(new int[]{256,7},counts);
        assertEquals(0,data.position());
        assertEquals(0,mesh.ranges(view(200),519*4,-5,-5,-160,first,counts));
        assertEquals(0,mesh.ranges(view(0),519*4,-5,-5,80,first,counts));
        assertEquals(-1,mesh.ranges(view(0),518*4,-5,-5,-160,first,counts));
        assertEquals(-1,mesh.ranges(view(0),519*4,-5,-5,-160,new int[1],counts));
    }

    @Test void cachedDrawsDependOnViewClipAndExactOffset() {
        var b=ByteBuffer.allocate(64*513).order(ByteOrder.nativeOrder());
        plane(b,10,false,256);
        plane(b,50,true,256);
        plane(b,90,false,1);
        var mesh=DistantMesh.build(b.flip(),513*4);
        var view=new DistantMesh.View();
        int[] first=new int[4],counts=new int[4];
        float[] p=new Matrix4f().perspective(1.1f,1.6f,.2f,3000).get(new float[16]);
        for(int pass=0;pass<3;pass++) {
            java.util.Arrays.fill(first,-99);
            java.util.Arrays.fill(counts,-99);
            assertTrue(view.setup(p,0,2560,1385));
            assertEquals(2,mesh.ranges(view,513*4,0,0,-200,first,counts));
            assertEquals(512,first[1]);
            assertEquals(1,counts[1]);
        }
        assertEquals(0,mesh.ranges(view,513*4,900,0,-200,first,counts));
        assertEquals(2,mesh.ranges(view,513*4,0,0,-200,first,counts));
        assertTrue(view.setup(p,500,2560,1385));
        assertEquals(0,mesh.ranges(view,513*4,0,0,-200,first,counts));
        new Matrix4f().set(p).rotateY((float)Math.PI).get(p);
        assertTrue(view.setup(p,0,2560,1385));
        assertEquals(0,mesh.ranges(view,513*4,0,0,-200,first,counts));
        assertEquals(1,mesh.ranges(view,513*4,0,0,200,first,counts));
        assertEquals(256,first[0]);
        assertEquals(256,counts[0]);
    }

    @Test void allSixFacesAndCameraRotationsKeepFrontWinding() {
        for(int axis=0;axis<3;axis++) for(int sign:new int[]{-1,1}) {
            var b=ByteBuffer.allocate(64).order(ByteOrder.nativeOrder());
            for(int i=0;i<4;i++) {
                int k=sign>0 ? i : (4-i)%4;
                int[] point={5,5,5};
                point[(axis+1)%3]=k==1 || k==2 ? 10 : 0;
                point[(axis+2)%3]=k>=2 ? 10 : 0;
                for(int v:point) b.putShort((short)v);
                b.putShort((short)0).putLong(0);
            }
            var mesh=DistantMesh.build(b.flip(),4);
            var view=new DistantMesh.View();
            for(int side:new int[]{1,-1}) {
                var off=new org.joml.Vector3f().setComponent(axis,side*100);
                var up=axis==1 ? new org.joml.Vector3f(0,0,1) : new org.joml.Vector3f(0,1,0);
                assertTrue(view.setup(new Matrix4f().perspective(1.2f,1.8f,.1f,4000f)
                    .lookAt(new org.joml.Vector3f(),off,up).get(new float[16]),1,2560,1385));
                assertEquals(side==sign ? 0 : -1,
                    mesh.ranges(view,4,off.x-5,off.y-5,off.z-5,new int[4],new int[4]));
            }
        }
    }

    @Test void nonPlanarMicroOffsetsDoNotQualifyForBackfaceRejection() {
        var b=ByteBuffer.allocate(64).order(ByteOrder.nativeOrder());
        plane(b,10,true,1);
        b.putShort(6,(short)0x1000);
        var mesh=DistantMesh.build(b.flip(),4);
        assertEquals(-1,mesh.ranges(view(0),4,0,0,-200,new int[4],new int[4]));
    }

    @Test void uncertainBoundsReturnToDh() {
        var data=ByteBuffer.allocate(128).order(ByteOrder.nativeOrder());
        plane(data,1,true,1);
        plane(data,0,false,1);
        data.flip();
        int[] scratch=new int[3];
        assertNull(DistantMesh.build(data,4));
        assertFalse(new DistantMesh.View().setup(new Matrix4f().get(new float[16]),0,2560,1385));
        var mesh=DistantMesh.build(data,8);
        assertEquals(-1,mesh.ranges(view(0),8,-5,-5,-300,scratch,scratch));
        assertEquals(-1,mesh.ranges(view(0),8,Float.NaN,0,-300,scratch,scratch));
        assertEquals(-1,mesh.ranges(view(300),8,-5,-5,-300,scratch,scratch));
    }
}
