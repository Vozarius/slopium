package dev.slopium.smoke;

import dev.slopium.client.*;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Tests real registered Sodium controls and unsaved dependency updates. Does not write config files. */
@SuppressWarnings({"rawtypes","unchecked"})
final class SmokeOptionsChecks {
    static StatefulOption option(String key) {
        return (StatefulOption)ConfigManager.CONFIG.getOption(ResourceLocation.fromNamespaceAndPath("slopium",key));
    }
    static void value(String key,Object v){option(key).modifyValue(v);}
    static Object enumValue(String key,String name){
        return Enum.valueOf(((Enum)option(key).getBinding().load()).getDeclaringClass(),name);
    }
    static void iris() {
        var mod=ConfigManager.CONFIG.getModOptions().stream().filter(m->m.configId().equals("slopium")).findFirst().orElseThrow();
        var ids=new HashSet<String>();
        try {
            var id=Option.class.getDeclaredField("id");
            id.setAccessible(true);
            for (var page:mod.pages()) for(var group:((OptionPage)page).groups()) for(var option:group.options()) {
                var key=((ResourceLocation)id.get(option)).getPath();
                if(!ids.add(key) ||
                        Set.of("profiles","nv_terrain","gpu_glass_culling","visible_sections").contains(key))
                    throw new AssertionError("Unavailable or duplicate option "+key);
                if(option.getName().getString().startsWith("slopium.") || option.getTooltip().getString().startsWith("slopium."))
                    throw new AssertionError("Missing translation "+key);
            }
            var dh=Class.forName("dev.slopium.client.Telemetry$DistantSettings").getDeclaredMethod("snapshot");
            dh.setAccessible(true);
            com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: DH runtime config {}",dh.invoke(null));
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
        if (!ids.contains("frame_generation_parallel")) throw new AssertionError("Missing presenter");
        value("frame_generation_mode",enumValue("frame_generation_mode","SIMPLE"));
        if (!option("frame_generation_parallel").isEnabled()) throw new AssertionError("Presenter unavailable");
        value("frame_generation_mode",enumValue("frame_generation_mode","OFF"));
        if (option("frame_generation_parallel").isEnabled()) throw new AssertionError("Presenter active with FG off");
        for(String key:List.of("frame_generation_mode","create_visual_budget","create_tick_bank","panel_lod","particles_per_tick","particle_space","distant_geometry","indexed_lighting","budget_xaero_writer"))
            if(!ids.contains(key) || !option(key).isEnabled()) throw new AssertionError("Missing default control "+key);
        if (dev.slopium.visibility.DistantWall.backend() == dev.slopium.compat.IntegrationPolicy.Terrain.WALL_AND_RECORDS) {
            value("camera_culling", false);
            if (!option("distant_geometry").isEnabled()) throw new AssertionError("DH records depend on camera culling");
            value("camera_culling", true);
            if (!option("distant_geometry").isEnabled()) throw new AssertionError("DH control disabled");
        }
        com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: Iris compatible controls passed ({} controls)",ids.size());
    }

    static void run()throws ReflectiveOperationException {
        var c=SlopiumConfig.get();var saved=new HashMap<java.lang.reflect.Field,Object>();
        for(var f:SlopiumConfig.class.getFields())saved.put(f,f.get(c));
        try {
            var render=(IntegerOption)ConfigManager.CONFIG.getOption(ResourceLocation.parse("sodium:general.render_distance"));
            render.modifyValue(12);value("enabled",true);value("visible_sections",true);
            value("gpu_glass_culling",false);
            if(option("visible_sections").isEnabled()||option("minimum_sections").isEnabled())throw new AssertionError("Inactive GPU pass");
            value("gpu_glass_culling",true);
            var minimum=(IntegerOption)option("minimum_sections");
            if(minimum.getSteppedValidator().max()!=11||!minimum.isEnabled())throw new AssertionError("Section range is not bound to pending view distance");
            minimum.modifyValue(11);render.modifyValue(5);
            if(minimum.getSteppedValidator().max()!=4||minimum.getValidatedValue()>4)throw new AssertionError("Reduced view distance did not clamp sections");
            minimum.modifyValue(0);if(minimum.getValidatedValue()!=0)throw new AssertionError("Zero section radius rejected");
            value("visible_sections",false);if(minimum.isEnabled()||option("section_obstacles").isEnabled())throw new AssertionError("Section child controls remain enabled");
            ConfigManager.CONFIG.resetAllOptionsFromBindings();
            var mod=ConfigManager.CONFIG.getModOptions().stream().filter(m->m.configId().equals("slopium")).findFirst().orElseThrow();
            var ids=new HashSet<Object>();var id=Option.class.getDeclaredField("id");id.setAccessible(true);
            for(var page:mod.pages())for(var group:((OptionPage)page).groups())for(var o:group.options()){
                if(!ids.add(id.get(o)))throw new AssertionError("Duplicate UI option "+id.get(o));
                if(o.getName().getString().startsWith("slopium.") || o.getTooltip().getString().startsWith("slopium."))throw new AssertionError("Missing translation "+id.get(o));
            }
            value("frame_generation_low_latency",false);value("enabled",true);value("particle_visibility",enumValue("particle_visibility","OFF"));value("particle_range",false);
            value("frame_generation_mode",enumValue("frame_generation_mode","OFF"));
            if(option("frame_generation_target").isEnabled()||option("frame_generation_input").isEnabled()||option("frame_generation_fast").isEnabled())throw new AssertionError("Inactive FG target enabled");
            value("frame_generation_mode",enumValue("frame_generation_mode","SIMPLE"));
            if(!option("frame_generation_input").isEnabled()||!option("frame_generation_fast").isEnabled())throw new AssertionError("Simple controls disabled");
            if(!option("frame_generation_grid").isEnabled()||option("frame_generation_cell").isEnabled()||option("frame_generation_fsr_debug").isEnabled())throw new AssertionError("Simple FG controls conflict");
            value("frame_generation_parallel",true);
            if(option("frame_generation_grid").isEnabled()||option("frame_generation_fast").isEnabled()||!option("frame_generation_cell").isEnabled())throw new AssertionError("Parallel controls conflict");
            value("frame_generation_parallel",false);
            value("frame_generation_mode",enumValue("frame_generation_mode","FSR"));
            value("frame_generation_parallel",true);
            if(!option("frame_generation_parallel").isEnabled()||!option("frame_generation_refinement").isEnabled()||!option("frame_generation_protect").isEnabled())throw new AssertionError("Parallel FSR quality unavailable");
            exactNumbers();
            value("frame_generation_parallel",false);
            if(!option("frame_generation_input").isEnabled())throw new AssertionError("FSR input cap disabled");
            value("frame_generation_multiplier",2);
            if(option("frame_generation_cell").isEnabled()||!option("frame_generation_fsr_debug").isEnabled())throw new AssertionError("FSR controls conflict");
            value("frame_generation_multiplier",32);
            if(!option("frame_generation_cell").isEnabled()||!option("frame_generation_multiplier").isEnabled())throw new AssertionError("FSR hybrid controls disabled");
            value("frame_generation_multiplier",2);
            value("frame_generation_amortize",true);
            if(option("frame_generation_multiplier").isEnabled()||!option("frame_generation_cell").isEnabled()||!option("frame_generation_input").isEnabled())throw new AssertionError("Adaptive FSR controls conflict");
            value("frame_generation_mode",enumValue("frame_generation_mode","SIMPLE"));
            if(!option("frame_generation_amortize").isEnabled()||option("frame_generation_multiplier").isEnabled())throw new AssertionError("Adaptive Simple controls conflict");
            value("frame_generation_amortize",false);
            if(!option("frame_generation_multiplier").isEnabled())throw new AssertionError("Manual multiplier did not restore");
            value("frame_generation_mode",enumValue("frame_generation_mode","OFF"));
            if(option("frame_generation_amortize").isEnabled())throw new AssertionError("Inactive amortization enabled");
            if(option("frame_generation_multiplier").isEnabled()||option("frame_generation_mark").isEnabled())throw new AssertionError("Inactive FG multiplier/marker enabled");
            if(option("particle_render_distance").isEnabled())throw new AssertionError("Inactive radius enabled");
            value("particle_budget",false);
            if(option("particles_per_tick").isEnabled()) throw new AssertionError("Particle budget controls conflict");
            value("particle_budget",true);
            if(!option("particles_per_tick").isEnabled()) throw new AssertionError("Particle rate unavailable");
            value("particle_range",true);
            if(!option("particle_render_distance").isEnabled())throw new AssertionError("Radius did not react to unsaved toggle");
            value("particle_visibility",enumValue("particle_visibility","ALL"));
            if(option("particle_render_distance").isEnabled() || !option("particle_visibility").isEnabled())throw new AssertionError("Full cut did not override particle controls");
            value("particle_visibility",enumValue("particle_visibility","OFF"));
            if(!option("particle_visibility").isEnabled())throw new AssertionError("Particle controls did not restore");
            for(String wall:List.of("particle_visibility","create_visibility","flywheel_visibility","animation_visibility")){
                if(!Slopium.loaded("create") && !Slopium.loaded("flywheel") && !wall.equals("particle_visibility"))continue;
                option(wall).getBinding().save(enumValue(wall,"ALL"));
                if(!option(wall).getBinding().load().toString().equals("ALL"))throw new AssertionError("Full mode migration failed");
                option(wall).getBinding().save(enumValue(wall,"ANY"));
                if(!option(wall).getBinding().load().toString().equals("ANY"))throw new AssertionError("Combined any-block setting failed");
                option(wall).getBinding().save(enumValue(wall,"OFF"));
                if(!option(wall).getBinding().load().toString().equals("OFF"))throw new AssertionError("Combined off setting failed");
            }
            if(Slopium.loaded("create")){
                value("block_models",enumValue("block_models","SHOW"));
                value("city_cadence",true);value("create_tick_interval",20);
                value("create_tick_mode",enumValue("create_tick_mode","DISTANCE"));
                if(!option("create_tick_distance").isEnabled() || option("hidden_grace").isEnabled())throw new AssertionError("Distance controls conflict");
                c.throttleHiddenCreate=true;c.occludeCreateTicks=true;c.distanceCreateTicks=true;
                option("create_tick_mode").getBinding().save(enumValue("create_tick_mode","DISTANCE"));
                if(c.occludeCreateTicks || c.throttleHiddenCreate || !c.distanceCreateTicks)throw new AssertionError("Competing tick flags not cleared");
                value("create_tick_mode",enumValue("create_tick_mode","ANY"));
                if(option("create_tick_distance").isEnabled() || !option("hidden_grace").isEnabled())throw new AssertionError("Wall controls conflict");
                if(option("create_tick_bank").isEnabled() || option("city_cadence").isEnabled())throw new AssertionError("Distance controls in wall mode");
                value("city_cadence",true);value("create_tick_interval",20);
                value("create_tick_mode",enumValue("create_tick_mode","DISTANCE"));
                if(!option("create_tick_bank").isEnabled())throw new AssertionError("Ticker bank unavailable");
                for(String mode : List.of("INDEXED","NORMAL","BATCH","EARLY")) {
                    option("create_tick_bank").getBinding().save(enumValue("create_tick_bank",mode));
                    if(!option("create_tick_bank").getBinding().load().toString().equals(mode)
                        || c.linearTicks!=mode.equals("INDEXED") || c.batchCreateTicks==mode.equals("NORMAL")
                        || c.tickerBank!=(mode.equals("INDEXED") || mode.equals("EARLY"))) throw new AssertionError(mode);
                }
                value("city_cadence",false);
                if(!option("hidden_grace").isEnabled()) throw new AssertionError("Distance grace missing");
                value("animation_visibility",enumValue("animation_visibility","OPAQUE"));
                value("create_visuals",false);
                if(option("create_visual_budget").isEnabled()) throw new AssertionError("Inactive budget");
                value("create_visuals",true);
                if(!option("create_visual_budget").isEnabled()) throw new AssertionError("Budget unavailable");
                option("create_visual_budget").getBinding().save(350);
                if(c.createVisualBudgetUs!=350)throw new AssertionError("Lost user budget");
                value("factory_items",false);
                value("factory_connection_mode",enumValue("factory_connection_mode","SHOW"));
                if(option("panel_lod").isEnabled())throw new AssertionError("Inactive panel LOD");
                value("block_models",enumValue("block_models","SHOW"));value("factory_connection_mode",enumValue("factory_connection_mode","NEAR"));
                if(!option("factory_connection_distance").isEnabled())throw new AssertionError("Connection radius disabled");
                value("factory_connection_mode",enumValue("factory_connection_mode","HIDE"));
                if(option("factory_connection_distance").isEnabled())throw new AssertionError("Hidden connections still have active radius");
            }
            value("item_lod",true);value("item_impostors",true);
            value("item_range",true);value("item_render_distance",8);
            for(String key:List.of("item_lod_distance","item_impostor_distance"))
                if(((IntegerOption)option(key)).getSteppedValidator().max()!=7) throw new AssertionError("Unreachable item LOD "+key);
            value("item_render_distance",0);
            if(option("item_impostors").isEnabled()||option("item_lod_distance").isEnabled()) throw new AssertionError("Empty item range");
            value("item_range",false);
            if(!option("item_impostors").isEnabled()||((IntegerOption)option("item_lod_distance")).getSteppedValidator().max()!=512)
                throw new AssertionError("Item LOD range did not restore");
            value("block_models",enumValue("block_models","HIDE"));
            if((Slopium.loaded("create") && (option("create_visibility").isEnabled() || option("factory_items").isEnabled())) || option("be_render_distance").isEnabled())throw new AssertionError("Global model cut did not override controls");
            value("enabled",false);
            if(option("particle_visibility").isEnabled() || !option("enabled").isEnabled() || !option("diagnostics").isEnabled())throw new AssertionError("Global enable dependency failed");
            if(!option("frame_generation_mode").isEnabled())throw new AssertionError("FG disabled with optimizations");
            for(var mode:List.of("SIMPLE","FSR")){
                value("frame_generation_mode",enumValue("frame_generation_mode",mode));
                if(!option("frame_generation_input").isEnabled()||!option("frame_generation_parallel").isEnabled())throw new AssertionError("Standalone FG controls unavailable: "+mode);
            }
            com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: unique translated controls, unsaved dependencies, combined modes and diagnostic overrides passed ({} controls)",ids.size());
        } finally {
            for(var e:saved.entrySet())e.getKey().set(c,e.getValue());
            ConfigManager.CONFIG.resetAllOptionsFromBindings();
        }
    }
    private static void exactNumbers()throws ReflectiveOperationException {
        var mc=net.minecraft.client.Minecraft.getInstance();var parent=mc.screen;
        var o=(IntegerOption)option("frame_generation_input");
        var type=Class.forName("net.caffeinemc.mods.sodium.client.gui.options.control.SliderControl$SliderControlElement");
        var ctor=type.getDeclaredConstructors()[0];ctor.setAccessible(true);
        var list=new net.caffeinemc.mods.sodium.client.gui.options.control.AbstractOptionList(new net.caffeinemc.mods.sodium.client.util.Dim2i(0,0,500,200)){
            @Override public int getScrollAmount(){return 0;}
            @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float f){}
        };
        var element=(net.caffeinemc.mods.sodium.client.gui.options.control.ControlElement)ctor.newInstance(list,o,new net.caffeinemc.mods.sodium.client.util.Dim2i(10,10,400,20),null);
        Object bound=o.getBinding().load();
        if(!element.mouseClicked(20,20,1)||!(mc.screen instanceof NumberEntryScreen))throw new AssertionError("Right click did not open numeric entry");
        var screen=mc.screen;var edit=(net.minecraft.client.gui.components.EditBox)screen.children().stream().filter(x->x instanceof net.minecraft.client.gui.components.EditBox).findFirst().orElseThrow();
        edit.setValue("2");
        screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0);
        if(mc.screen!=parent||o.getValidatedValue()!=2||!o.getBinding().load().equals(bound))throw new AssertionError("Exact 2 FPS did not remain pending");
        element.mouseClicked(20,20,1);screen=mc.screen;
        edit=(net.minecraft.client.gui.components.EditBox)screen.children().stream().filter(x->x instanceof net.minecraft.client.gui.components.EditBox).findFirst().orElseThrow();
        edit.setValue("999");screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0);
        if(mc.screen!=screen||o.getValidatedValue()!=2)throw new AssertionError("Out of range value accepted");
        edit.setValue("3");screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE,0,0);
        if(mc.screen!=parent||o.getValidatedValue()!=2)throw new AssertionError("Cancel changed value");
        if(NumberEntryScreen.parse("2147483648",0,240,1)!=null||NumberEntryScreen.parse("-1",0,240,1)!=null||NumberEntryScreen.parse("11",0,240,10)!=null||NumberEntryScreen.parse("20",0,240,10)!=20)throw new AssertionError("Numeric validation");
        com.mojang.logging.LogUtils.getLogger().info("SLOPIUM_SMOKE: real slider right-click, exact 2 FPS, pending value, range/step checks and Escape passed");
    }
}
