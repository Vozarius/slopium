// Ported from Nvidium 0.3.0, Copyright cortex, LGPL-3.0-only. See THIRD_PARTY_NOTICES.md.
package dev.slopium.terrain.sodiumCompat;

import dev.slopium.terrain.Nvidium;
import dev.slopium.terrain.config.StatisticsLoggingLevel;
import dev.slopium.terrain.config.TranslucencySortingLevel;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderConstants;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderParser;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

public class ShaderLoader {
    public static String parse(ResourceLocation path) {
        return parse(path, shaderConstants -> {});
    }

    public static String parse(ResourceLocation path, Consumer<ShaderConstants.Builder> constantBuilder) {
        var builder = ShaderConstants.builder();
        if (Nvidium.IS_DEBUG) {
            builder.add("DEBUG");
        }

        for (int i = 1; i <= Nvidium.config.statistics_level.ordinal(); i++) {
            builder.add("STATISTICS_"+StatisticsLoggingLevel.values()[i].name());
        }


        for (int i = 1; i <= Nvidium.config.translucency_sorting_level.ordinal(); i++) {
            builder.add("TRANSLUCENCY_SORTING_"+TranslucencySortingLevel.values()[i].name());
        }

        if (Nvidium.config.render_fog) {
            builder.add("RENDER_FOG");
        }

        builder.add("TEXTURE_MAX_SCALE", String.valueOf(NvidiumCompactChunkVertex.TEXTURE_MAX_VALUE));
        constantBuilder.accept(builder);

        var resource=ResourceLocation.fromNamespaceAndPath(path.getNamespace(),"shaders/"+path.getPath());
        try(var in=net.minecraft.client.Minecraft.getInstance().getResourceManager().getResourceOrThrow(resource).open()){
            return ShaderParser.parseShader(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),builder.build()).src();
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
}
