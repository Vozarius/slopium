// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.gl.buffers;


import dev.slopium.terrain.gl.GlObject;

import static org.lwjgl.opengl.ARBDirectStateAccess.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL44.GL_CLIENT_STORAGE_BIT;
import static org.lwjgl.opengl.GL44.GL_MAP_PERSISTENT_BIT;
import static org.lwjgl.opengl.NVShaderBufferLoad.*;

public class PersistentClientMappedBuffer extends GlObject implements IClientMappedBuffer {
    public final long addr;
    public final long size;

    public PersistentClientMappedBuffer(long size) {
        this(size,false);
    }
    public PersistentClientMappedBuffer(long size,boolean read){
        super(glCreateBuffers());this.size=size;
        int mode=read?GL_MAP_READ_BIT|org.lwjgl.opengl.GL44C.GL_MAP_COHERENT_BIT:GL_MAP_WRITE_BIT;
        glNamedBufferStorage(id,size,GL_MAP_PERSISTENT_BIT|GL_CLIENT_STORAGE_BIT|mode);
        addr=nglMapNamedBufferRange(id,0,size,GL_MAP_PERSISTENT_BIT|mode|(read?0:GL_MAP_UNSYNCHRONIZED_BIT|GL_MAP_FLUSH_EXPLICIT_BIT));
        if(addr==0)throw new IllegalStateException("NV persistent mapping failed");
    }

    @Override
    public long clientAddress() {
        return addr;
    }

    @Override
    public void delete() {
        super.free0();
        glUnmapNamedBuffer(id);
        glDeleteBuffers(id);
    }

    @Override
    public void free() {
        this.delete();
    }

    @Override
    public long getSize() {
        return size;
    }
}
