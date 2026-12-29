package dev.slopium.client;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import dev.slopium.framegen.FrameMetrics;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;
import static org.lwjgl.opengl.GL33C.*;

/** Game data is sampled on the client thread. Only immutable rows cross to the writer. */
public final class Telemetry {
    private static volatile Telemetry active;
    private long mapStart, mapNs, writerStart, writerNs, entityStart, blockStart, particleStart;
    private long entityNs, blockNs, particleNs;
    private int budgetCalls;
    public static void writerBudgeted() {
        var s=active;
        if(s!=null && s.client==Thread.currentThread()) s.budgetCalls++;
    }
    public static void writer(boolean start) {
        var s=active;
        if(s==null || s.client!=Thread.currentThread()) return;
        if(start) s.writerStart=System.nanoTime();
        else if(s.writerStart!=0){s.writerNs+=System.nanoTime()-s.writerStart;s.writerStart=0;}
    }
    private long lightStart, lightNs;
    public static void lightUpdate(boolean begin) {
        var s = active;
        if (s == null || s.client != Thread.currentThread()) return;
        if (begin) s.lightStart = System.nanoTime();
        else if (s.lightStart != 0) {
            s.lightNs += System.nanoTime() - s.lightStart;
            s.lightStart = 0;
        }
    }
    public static void tickPhase(int phase) {
        var s=active;
        if(s==null || s.tick==0 || s.client!=Thread.currentThread()) return;
        long now=System.nanoTime();
        switch(phase) {
            case 0 -> s.entityStart=now;
            case 1 -> {
                if(s.entityStart!=0) s.entityNs+=now-s.entityStart;
                s.entityStart=0; s.blockStart=now;
            }
            case 2 -> { if(s.blockStart!=0) s.blockNs+=now-s.blockStart; s.blockStart=0; }
            case 3 -> s.particleStart=now;
            case 4 -> { if(s.particleStart!=0) s.particleNs+=now-s.particleStart; s.particleStart=0; }
        }
    }
    public static void mapWork(boolean begin) {
        var s=active;
        if(s==null || Thread.currentThread()!=s.client) return;
        if(begin) s.mapStart=System.nanoTime();
        else if(s.mapStart!=0) { s.mapNs+=System.nanoTime()-s.mapStart; s.mapStart=0; }
    }
    private long pathStart, pathNanos;
    private int paths, rejectedPaths, icons, segments, runs;
    public static void panelIcon() { var s=active; if(s!=null) s.icons++; }
    public static void panelRuns(int count,int drawn) {
        var s=active;
        if(s!=null) { s.segments+=count; s.runs+=drawn; }
    }
    public static void panelPath(boolean skipped) {
        var s = active;
        if (s == null) return;
        if (skipped) s.rejectedPaths++;
        else { s.paths++; s.pathStart = System.nanoTime(); }
    }
    public static void panelPathEnd() {
        var s = active;
        if (s != null && s.pathStart != 0) {
            s.pathNanos += System.nanoTime() - s.pathStart;
            s.pathStart = 0;
        }
    }
    private static final Gson JSON = new Gson();
    private final Thread client = Thread.currentThread();
    private final ArrayBlockingQueue<String> rows = new ArrayBlockingQueue<>(8192);
    private final AtomicInteger lost = new AtomicInteger();
    private final Map<String,Object> info = new LinkedHashMap<>();
    private final Path file;
    private final int[] queries = new int[32];
    private final long[] queryFrames = new long[16];
    private int issued, collected;
    private boolean gpu;
    private long start, pre, previous, tick, tickCost, stage, frame, lastSample;
    private int ticks, loads, unloads;
    private volatile long heartbeat;
    private volatile String stopped;
    private final StringBuilder stages = new StringBuilder();
    private final long[] histogram = new long[60001];
    private long measured, duration, worst, overBudget;

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((RegisterClientCommandsEvent e) -> {
            var root = Commands.literal("telemetry").executes(ctx -> command("status"));
            for (String action : List.of("start","stop","mark","status"))
                root.then(Commands.literal(action).executes(ctx -> command(action)));
            e.getDispatcher().register(Commands.literal("slopium").then(root));
        });
        bus.addListener((ClientTickEvent.Pre e) -> {var s=active;if(s!=null)s.tick=System.nanoTime();});
        bus.addListener((ClientTickEvent.Post e) -> {
            var s=active;
            if(s!=null && s.tick!=0){s.tickCost+=System.nanoTime()-s.tick;s.ticks++;s.tick=0;}
        });
        bus.addListener((RenderFrameEvent.Pre e) -> {var s=active;if(s!=null)s.begin();});
        bus.addListener((RenderFrameEvent.Post e) -> {var s=active;if(s!=null && s.pre!=0)s.end();});
        bus.addListener((RenderLevelStageEvent e) -> {
            var s=active;
            if(s==null || s.pre==0)return;
            long now=System.nanoTime();
            s.stages.append('\t').append(e.getStage()).append('=').append((now-s.stage)/1000);
            s.stage=now;
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> stop("logout"));
        bus.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload e) -> {
            if(e.getLevel()==Minecraft.getInstance().level && Minecraft.getInstance().isSameThread())stop("level unloaded");
        });
        bus.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Load e) -> chunk(e.getLevel(),true));
        bus.addListener((net.neoforged.neoforge.event.level.ChunkEvent.Unload e) -> chunk(e.getLevel(),false));
    }

    private static void chunk(Object level,boolean load) {
        var s=active;
        if(s!=null && Thread.currentThread()==s.client && level==Minecraft.getInstance().level) {
            if(load)s.loads++;else s.unloads++;
        }
    }

    private static void tell(String text) {
        var mc=Minecraft.getInstance();
        if(mc.player!=null)mc.player.displayClientMessage(Component.literal("[Slopium] "+text),false);
    }

    public static int command(String action) {
        var s=active;
        if(action.equals("start") && s==null) {
            var mc=Minecraft.getInstance();
            if(mc.level==null || mc.player==null)return 0;
            try {
                s=new Telemetry(mc);
                var worker=new Thread(s::write,"Slopium telemetry");
                worker.setDaemon(true);
                active=s;
                worker.start();
                tell("Телеметрия включена на срок до 15 минут. /slopium telemetry stop");
                return 1;
            } catch(Exception ex) {
                LogUtils.getLogger().error("Telemetry start failed",ex);
                tell("Не удалось начать запись. Проверьте доступ к slopium-reports.");
                return 0;
            }
        }
        if(s==null){tell("Запись выключена. /slopium telemetry start");return 0;}
        if(action.equals("stop")){stop("command");tell("Завершаю запись в slopium-reports…");}
        else if(action.equals("mark")){s.row("mark\t"+s.us());tell("Метка добавлена");}
        else tell("Запись идёт "+s.us()/1000000+" с. Кадров "+s.frame+", пропущено строк "+s.lost);
        return 1;
    }

    private Telemetry(Minecraft mc) throws IOException {
        var dir=Files.createDirectories(mc.gameDirectory.toPath().resolve("slopium-reports"));
        file=dir.resolve("telemetry-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
            +"-"+UUID.randomUUID().toString().substring(0,8)+".zip");
        info.put("java",System.getProperty("java.version"));
        info.put("os",System.getProperty("os.name"));
        info.put("processors",Runtime.getRuntime().availableProcessors());
        info.put("heapMax",Runtime.getRuntime().maxMemory());
        info.put("gpu",glGetString(GL_RENDERER));
        info.put("gl",glGetString(GL_VERSION));
        var mods=new TreeMap<String,String>();
        for(var mod:ModList.get().getMods())mods.put(mod.getModId(),mod.getVersion().toString());
        info.put("mods",mods);
        info.put("settings",JSON.toJsonTree(SlopiumConfig.get()));
        info.put("schema",List.of(
            "frame: endUs id intervalUs renderUs tickUs ticks menu paused focused yaw pitch sourceFps outputFps generatedTotal stage=deltaUs...",
            "cost: frameId entitiesUs blockEntitiesUs particlesUs xaeroWriterUs budgetCalls cumulativeSkippedTicks cumulativeSectionPasses cumulativeSectionSubmitUs lightTextureUs cumulativeFarLists cumulativeFarEntries",
            "work: frameId xaeroProcessUs cumulativeFlywheelCullUs cumulativeCellTests cumulativeObjectTestsAvoided cumulativeObjectTests (counters require diagnostics)",
            "screen: frameId screenClass (no text or title)",
            "dispatch: frameId cumulativeEarlyDeferrals cumulativeFarGlobalEntries (diagnostics)",
            "cullingMap: frameId cumulativeReuses cumulativeRebuilds",
            "mesh: frameId cumulativeHits cumulativeMisses cumulativeReusedBytes cumulativeHitUs cumulativeMissUs",
            "panels: frameId flatIcons originalSegments mergedRuns",
            "paths: frameId rendered skipped cpuWallUs (included in renderUs)",
            "gpu: frameId timestampSpanUs (includes idle, delayed, missing if unavailable)",
            "scene: us width height view sim limit vsync entities particles chunksIn chunksOut terrain flywheel visuals revision",
            "cpu: us elapsedMs systemPercent processPercent heapUsedBytes gcMs gcCount group=cpuMs...",
            "stack: us renderThreadState class.method... (sampled during slow intervals)",
            "mark: us","settings: us json","All times relative to start. Frame intervals include menus. Summary excludes menu, pause and unfocused frames."));
        gpu=org.lwjgl.opengl.GL.getCapabilities().OpenGL33;
        if(gpu)glGenQueries(queries);
        start=heartbeat=System.nanoTime();
    }

    private long us(){return (System.nanoTime()-start)/1000;}
    private void row(String value){if(!rows.offer(value))lost.incrementAndGet();}
    private static void stop(String reason) {
        var s=active;
        if(s==null)return;
        active=null;
        if(s.gpu)glDeleteQueries(s.queries);
        s.stopped=reason;
    }

    private void begin() {
        frame++;
        stages.setLength(0);
        if(gpu) {
            while(collected<issued) {
                int i=(collected%16)*2;
                if(glGetQueryObjecti(queries[i+1],GL_QUERY_RESULT_AVAILABLE)==0)break;
                row("gpu\t"+queryFrames[i/2]+"\t"+((glGetQueryObjecti64(queries[i+1],GL_QUERY_RESULT)
                    -glGetQueryObjecti64(queries[i],GL_QUERY_RESULT))/1000));
                collected++;
            }
            if(issued-collected<16)glQueryCounter(queries[(issued%16)*2],GL_TIMESTAMP);
        }
        pre=stage=System.nanoTime();
    }

    private long revision=-1;
    private void end() {
        long now=System.nanoTime();
        heartbeat=now;
        if(gpu && issued-collected<16) {
            glQueryCounter(queries[(issued%16)*2+1],GL_TIMESTAMP);
            queryFrames[issued%16]=frame;
            issued++;
        }
        var mc=Minecraft.getInstance();
        if(mc.level==null){stop("no world");return;}
        var cam=mc.gameRenderer.getMainCamera();
        var fps=FrameMetrics.display();
        long dt=previous==0?0:now-previous;
        boolean menu=mc.screen!=null || mc.getOverlay()!=null;
        if(dt>0 && !menu && !mc.isPaused() && mc.isWindowActive()) {
            measured++;duration+=dt;worst=Math.max(worst,dt);
            histogram[(int)Math.min(60000,dt/100000)]++;
            if(dt>1000000000L/60)overBudget++;
        }
        row("frame\t"+((now-start)/1000)+"\t"+frame+"\t"+dt/1000+"\t"+(now-pre)/1000+"\t"+tickCost/1000
            +"\t"+ticks+"\t"+menu+"\t"+mc.isPaused()+"\t"+mc.isWindowActive()+"\t"+cam.getYRot()+"\t"+cam.getXRot()
            +"\t"+Math.round(fps.source())+"\t"+Math.round(fps.output())+"\t"+fps.generated()+stages);
        if (mc.screen != null) row("screen\t"+frame+"\t"+mc.screen.getClass().getName());
        row("work\t"+frame+"\t"+mapNs/1000+"\t"+SlopiumStats.flywheelCullNanos/1000+"\t"
            +SlopiumStats.cellTests+"\t"+SlopiumStats.cellSkips+"\t"+SlopiumStats.cameraChecks);
        row("cost\t"+frame+"\t"+entityNs/1000+"\t"+blockNs/1000+"\t"+particleNs/1000+"\t"
            +writerNs/1000+"\t"+budgetCalls+"\t"+SlopiumStats.distanceCreateTicksSkipped+"\t"
            +dev.slopium.visibility.GpuSections.passes+"\t"+dev.slopium.visibility.GpuSections.submitNanos/1000+"\t"+lightNs/1000
            +"\t"+dev.slopium.visibility.SectionDrawBudget.sections+"\t"+dev.slopium.visibility.SectionDrawBudget.entries);
        lightNs=0;
        mapNs=entityNs=blockNs=particleNs=writerNs=0;
        budgetCalls=0;
        if (paths + rejectedPaths > 0) row("paths\t"+frame+"\t"+paths+"\t"+rejectedPaths+"\t"+pathNanos/1000);
        if (frame % 60 == 0 && Slopium.createAvailable()) row("dispatch\t"+frame+"\t"
            +dev.slopium.visibility.CreateDistanceControl.earlyDeferrals+"\t"
            +dev.slopium.visibility.SectionDrawBudget.globalEntries);
        if (frame % 60 == 0) row("cullingMap\t"+frame+"\t"+dev.slopium.visibility.CullingSnapshot.reused
            +"\t"+dev.slopium.visibility.CullingSnapshot.rebuilt);
        var cache = dev.slopium.visibility.PackedMeshCache.INSTANCE;
        row("mesh\t"+frame+"\t"+cache.hits+"\t"+cache.misses+"\t"+cache.reusedBytes+"\t"
            +cache.hitNanos/1000+"\t"+cache.missNanos/1000);
        if(icons+segments>0) row("panels\t"+frame+"\t"+icons+"\t"+segments+"\t"+runs);
        icons=segments=runs=0;
        paths = rejectedPaths = 0;
        pathStart = pathNanos = 0;
        previous=now;pre=0;tickCost=0;ticks=0;
        if(revision!=Slopium.configRevision()) {
            revision=Slopium.configRevision();
            row("settings\t"+us()+"\t"+JSON.toJson(SlopiumConfig.get()));
        }
        if(lastSample==0 || now-lastSample>=1000000000L) {
            var o=mc.options;
            String flw="off\t0";
            if(Slopium.loaded("flywheel"))try{flw=flywheel(mc);}catch(RuntimeException|LinkageError ignored){flw="unknown\t-1";}
            row("scene\t"+us()+"\t"+mc.getMainRenderTarget().width+"\t"+mc.getMainRenderTarget().height
                +"\t"+o.getEffectiveRenderDistance()+"\t"+o.simulationDistance().get()+"\t"+o.framerateLimit().get()
                +"\t"+o.enableVsync().get()+"\t"+mc.level.getEntityCount()+"\t"+mc.particleEngine.countParticles()
                +"\t"+loads+"\t"+unloads+"\t"+dev.slopium.terrain.TerrainBackend.status()+"\t"+flw+"\t"+revision);
            loads=unloads=0;lastSample=now;
        }
        if(now-start>=900000000000L || frame>=500000)stop("limit");
    }

    private static String flywheel(Minecraft mc) {
        var manager=dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl.get(mc.level);
        if(manager==null)return "off\t0";
        var storage=((dev.engine_room.flywheel.impl.visualization.VisualManagerImpl<?,?>)manager.blockEntities()).getStorage();
        return dev.engine_room.flywheel.api.backend.Backend.REGISTRY.getId(
            dev.engine_room.flywheel.api.backend.BackendManager.currentBackend())+"\t"+storage.getAllVisuals().size();
    }

    private double percentile(double p) {
        long count=0;
        for(int i=0;i<histogram.length;i++)if((count+=histogram[i])>=measured*p)return i/10.0;
        return 0;
    }

    private void write() {
        Path tmp=file.resolveSibling(file.getFileName()+".part");
        try {
            try(var zip=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp,StandardOpenOption.CREATE_NEW)))) {
                zip.setLevel(1);
                zip.putNextEntry(new ZipEntry("timeline.tsv"));
                var out=new BufferedWriter(new OutputStreamWriter(zip,StandardCharsets.UTF_8));
                var sampler=new TelemetrySampler(client);
                long next=0,stack=0;
                while(stopped==null || !rows.isEmpty()) {
                    String value=rows.poll(20,TimeUnit.MILLISECONDS);
                    if(value!=null){out.write(value);out.newLine();}
                    long now=System.nanoTime();
                    if(stopped==null && now>=next) {
                        row(sampler.sample(us()));
                        next=now+1000000000L;
                    }
                    if(stopped==null && now>=stack && now-heartbeat>24000000L) {
                        row(sampler.stack(us()));
                        stack=now+50000000L;
                    }
                }
                out.flush();
                zip.closeEntry();
                info.put("reason",stopped);info.put("droppedRows",lost.get());
                info.put("gameFrames",measured);
                info.put("loopFps",duration==0?0:measured*1e9/duration);
                info.put("over16ms67",overBudget);info.put("maxMs",worst/1e6);
                info.put("p95Ms",percentile(.95));info.put("p99Ms",percentile(.99));
                zip.putNextEntry(new ZipEntry("summary.json"));
                zip.write(new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(info).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            Files.move(tmp,file);
            LogUtils.getLogger().info("Telemetry saved {}",file);
            Minecraft.getInstance().execute(()->tell("Готово. slopium-reports/"+file.getFileName()));
        } catch(Exception|LinkageError ex) {
            LogUtils.getLogger().error("Telemetry failed",ex);
            Minecraft.getInstance().execute(()->{if(active==this)stop("error");tell("Ошибка записи телеметрии. Проверьте журнал.");});
        }
    }
}
