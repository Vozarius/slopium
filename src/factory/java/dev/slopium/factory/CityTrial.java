package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.client.ClientCommandHandler;
import java.nio.file.*;
import java.util.*;

final class CityTrial {
    static final boolean heavy="export42".equals(System.getProperty("slopium.factoryMode"));
    static final String ROOT=heavy?"run/smoke-factory-export42":"run/smoke-factory-export39";
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    private record View(String name,double x,double y,double z,float yaw,float pitch) {}
    private final String trial=System.getProperty("slopium.cityTrial","release");
    private final View[] views=trial.equals("focus44") ? new View[]{
        new View("wall",5797.70,88,-3773.50,-90,0),
        new View("window",5797.70,88,-3771.50,-90,0),
        new View("panels",5792.5,88,-3759.5,-90,0),
        new View("city",5782.5,124,-3787.5,-27,15)
    } : heavy ? new View[]{
        new View("street",5782.5,87,-3787.5,0,-12),
        new View("roof",5782.5,124,-3787.5,-27,15),
        new View("panels",5792.5,88,-3759.5,-90,0)
    } : (trial.equals("warehouse") || trial.equals("queue41")) ? new View[]{new View("close",5792.5,88,-3759.5,-90,0),new View("near",5794.5,88,-3759.5,-90,0)} : trial.equals("room40") ? new View[]{
        new View("close",5792.5,88,-3759.5,-90,0),
        new View("near",5794.5,88,-3759.5,-90,0),
        new View("street",5782.5,87,-3787.5,0,-12)
    } : !trial.equals("draws") ? new View[]{
        new View("street",5782.5,87,-3787.5,0,-12),
        new View("close",5792.5,88,-3759.5,-90,0),
        new View("workshop",5853.5,91,-3654.5,180,17),
        new View("roof",5782.5,124,-3787.5,-27,15)
    } : new View[]{
        new View("street",5782.5,87,-3787.5,0,-12),
        new View("gauges",5786.5,88,-3759.5,-90,0),
        new View("belts",5845.5,89,-3734.5,180,10),
        new View("close",5792.5,88,-3759.5,-90,0)
    };
    private int phase;
    private long arrived, last, start, check;
    private boolean sent, ready, done;
    private final List<Double> times=new ArrayList<>();
    private int window;
    private int[] schedule(int phase) {
        return switch(trial) {
            case "dh","room40" -> phase%2==0 ? new int[]{0,1,1,0,1,0,0,1} : new int[]{1,0,0,1,0,1,1,0};
            case "queue41" -> new int[]{0,2,2,0,2,0,0,2};
            case "focus44" -> phase%2==0?new int[]{0,3,3,0,3,0}:new int[]{3,0,0,3,0,3};
            case "room44" -> new int[]{0,1,2,3,3,2,1,0};
            case "profile43" -> phase%2==0?new int[]{0,1,1,0}:new int[]{1,0,0,1};
            case "load42" -> new int[]{0,1,1,0,1,0,0,1};
            case "warehouse" -> new int[]{1,1,1,1};
            case "draws", "release" -> new int[]{1};
            default -> throw new AssertionError(trial);
        };
    }
    private final int[][] tests=java.util.stream.IntStream.range(0,views.length)
        .mapToObj(this::schedule).toArray(int[][]::new);
    private long startedQuads,startedSkipped;
    private long counter(String name) throws ReflectiveOperationException {
        return Class.forName("dev.slopium.visibility.DistantMesh").getField(name).getLong(null);
    }
    private void geometry(boolean on) throws Exception {
        var type=Class.forName("dev.slopium.client.SlopiumConfig");
        type.getField("distantGeometry").setBoolean(type.getMethod("get").invoke(null),on);
    }
    private long jumped;
    private static long jumps() throws Exception {
        return Class.forName("dev.slopium.visibility.TickIndex").getField("jumped").getLong(null);
    }
    private void configureWindow() throws Exception {
        if(trial.equals("room44")||trial.equals("focus44")) {
            int id=tests[phase][window];
            var type=Class.forName("dev.slopium.client.SlopiumConfig");
            var cfg=type.getMethod("get").invoke(null);
            type.getField("roomSections").setBoolean(cfg,(id&1)!=0);
            type.getField("terrainScreen").setBoolean(cfg,(id&1)!=0);
            type.getField("wakeQueue").setBoolean(cfg,(id&2)!=0);
        }
        if(trial.equals("profile43")) {
            var type=Class.forName("dev.slopium.client.SlopiumConfig");
            type.getField("emptyChains").setBoolean(type.getMethod("get").invoke(null),tests[phase][window]==1);
        }
        if(trial.equals("load42")) {
            boolean on=tests[phase][window]==1;
            geometry(true);
            var type=Class.forName("dev.slopium.client.SlopiumConfig");
            var cfg=type.getMethod("get").invoke(null);
            for(String key:new String[]{"emptyChains","ssrdShortcut","terrainScreen"})
                type.getField(key).setBoolean(cfg,on);
        }
        if(trial.equals("queue41")) {
            int id=tests[phase][window];
            var type=Class.forName("dev.slopium.client.SlopiumConfig");
            var cfg=type.getMethod("get").invoke(null);
            type.getField("wakeQueue").setBoolean(cfg,(id&2)!=0);
        }
        if(trial.equals("dh") || trial.equals("room40")) geometry(tests[phase][window]==1);
    }

    void open(Minecraft mc) {
        try {
            Path root=mc.gameDirectory.toPath().toAbsolutePath().normalize();
            if(!root.endsWith(ROOT)||!root.toRealPath().equals(root)) throw new AssertionError(root);
            Path saves=Files.createDirectories(root.resolve("saves"));
            Path copy=saves.resolve("city");
            if(!saves.toRealPath().equals(saves)) throw new AssertionError();
            if(!Files.exists(copy)) {
                Path src=root.getParent().getParent().resolve("reference/world");
                if(!src.toRealPath().equals(src)) throw new AssertionError();
                Files.createDirectory(copy);
                try(var paths=Files.walk(src)) {
                    for(var p:paths.toList()) {
                        if(p.equals(src)||p.getFileName().toString().equals("session.lock")) continue;
                        if(!p.toRealPath().equals(p)||Files.isSymbolicLink(p)) throw new AssertionError(p);
                        Path dest=copy.resolve(src.relativize(p));
                        if(Files.isDirectory(p)) Files.createDirectory(dest);
                        else Files.copy(p,dest);
                    }
                }
                Files.createFile(root.resolve("copied.ok"));
            }
            if(!copy.toRealPath().equals(copy)||!Files.isRegularFile(root.resolve("copied.ok"))) throw new AssertionError();
            mc.createWorldOpenFlows().openWorld("city",()->{throw new AssertionError("City failed to open");});
        } catch(java.io.IOException e) { throw new AssertionError(e); }
    }

    void tick(Minecraft mc) {
        if(done) return;
        View v=views[phase];
        if(!sent) {
            var server=Objects.requireNonNull(mc.getSingleplayerServer());
            sent=true;
            server.execute(()->{
                var player=server.getPlayerList().getPlayers().getFirst();
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(v.x,v.y,v.z);
            });
        }
        mc.player.setYRot(v.yaw);
        mc.player.setXRot(v.pitch);
    }

    private static void command(String action) throws Exception {
        if(ClientCommandHandler.getDispatcher().execute("slopium telemetry "+action,
                ClientCommandHandler.getSource())!=1) throw new AssertionError(action);
    }

    private long generationStart;
    private static void generator(String mode) throws Exception {
        var type=Class.forName("dev.slopium.client.SlopiumConfig");
        var field=type.getField("frameGenerationMode");
        field.set(type.getMethod("get").invoke(null),field.getType().getField(mode).get(null));
    }
    void frame(Minecraft mc,long id) throws Exception {
        if(generationStart!=0) {
            if(System.nanoTime()-generationStart>8_000_000_000L) {
                var fg=Class.forName("dev.slopium.framegen.FrameGeneration");
                LOG.info("CITY generator {} frames={}",fg.getMethod("status").invoke(null),fg.getField("generatedFrames").getLong(null));
                generator("OFF");
                generationStart=0;
                mc.stop();
            }
            return;
        }
        if(done||!sent||mc.level==null||mc.player==null||mc.getOverlay()!=null||mc.screen!=null)return;
        var v=views[phase];
        if(mc.player.distanceToSqr(v.x,v.y,v.z)>.1)return;
        long now=System.nanoTime();
        if(arrived==0) { arrived=now;LOG.info("CITY arrived {} {}",v,trial); }
        if(!ready) {
            if(now<check)return;
            check=now+5_000_000_000L;
            var center=mc.player.chunkPosition();
            int missing=0;
            int span=heavy?11:31;
            for(int x=-span;x<=span;x++)for(int z=-span;z<=span;z++)
                if(x*x+z*z<=span*span&&!mc.level.getChunkSource().hasChunk(center.x+x,center.z+z)) missing++;
            LOG.info("CITY loaded={} missing={} view={} size={}x{}",mc.level.getChunkSource().getLoadedChunksCount(),missing,
                    mc.options.getEffectiveRenderDistance(),mc.getMainRenderTarget().width,mc.getMainRenderTarget().height);
            if(missing>0 || now-arrived< (phase==0?(heavy?65:35):5)*1_000_000_000L)return;
            if(mc.options.getEffectiveRenderDistance()!=(heavy?12:32)||mc.options.enableVsync().get()
                ||mc.getMainRenderTarget().width!=2560||mc.getMainRenderTarget().height!=1385
                ||!Files.readString(Path.of("config/DistantHorizons.toml")).contains("lodChunkRenderDistanceRadius = "+(heavy && !trial.equals("profile43") && !trial.equals("room44") && !trial.equals("focus44")?2048:256)))
                throw new AssertionError("City settings");
            ready=true;arrived=now;
            configureWindow();
            if(phase==0)command("start");
            return;
        }
        if(now-arrived<(window==0?16:2)*1_000_000_000L)return;
        if(start==0) {
            command("mark");
            if(trial.equals("queue41")) jumped=jumps();
            startedQuads=counter("submitted");startedSkipped=counter("omitted");
            FactoryBenchmark.cityDraws(trial.equals("draws"),1);
            CityGpu.start();
            start=last=System.nanoTime();
            return;
        }
        times.add((now-last)/1e6);last=now;
        if(now-start<(tests[phase].length>1?5:12)*1_000_000_000L)return;
        FactoryBenchmark.cityDraws(false,times.size());
        CityGpu.end(phase+1==views.length && window+1==tests[phase].length);
        var sorted=times.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        LOG.info("CITY result {} {} {} fps={} p95={} within60={}%",id,v.name,tests[phase][window],
            sorted.length*1e9/(now-start),sorted[(int)(.95*sorted.length)],
            Arrays.stream(sorted).filter(t->t<=1000./60).count()*100./sorted.length);
        if(trial.equals("queue41")) LOG.info("CITY jumped/frame={}",(jumps()-jumped)/sorted.length);
        LOG.info("CITY quads/frame={} omitted/frame={}",(counter("submitted")-startedQuads)/sorted.length,
            (counter("omitted")-startedSkipped)/sorted.length);
        String out="factory-"+id+"-"+(phase*tests[phase].length+window);
        Files.writeString(Path.of(out+".json"),new com.google.gson.Gson().toJson(times));
        try(var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { shot.writeToFile(Path.of(out+".png")); }
        times.clear();start=0;
        if(++window<tests[phase].length) {
            configureWindow(); arrived=System.nanoTime(); return;
        }
        window=0;
        if(trial.equals("dh") || trial.equals("room40")) geometry(true);
        if(++phase==views.length) {
            done=true;
            command("stop");
            if(trial.equals("queue41")) {
                generator("SIMPLE");
                generationStart=System.nanoTime();
            } else mc.stop();
        }
        times.clear();sent=ready=false;arrived=start=0;
    }
}
