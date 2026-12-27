package dev.slopium.smoke;
import dev.slopium.terrain.*;
import dev.slopium.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import java.util.*;
final class SmokeNvWorld {
    private int phase=-1,frames,check=-1;
    private long checkBegan,checkStarted,lastClientCheck;
    private volatile boolean checkReady;
    private boolean clientReady,failureInjected;
    private int dynamicStage;
    private volatile boolean dynamicReady;
    private long dynamicBegan,dynamicStarted;
    private int[] expected;
    private final List<Map<String,Object>> visibility=new ArrayList<>();
    public float yaw(){return check>=0&&check/2==5?180:check>=0&&check/2==4?65:0;}private long began,last;
    private java.util.concurrent.CompletableFuture<Void> reload;
    private boolean measuring,placing;private volatile boolean ready;
    private final List<Map<String,Object>> rows=new ArrayList<>();
    private final List<Double> times=new ArrayList<>();
    private final boolean[] nv={false,true,true,false};
    void frame(){try{run();}catch(Exception e){throw new AssertionError("NV world validation",e);}}
    private void run()throws Exception{
        var mc=Minecraft.getInstance();var c=SlopiumConfig.get();
        if(phase>=nv.length){validate();return;}
        if(!placing){
            placing=true;mc.getSingleplayerServer().execute(()->{
                var level=mc.getSingleplayerServer().overworld();
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,mc.getSingleplayerServer());level.setDayTime(6000);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(0,mc.getSingleplayerServer());
                for(int x=-64;x<64;x++)for(int z=24;z<152;z++){
                    level.setBlock(new BlockPos(x,300,z),Blocks.STONE.defaultBlockState(),2);
                    for(int y=301;y<333;y++)if(((x+y+z)&1)==0)level.setBlock(new BlockPos(x,y,z),Blocks.BRICKS.defaultBlockState(),2);
                }
                for(int x=-12;x<=12;x++)for(int y=301;y<313;y++)level.setBlock(new BlockPos(x,y,14),(x%4==0?Blocks.OAK_LEAVES:x%4==1?Blocks.GLASS:x%4==2?Blocks.AIR:Blocks.BRICKS).defaultBlockState(),3);
                for(int x=-10;x<=-6;x++)for(int y=301;y<=308;y++)for(int z=8;z<=12;z++)level.setBlock(new BlockPos(x,y,z),(x==-10||x==-6||y==301||y==308||z==8||z==12?Blocks.GLASS:Blocks.WATER).defaultBlockState(),2);
                var registry=net.minecraft.core.registries.BuiltInRegistries.BLOCK;
                var shaft=registry.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"));
                var gearbox=registry.get(net.minecraft.resources.ResourceLocation.parse("create:gearbox"));
                var press=registry.get(net.minecraft.resources.ResourceLocation.parse("create:mechanical_press"));
                for(int x=-24;x<=24;x+=2)for(int y=301;y<=311;y+=2)for(int z=18;z<=22;z+=2){
                    var block=(x+y+z)%3==0?shaft:(x+y+z)%3==1?gearbox:press;
                    level.setBlock(new BlockPos(x,y,z),block.defaultBlockState(),3);
                }
                ready=true;
            });return;
        }
        if(!ready)return;
        if(phase<0){
            c.enabled=true;c.diagnostics=!Boolean.getBoolean("slopium.nvNoDiagnostics");c.frameGenerationMode=dev.slopium.framegen.FrameGenerationMode.OFF;
            if(Boolean.getBoolean("slopium.nvValidationOnly")){phase=nv.length;check=0;startCheck();}
            else next();
            return;
        }
        if(reload!=null){if(!reload.isDone())return;reload.join();reload=null;began=System.nanoTime();}
        long now=System.nanoTime();
        if(!measuring){
            if(now-began<8_000_000_000L)return;
            if(!net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer.instance().isTerrainRenderComplete()&&now-began<90_000_000_000L)return;
            if(TerrainBackend.active()!=nv[phase])throw new AssertionError("Backend mismatch "+phase+": "+TerrainBackend.status());
            if(TerrainBackend.active()&&dev.slopium.visibility.SectionVisibility.active())throw new AssertionError("Duplicate section culling");
            measuring=true;began=last=now;frames=0;times.clear();return;
        }
        times.add((now-last)/1e6);last=now;frames++;
        if(now-began<6_000_000_000L)return;
        var sorted=times.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        var row=new LinkedHashMap<String,Object>();row.put("backend",nv[phase]?"NV":"Sodium");row.put("frames",frames);row.put("seconds",(now-began)/1e9);row.put("fps",frames/((now-began)/1e9));row.put("p50Ms",sorted[sorted.length/2]);row.put("p95Ms",sorted[(int)(sorted.length*.95)]);
        if(TerrainBackend.active()&&c.diagnostics){row.put("opaqueAndVisibilityGpuMs",TerrainBackend.renderer().opaqueTimer.milliseconds());row.put("translucentGpuMs",TerrainBackend.renderer().translucentTimer.milliseconds());row.put("visibilityGpuMs",TerrainBackend.renderer().getPipeline().visibilityTimer.milliseconds());}
        rows.add(row);com.mojang.logging.LogUtils.getLogger().info("NV_AB: {}",row);
        net.minecraft.client.Screenshot.grab(mc.gameDirectory,"nv-ab-"+phase+".png",mc.getMainRenderTarget(),m->{});
        next();
    }
    private void next()throws Exception{
        var mc=Minecraft.getInstance();if(++phase==nv.length){
            var file=Boolean.getBoolean("slopium.nvNoDiagnostics")?"nv-ab-no-diagnostics.json":"nv-ab.json";
            java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve(file),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(rows));
            if(Boolean.getBoolean("slopium.nvAbOnly")){mc.stop();return;}
            check=0;startCheck();return;
        }
        if(phase==2)reload=mc.reloadResourcePacks();
        SlopiumConfig.get().nvidiumTerrain=nv[phase];Slopium.refreshOptions(true,false,false);began=System.nanoTime();measuring=false;
    }
    private void startCheck(){
        var mc=Minecraft.getInstance();checkReady=false;clientReady=false;checkBegan=0;lastClientCheck=0;checkStarted=System.nanoTime();
        mc.getSingleplayerServer().execute(()->{
            setScene(mc.getSingleplayerServer().overworld(),check/2);
            checkReady=true;
        });
    }
    private static void setScene(net.minecraft.server.level.ServerLevel level,int scene){
        for(int x=-12;x<=12;x++)for(int y=301;y<313;y++)
            level.setBlock(new BlockPos(x,y,14),frontBlock(scene,x,y).defaultBlockState(),3);
        for(int z=15;z<=22;z++)for(int y=301;y<313;y++)
            level.setBlock(new BlockPos(12,y,z),(scene==3?Blocks.BRICKS:Blocks.AIR).defaultBlockState(),3);
    }
    private static net.minecraft.world.level.block.Block frontBlock(int scene,int x,int y){
        return scene==0?Blocks.BRICKS:scene==1?Blocks.GLASS:scene==2&&Math.abs(x)<4&&y<309?Blocks.AIR:scene==3&&x>0?Blocks.BRICKS:Blocks.GLASS;
    }
    private boolean clientHasScene(int scene){
        var level=Minecraft.getInstance().level;
        for(int x=-12;x<=12;x++)for(int y=301;y<313;y++)
            if(!level.getBlockState(new BlockPos(x,y,14)).is(frontBlock(scene,x,y)))return false;
        for(int z=15;z<=22;z++)for(int y=301;y<313;y++)
            if(!level.getBlockState(new BlockPos(12,y,z)).is(scene==3?Blocks.BRICKS:Blocks.AIR))return false;
        return true;
    }
    private void validate()throws Exception{
        var mc=Minecraft.getInstance();long now=System.nanoTime();
        if(check>=12){
            // While NV stays active, replace the wall twice without reloading either
            // renderer. Compare the rebuilt frame with the earlier stationary scenes.
            if(dynamicStage<4){
                int scene=dynamicStage<2?0:1;
                if((dynamicStage&1)==0){
                    if(!TerrainBackend.active())throw new AssertionError("NV unavailable during dynamic wall test");
                    dynamicReady=false;dynamicBegan=0;dynamicStarted=now;lastClientCheck=0;
                    mc.getSingleplayerServer().execute(()->{setScene(mc.getSingleplayerServer().overworld(),scene);dynamicReady=true;});
                    dynamicStage++;return;
                }
                if(now-dynamicStarted>60_000_000_000L)throw new AssertionError("Dynamic wall update timed out: "+scene);
                if(!dynamicReady||now-lastClientCheck<100_000_000L)return;
                lastClientCheck=now;if(!clientHasScene(scene))return;
                if(dynamicBegan==0){dynamicBegan=now;return;}
                if(now-dynamicBegan<4_000_000_000L||!net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer.instance().isTerrainRenderComplete())return;
                try(var input=java.nio.file.Files.newInputStream(mc.gameDirectory.toPath().resolve("screenshots/nv-visibility-"+(scene*2+1)+".png"));
                    var baseline=com.mojang.blaze3d.platform.NativeImage.read(input);
                    var shot=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    int different=0,total=0;
                    for(int y=0;y<Math.min(shot.getHeight(),430);y++)for(int x=0;x<shot.getWidth();x++){
                        if(y>300&&x>150&&x<850)continue;
                        int a=baseline.getPixelRGBA(x,y),b=shot.getPixelRGBA(x,y),delta=0;
                        for(int shift:new int[]{0,8,16})delta=Math.max(delta,Math.abs(((a>>>shift)&255)-((b>>>shift)&255)));
                        total++;if(delta>32)different++;
                    }
                    double fraction=different/(double)total;
                    com.mojang.logging.LogUtils.getLogger().info("NV_DYNAMIC: scene {} difference {}",scene,fraction);
                    if(fraction>.02)throw new AssertionError("NV stale after wall update: "+scene+" "+fraction);
                }
                dynamicStage++;return;
            }
            if(!failureInjected){failureInjected=true;SlopiumConfig.get().nvidiumTerrain=true;Slopium.refreshOptions(true,false,false);checkBegan=now;return;}
            if(now-checkBegan<4_000_000_000L)return;
            if(TerrainBackend.active()){
                com.mojang.logging.LogUtils.getLogger().info("NV_FALLBACK: requesting expected failure inside NV draw");
                SmokeFailure.failNextNvDraw=true;checkBegan=now;return;
            }
            if(!TerrainBackend.status().contains("failure"))throw new AssertionError("Injected failure did not select Sodium: "+TerrainBackend.status());
            if(now-checkBegan<4_000_000_000L||!net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer.instance().isTerrainRenderComplete())return;
            try(var input=java.nio.file.Files.newInputStream(mc.gameDirectory.toPath().resolve("screenshots/nv-visibility-3.png"));
                var baseline=com.mojang.blaze3d.platform.NativeImage.read(input);
                var shot=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                int different=0,total=0;
                for(int y=0;y<Math.min(shot.getHeight(),430);y++)for(int x=0;x<shot.getWidth();x++){
                    if(y>300&&x>150&&x<850)continue;
                    int a=baseline.getPixelRGBA(x,y),b=shot.getPixelRGBA(x,y),delta=0;
                    for(int shift:new int[]{0,8,16})delta=Math.max(delta,Math.abs(((a>>>shift)&255)-((b>>>shift)&255)));
                    total++;if(delta>32)different++;
                }
                double fraction=different/(double)total;
                if(fraction>.02)throw new AssertionError("Sodium image not restored after NV failure: "+fraction);
                com.mojang.logging.LogUtils.getLogger().info("NV_FALLBACK: Sodium image restored; difference {}",fraction);
            }
            mc.stop();return;
        }
        if(now-checkStarted>60_000_000_000L)throw new AssertionError("Scene did not reach client: "+check);
        if(!checkReady)return;
        if(!clientReady){
            if(now-lastClientCheck<100_000_000L)return;
            lastClientCheck=now;if(!clientHasScene(check/2))return;
            clientReady=true;
            SlopiumConfig.get().nvidiumTerrain=(check&1)==1;
            // Build each comparison from the same fully received client-side scene.
            Slopium.refreshOptions(true,false,false);checkBegan=now;return;
        }
        if(now-checkBegan<4_000_000_000L)return;
        if(!net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer.instance().isTerrainRenderComplete())return;
        boolean wantNv=(check&1)==1;
        if(TerrainBackend.active()!=wantNv)throw new AssertionError("Visibility backend mismatch: "+TerrainBackend.status());
        try(var shot=net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            int w=shot.getWidth(),h=shot.getHeight();var pixels=new int[w*h];for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=shot.getPixelRGBA(x,y);
            shot.writeToFile(mc.gameDirectory.toPath().resolve("screenshots/nv-visibility-"+check+".png"));
            if(!wantNv)expected=pixels;
            else{int different=0,total=0;long absolute=0;
                for(int y=0;y<Math.min(h,430);y++)for(int x=0;x<w;x++){
                    // Animated Create indicators/items are validated separately from terrain.
                    if(y>300&&x>150&&x<850)continue;
                    int a=expected[y*w+x],b=pixels[y*w+x],delta=0;for(int shift:new int[]{0,8,16})delta=Math.max(delta,Math.abs(((a>>>shift)&255)-((b>>>shift)&255)));
                    total++;absolute+=delta;if(delta>32)different++;
                }
                double fraction=different/(double)total;visibility.add(Map.of("scene",check/2,"differentPixelsOver32",fraction,"meanMaxChannelDelta",absolute/(double)total));
                com.mojang.logging.LogUtils.getLogger().info("NV_VISIBILITY: scene {} difference {}",check/2,fraction);
                if(fraction>.02)throw new AssertionError("Large terrain mismatch: scene="+check/2+" fraction="+fraction);
            }
        }
        if(++check==12){java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("nv-visibility.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(visibility));failureInjected=false;return;}
        startCheck();
    }

}
