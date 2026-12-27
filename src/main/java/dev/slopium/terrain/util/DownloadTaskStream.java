// Adapted from Nvidium 0.3.0 (cortex), LGPL-3.0-only; see THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.util;
import dev.slopium.terrain.gl.*;
import dev.slopium.terrain.gl.buffers.*;
import java.util.ArrayDeque;
/** Fence-polled optional statistics readback, never CPU-waits or reads unfinished GPU copies. */
public final class DownloadTaskStream {
    public interface IDownloadFinishedCallback{void accept(long ptr);}
    private record Download(long addr,IDownloadFinishedCallback callback,GlFence fence){}
    private final SegmentedManager allocator=new SegmentedManager();
    private final PersistentClientMappedBuffer buffer;
    private final RenderDevice device;
    private final ArrayDeque<Download> pending=new ArrayDeque<>();
    public DownloadTaskStream(RenderDevice device,int frames,long size){this.device=device;allocator.setLimit(size);buffer=new PersistentClientMappedBuffer(size,true);TickableManager.register(this);}
    public void download(Buffer source,long offset,int size,IDownloadFinishedCallback callback){
        if(size==0||pending.size()>=64)return;
        long addr=allocator.alloc(size);if(addr==SegmentedManager.SIZE_LIMIT)return;
        device.copyBuffer(source,buffer,offset,addr,size);
        org.lwjgl.opengl.GL42C.glMemoryBarrier(org.lwjgl.opengl.GL44C.GL_CLIENT_MAPPED_BUFFER_BARRIER_BIT);
        pending.add(new Download(addr,callback,new GlFence()));
    }
    void tick(){while(!pending.isEmpty()&&pending.peek().fence.signaled()){
        var item=pending.remove();try{item.callback.accept(buffer.clientAddress()+item.addr);}finally{allocator.free(item.addr);item.fence.free();}
    }}
    public void delete(){TickableManager.remove(this);for(var item:pending)item.fence.free();pending.clear();buffer.delete();}
}
