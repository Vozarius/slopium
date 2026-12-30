package dev.slopium.smoke;

import com.mojang.logging.LogUtils;
import dev.slopium.client.Slopium;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Exercise the original FULL chunk promotion path, including a real integrated server reload. */
final class SmokeTickerWorld {
    private final long start = System.currentTimeMillis();
    private final String name = "binding-" + start;
    private BlockPos pos;
    private int phase, ticks;
    SmokeTickerWorld() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (System.currentTimeMillis() - start > 360_000)
            throw new AssertionError("Binding test timeout " + phase + " " + mc.screen);
        mc.setWindowActive(true);
        if (mc.getOverlay() != null) return;
        if (phase == 0 && mc.screen instanceof TitleScreen) {
            var root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            boolean ec = root.endsWith("run/smoke-ec38") || root.endsWith("run/smoke-ecLegacy38");
            if ((!ec && !root.endsWith("run/smoke-create38")) || !Slopium.createAvailable()
                    || ec != Slopium.createTickIntegrationAvailable()
                    || java.nio.file.Files.exists(root.resolve("saves").resolve(name)))
                throw new AssertionError("Unexpected binding fixture " + Slopium.modules());
            try {
                SmokeTickChecks.run(Class.forName("net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity"));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            phase = 1;
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(4);
            mc.options.simulationDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel(name,
                new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                    new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(42,false,false),
                r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (phase == 3 && mc.screen instanceof TitleScreen) {
            phase = 4;
            mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Reload failed"); });
            return;
        }
        if (mc.level == null || mc.player == null || mc.screen != null || mc.getSingleplayerServer() == null) return;
        var shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft"));
        if (phase == 1) {
            var server = mc.getSingleplayerServer();
            if (!name.equals(server.getWorldData().getLevelName())) throw new AssertionError("Wrong world");
            pos = mc.player.blockPosition().above(5);
            server.execute(() -> server.overworld().setBlockAndUpdate(pos, shaft.defaultBlockState()));
            phase = 2;
        }
        if (pos == null || !mc.level.getBlockState(pos).is(shaft) || mc.level.getBlockEntity(pos) == null || ++ticks < 30) return;
        if (phase == 2) {
            LogUtils.getLogger().info("SLOPIUM_SMOKE: placed Create shaft, saving {}", name);
            phase = 3;
            ticks = 0;
            mc.level.disconnect();
            mc.disconnect(new TitleScreen());
        } else if (phase == 4) {
            LogUtils.getLogger().info("SLOPIUM_SMOKE: FULL reload with Create shaft passed {}", Slopium.modules());
            phase = 5;
            mc.stop();
        }
    }
}
