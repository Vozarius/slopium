package dev.slopium.smoke;

import com.mojang.logging.LogUtils;
import dev.slopium.client.Slopium;
import dev.slopium.client.SlopiumConfig;
import dev.slopium.light.LightIndexControl;
import dev.slopium.visibility.CreateState;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.OptionPage;
import net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Not included in the release JAR. Opens the actual Sodium page and exits. */
@Mod(value = "slopium_smoke", dist = Dist.CLIENT)
public final class SlopiumSmoke {
    private final long shotId=System.currentTimeMillis();
    private net.minecraft.client.gui.screens.Screen testedPage;
    private int frames, pageIndex, pageCount, capturedPages;
    private boolean opened, captured, languageRequested, background, shaderTest;

    public SlopiumSmoke() {
        if (Boolean.getBoolean("slopium.bindingSmoke")) { new SmokeTickerWorld(); return; }
        if(Boolean.getBoolean("slopium.worldSmoke")){new SmokeWorldFrames();return;}
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private void tick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (Boolean.getBoolean("slopium.optimizationSmoke") && !background) {
            org.lwjgl.glfw.GLFW.glfwHideWindow(client.getWindow().getWindow());
            background = true;
        }
        if (background) {
            client.noRender = false;
            client.setWindowActive(true);
        }
        if (opened || !(client.screen instanceof TitleScreen)) return;
        if(Boolean.getBoolean("slopium.englishSmoke")&&!languageRequested){
            languageRequested=true;client.getLanguageManager().setSelected("en_us");client.options.languageCode="en_us";client.reloadResourcePacks();return;
        }
        if(client.getOverlay()!=null)return;
        var options = ConfigManager.CONFIG.getModOptions().stream()
            .filter(mod -> mod.configId().equals("slopium")).findFirst().orElseThrow();
        pageCount = options.pages().size();
        shaderTest=Slopium.loaded("iris");
        pageIndex = shaderTest ? 0 : pageCount - 1;
        if (pageCount != (shaderTest ? 6 : Slopium.loaded("create") ? 7 : Slopium.loaded("flywheel") ? 5 : 4))
            throw new IllegalStateException("Missing Slopium pages");
        if (shaderTest) {
            try {
                SmokeTickChecks.run(Class.forName("net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity"));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            SmokeOptionsChecks.iris();
        }
        else validateOptionalMixins();
        showPage(client);
        opened = true;
        LogUtils.getLogger().info("SLOPIUM_SMOKE: options registered; actual Sodium page opened");
    }

    private void showPage(Minecraft client) {
        var options = ConfigManager.CONFIG.getModOptions().stream()
            .filter(mod -> mod.configId().equals("slopium")).findFirst().orElseThrow();
        client.setScreen(VideoSettingsScreen.createScreen(client.screen, (OptionPage) options.pages().get(pageIndex)));
        testedPage=client.screen;
        // Reese replaces createScreen and ignores Sodium's initial-page argument.
        if (Slopium.loaded("reeses_sodium_options")) {
            try {
                Object frame = client.screen.getClass().getMethod("rso$getTabFrame").invoke(client.screen);
                var tabs = (java.util.List<?>) frame.getClass().getMethod("getTabs").invoke(frame);
                Object selected = tabs.stream().filter(tab -> {
                    try { return tab.getClass().getMethod("getPage").invoke(tab) == options.pages().get(pageIndex); }
                    catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                }).findFirst().orElseThrow();
                frame.getClass().getMethod("setTab", java.util.Optional.class).invoke(frame, java.util.Optional.of(selected));
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        SmokeOptionsChecks.value("enabled",true);
        if (!shaderTest && pageIndex == pageCount-1) {
            SmokeOptionsChecks.value("frame_generation_mode",dev.slopium.framegen.FrameGenerationMode.FSR);
            SmokeOptionsChecks.value("frame_generation_multiplier",32);
            SmokeOptionsChecks.value("frame_generation_mark",true);
        }
    }

    private static void validateOptionalMixins() {
        try {
            SmokeGpuSectionChecks.run();
            SmokeTickChecks.run(Class.forName("net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity"));
            SmokeBreakingChecks.run();
            SmokeExperimentChecks.run();
            SmokeBudgetChecks.run();
            if(Slopium.loaded("create"))SmokeCleanColorChecks.run();
            SmokeRadicalChecks.run();
            SmokeTargetedChecks.run();
            SmokeWallChecks.run();
            SmokeParticleOcclusionChecks.run();
            SmokeOptionsChecks.run();
            SmokeFrameGenerationChecks.run();
            if(!Boolean.getBoolean("slopium.optimizationSmoke"))SmokeFrameLifecycleChecks.run();
            if (Slopium.loaded("sodiumdynamiclights")) {
                Object lights = Class.forName("toni.sodiumdynamiclights.SodiumDynamicLights").getMethod("get").invoke(null);
                if (!(lights instanceof LightIndexControl)) throw new AssertionError("Light mixin missing");
                ((LightIndexControl) lights).slopium$clearCaches();
                SmokeLightChecks.run(lights);
            }
            if (Slopium.loaded("create") && !CreateState.class.isAssignableFrom(
                Class.forName("com.simibubi.create.foundation.blockEntity.SmartBlockEntity"))) {
                throw new AssertionError("Create state mixin missing");
            }
            if (Slopium.loaded("createdynlight")) {
                String base = "top.leonx.dynlight.";
                Class<?> handler;
                try { handler = Class.forName(base + "sodium.ContraptionEntityEventHandler"); }
                catch (ClassNotFoundException absent) { handler = Class.forName(base + "lamb.ContraptionEntityEventHandler"); }
                var tick = handler.getMethod("onTick", net.minecraft.world.level.Level.class);
                var state = handler.getDeclaredField("lastDynamicLightEnabled");
                state.setAccessible(true);
                var config = SlopiumConfig.get();
                boolean enabled = config.enabled, createLight = config.createLight;
                try {
                    config.enabled = true;
                    config.createLight = false;
                    tick.invoke(null, new Object[]{null});
                    if (state.getBoolean(null)) throw new AssertionError("Light toggle failed to disable source handler");
                    config.createLight = true;
                    tick.invoke(null, new Object[]{null});
                    if (!state.getBoolean(null)) throw new AssertionError("Light toggle failed to restore source handler");
                } finally { config.enabled = enabled; config.createLight = createLight; }
                if (Slopium.loaded("sable")) Class.forName(base + "sodium.sable.SableSubLevelEventHandler");
            }
            LogUtils.getLogger().info("SLOPIUM_SMOKE: mixin targets loaded; available light adapters verified");
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void frame(RenderFrameEvent.Post event) {
        if (!opened || captured || Minecraft.getInstance().getOverlay() != null || ++frames < 60) return;
        captured = true;
        Minecraft client = Minecraft.getInstance();
        // The isolated pack can open the DH update prompt over the first page.
        // Return to the test page without performing any update or changing DH options.
        if (capturedPages==0 && client.screen!=null && client.screen.getClass().getName()
                .equals("com.seibel.distanthorizons.common.wrappers.gui.updater.UpdateModScreen_neoforge")) {
            client.setScreen(testedPage);
            showPage(client);
            frames=0; captured=false;
            return;
        }
        if(capturedPages==0&&pageIndex==pageCount-1)SmokeNumberRouting.run();
        Screenshot.grab(client.gameDirectory, "beta38-"+shotId+"-"+capturedPages+".png", client.getMainRenderTarget(), message -> {
            LogUtils.getLogger().info("SLOPIUM_SMOKE: screenshot saved; success");
            client.execute(() -> {
                if (shaderTest) {
                    if (++capturedPages==pageCount) { client.stop(); return; }
                    pageIndex++;
                    showPage(client); frames=0; captured=false;
                    return;
                }
                if (++capturedPages == pageCount+1) {
                    client.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0);
                    if(client.screen instanceof dev.slopium.client.NumberEntryScreen||!SmokeOptionsChecks.option("frame_generation_input").getValidatedValue().equals(2))throw new AssertionError("Numeric entry lost value on return to actual options screen");
                    client.setScreen(new dev.slopium.client.ProcessedBlocksScreen(client.screen));
                    ((net.minecraft.client.gui.components.EditBox)client.screen.children().stream().filter(x->x instanceof net.minecraft.client.gui.components.EditBox).findFirst().orElseThrow()).setValue("chain");
                    frames=0;captured=false;return;
                }
                if(capturedPages==pageCount+3){client.screen.onClose();client.stop();return;}
                if(capturedPages==pageCount+2){
                    client.screen.onClose();
                    var button=(net.caffeinemc.mods.sodium.client.config.structure.ExternalButtonOption)ConfigManager.CONFIG.getOption(net.minecraft.resources.ResourceLocation.parse("slopium:performance_analysis"));
                    button.getCurrentScreenConsumer().accept(client.screen);
                    if(!(client.screen instanceof dev.slopium.benchmark.AnalysisScreen))throw new AssertionError("Analyzer button did not open screen");
                    frames=0;captured=false;return;
                }
                if(capturedPages==pageCount){
                    SmokeOptionsChecks.value("frame_generation_mode",dev.slopium.framegen.FrameGenerationMode.SIMPLE);
                    var option=(net.caffeinemc.mods.sodium.client.config.structure.IntegerOption)SmokeOptionsChecks.option("frame_generation_input");
                    client.setScreen(new dev.slopium.client.NumberEntryScreen(client.screen,option));
                    ((net.minecraft.client.gui.components.EditBox)client.screen.children().stream().filter(x->x instanceof net.minecraft.client.gui.components.EditBox).findFirst().orElseThrow()).setValue("2");
                    frames=0;captured=false;return;
                }
                pageIndex = (pageIndex + 1) % pageCount;
                showPage(client); frames = 0; captured = false;
            });
        });
    }
}
