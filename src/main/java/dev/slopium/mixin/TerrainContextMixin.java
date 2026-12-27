package dev.slopium.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import static org.lwjgl.glfw.GLFW.*;
/** NV task/mesh shaders need a modern context; failed creation retries vanilla's 3.2 request. */
@Mixin(com.mojang.blaze3d.platform.Window.class)
public abstract class TerrainContextMixin {
    @WrapOperation(method="<init>",at=@At(value="INVOKE",target="Lnet/neoforged/fml/loading/ImmediateWindowHandler;setupMinecraftWindow(Ljava/util/function/IntSupplier;Ljava/util/function/IntSupplier;Ljava/util/function/Supplier;Ljava/util/function/LongSupplier;)J"))
    private long slopium$modernContext(java.util.function.IntSupplier w,java.util.function.IntSupplier h,java.util.function.Supplier<String> title,java.util.function.LongSupplier monitor,Operation<Long> original){
        if(dev.slopium.client.SlopiumConfig.get().nvidiumTerrain&&!Boolean.getBoolean("slopium.forceSodium")){
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,6);
            try{long window=original.call(w,h,title,monitor);if(window!=0)return window;}catch(RuntimeException ex){com.mojang.logging.LogUtils.getLogger().warn("Modern GL context unavailable; retrying vanilla",ex);}
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        }
        return original.call(w,h,title,monitor);
    }
}
