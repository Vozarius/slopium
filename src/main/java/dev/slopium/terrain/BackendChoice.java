// Nvidium terrain source port and adaptations, LGPL-3.0. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain;
import java.util.Set;
public final class BackendChoice {
    public static final Set<String> REQUIRED=Set.of("GL_NV_mesh_shader","GL_NV_uniform_buffer_unified_memory","GL_NV_vertex_buffer_unified_memory",
        "GL_NV_representative_fragment_test","GL_NV_bindless_multi_draw_indirect","GL_NV_shader_buffer_load","GL_NV_gpu_shader5","GL_NV_bindless_texture",
        "GL_NV_fragment_shader_barycentric","GL_KHR_shader_subgroup");
    public static boolean supports(boolean gl45,Set<String> extensions){return gl45&&extensions.containsAll(REQUIRED);}
    public static String incompatibleReason(boolean glassPolicy, boolean shaderPipeline, boolean extendedVertices, boolean fabulous) {
        if (glassPolicy) return "glass section-culling policy";
        if (shaderPipeline) return "shader pipeline";
        if (extendedVertices) return "extended terrain vertex format";
        if (fabulous) return "Fabulous graphics";
        return null;
    }
    public static String select(boolean enabled,boolean failed,boolean extensions,boolean incompatible){
        if(!enabled)return "disabled";if(failed)return "previous initialization/render failure";
        if(!extensions)return "required NV/GL extensions missing";
        if(incompatible)return "extended vertex/shader pipeline";
        return "NV";
    }
}
