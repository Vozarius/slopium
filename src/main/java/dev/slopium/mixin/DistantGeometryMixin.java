package dev.slopium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShaderProgram;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3f;
import com.seibel.distanthorizons.common.render.openGl.glObject.buffer.GLVertexBuffer;
import com.seibel.distanthorizons.lwjgl.ILWJGLService;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.visibility.DistantMesh;
import dev.slopium.visibility.DistantWall;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pinned to DH 3.3.3 and 3.5.0 NeoForge OpenGL, inside both original draw locks. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.render.openGl.terrain.GlDhTerrainShaderProgram_neoforge", remap=false)
abstract class DistantGeometryMixin {
    @Shadow public int uCombinedMatrix,uClipDistance,uViewWidth,uViewHeight,uEarthRadius,uMircoOffset;
    @Shadow public abstract int getId();
    @Unique private final DistantMesh.View slopium$view=new DistantMesh.View();
    @Unique private final int[] slopium$first=new int[32],slopium$counts=new int[32];
    @Unique private final float[] slopium$matrix=new float[16];
    @Unique private boolean slopium$check,slopium$active;
    @Unique private int slopium$runs=-1;
    @Unique private GLVertexBuffer slopium$batch;
    @Unique private float slopium$x,slopium$y,slopium$z;

    @Inject(method="render",at=@At("HEAD"),require=0)
    private void slopium$pass(CallbackInfo ci) {
        slopium$active=false;
        slopium$batch=null;
        slopium$runs=-1;
        var cfg=SlopiumConfig.get();
        slopium$check=cfg.enabled && cfg.distantGeometry && DistantWall.safeShaders();
    }

    @Unique private boolean slopium$setup() {
        int p=getId();
        if(p<=0 || GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM)!=p || !GL11C.glIsEnabled(GL11C.GL_CULL_FACE)
                || GL11C.glGetInteger(GL11C.GL_CULL_FACE_MODE)!=GL11C.GL_BACK
                || GL11C.glGetInteger(GL11C.GL_FRONT_FACE)!=GL11C.GL_CCW
                || Math.min(Math.min(uCombinedMatrix,uEarthRadius),Math.min(uMircoOffset,uClipDistance))<0
                || uViewWidth<0 || uViewHeight<0
                || !(Math.abs(GL20C.glGetUniformf(p,uMircoOffset))<=.011f)) return false;
        float radius=GL20C.glGetUniformf(p,uEarthRadius);
        if(Math.abs(radius)<=1) radius=0;
        else {
            if(!(radius>1) || DistantWall.backend()!=dev.slopium.compat.IntegrationPolicy.Terrain.WALL_AND_RECORDS) return false;
            int offset=GL20C.glGetUniformLocation(p,"uWorldYOffset");
            if(offset<0) return false;
            // Box Y is unsigned with at most one block of water corner drop.
            radius+=GL20C.glGetUniformf(p,offset)-4;
            if(!(radius>0)) return false;
        }
        GL20C.glGetUniformfv(p,uCombinedMatrix,slopium$matrix);
        slopium$view.screens(SlopiumConfig.get().terrainScreen && radius>0 && SlopiumConfig.get().cameraCulling);
        return slopium$view.setup(slopium$matrix,GL20C.glGetUniformf(p,uClipDistance),
            GL20C.glGetUniformf(p,uViewWidth),GL20C.glGetUniformf(p,uViewHeight),radius);
    }

    @WrapOperation(method="render",at=@At(value="INVOKE",target="Lcom/seibel/distanthorizons/api/interfaces/override/rendering/IDhApiShaderProgram;setModelOffsetPos(Lcom/seibel/distanthorizons/api/objects/math/DhApiVec3f;)V"),require=0)
    private void slopium$offset(IDhApiShaderProgram shader,DhApiVec3f pos,Operation<Void> original) {
        original.call(shader,pos);
        if((Object)this!=shader) { slopium$active=slopium$check=false; return; }
        if(slopium$check) {
            slopium$check=false;
            slopium$active=slopium$setup();
        }
        slopium$x=pos.x; slopium$y=pos.y; slopium$z=pos.z;
    }

    // Use DH's own empty-buffer branch. Its finally block releases both
    // read locks, and no VBO, index buffer or vertex attribute must be bound.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="render",at=@At(value="INVOKE",ordinal=0,target="Lcom/seibel/distanthorizons/common/render/openGl/glObject/buffer/GLVertexBuffer;getVertexCount()I"),require=0)
    private int slopium$checkBuffer(int vertices,@Local GLVertexBuffer vbo) {
        slopium$batch=null;
        if(vertices<=0 || !slopium$active || !(vbo instanceof DistantMesh.Source src)) return vertices;
        DistantMesh mesh=src.slopium$mesh();
        if(mesh==null) return vertices;
        slopium$runs=mesh.ranges(slopium$view,vertices,slopium$x,slopium$y,slopium$z,slopium$first,slopium$counts);
        if(slopium$runs>0) slopium$batch=vbo;
        return slopium$runs==0 ? 0 : vertices;
    }

    @Inject(method="render",at=@At("RETURN"),require=0)
    private void slopium$release(CallbackInfo ci) {
        slopium$batch=null;
        slopium$active=false;
    }

    @WrapOperation(method="render",at=@At(value="INVOKE",target="Lcom/seibel/distanthorizons/lwjgl/ILWJGLService;glDrawElements(IIII)V"),require=0)
    private void slopium$ranges(ILWJGLService service,int mode,int count,int type,int offset,
            Operation<Void> original,@Local GLVertexBuffer vbo) {
        if(slopium$active && mode==GL11C.GL_TRIANGLES && type==GL11C.GL_UNSIGNED_INT && offset==0 && count%6==0
                && vbo==slopium$batch) {
            int runs=slopium$runs;
            slopium$batch=null;
            if(runs==1) {
                original.call(service,mode,slopium$counts[0]*6,type,slopium$first[0]*24);
                return;
            }
            if(runs>1) {
                try(var stack=MemoryStack.stackPush()) {
                    var counts=stack.mallocInt(runs);
                    var offsets=stack.mallocPointer(runs);
                    for(int i=0;i<runs;i++) {
                        counts.put(i,slopium$counts[i]*6);
                        offsets.put(i,slopium$first[i]*24L);
                    }
                    GL14C.glMultiDrawElements(mode,counts,type,offsets);
                }
                return;
            }
        }
        original.call(service,mode,count,type,offset);
    }
}
