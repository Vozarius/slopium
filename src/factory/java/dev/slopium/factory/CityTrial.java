package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.client.ClientCommandHandler;
import java.nio.file.*;
import java.util.*;

final class CityTrial {
    static final String ROOT="run/smoke-factory-export39";
    private static final org.slf4j.Logger LOG=LogUtils.getLogger();
    private record View(String name,double x,double y,double z,float yaw,float pitch) {}
    private final String trial=System.getProperty("slopium.cityTrial","release");
    private final View[] views=!trial.equals("draws") ? new View[]{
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
            case "dh" -> phase%2==0 ? new int[]{0,1,1,0,1,0,0,1} : new int[]{1,0,0,1,0,1,1,0};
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
    private void configureWindow() throws Exception {
        if(trial.equals("dh")) geometry(tests[phase][window]==1);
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

    void frame(Minecraft mc,long id) throws Exception {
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
            for(int x=-31;x<=31;x++)for(int z=-31;z<=31;z++)
                if(x*x+z*z<=961&&!mc.level.getChunkSource().hasChunk(center.x+x,center.z+z)) missing++;
            LOG.info("CITY loaded={} missing={} view={} size={}x{}",mc.level.getChunkSource().getLoadedChunksCount(),missing,
                    mc.options.getEffectiveRenderDistance(),mc.getMainRenderTarget().width,mc.getMainRenderTarget().height);
            if(missing>0 || now-arrived< (phase==0?35:5)*1_000_000_000L)return;
            if(mc.options.getEffectiveRenderDistance()!=32||mc.options.enableVsync().get()
                ||mc.getMainRenderTarget().width!=2560||mc.getMainRenderTarget().height!=1385
                ||!Files.readString(Path.of("config/DistantHorizons.toml")).contains("lodChunkRenderDistanceRadius = 256"))
                throw new AssertionError("City settings");
            ready=true;arrived=now;
            configureWindow();
            if(phase==0)command("start");
            return;
        }
        if(now-arrived<(window==0?16:2)*1_000_000_000L)return;
        if(start==0) {
            command("mark");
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
        if(trial.equals("dh")) geometry(true);
        if(++phase==views.length) {
            done=true;
            command("stop");
            mc.stop();
        }
        times.clear();sent=ready=false;arrived=start=0;
    }
}
