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
    private long syncNs, engineNs, uploadNs, uploadBytes, swapNs, vramNs;
    private int uploadCalls, vramCalls, vramReused;
    public static long renderTimer() {
        var s=active;
        return s!=null && s.client==Thread.currentThread() ? System.nanoTime() : 0;
    }
    public static void vertexUpload(long start,int bytes) {
        var s=active;
        if(s!=null) { s.uploadNs+=System.nanoTime()-start; s.uploadBytes+=bytes; s.uploadCalls++; }
    }
    public static void vramQuery(long start, boolean cached) {
        var s=active;
        if(s!=null && start!=0) {
            if(cached) s.vramReused++;
            else { s.vramNs+=System.nanoTime()-start; s.vramCalls++; }
        }
    }
    public static void flywheelTime(long start,boolean sync) {
        var s=active;
        if(s==null || start==0) return;
        if(sync) s.syncNs+=System.nanoTime()-start;
        else s.engineNs+=System.nanoTime()-start;
    }
    public static void swapped(long start) {
        var s=active;
        if(s!=null && start!=0) s.swapNs+=System.nanoTime()-start;
    }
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
    private long dhStart, dhNs, debugStart, debugNs;
    private long mapDrainNs;
    private int mapDrains;
    public static void mapDrain(long start) {
        var s = active;
        if (start != 0 && s != null && s.client == Thread.currentThread()) {
            s.mapDrainNs += System.nanoTime() - start;
            s.mapDrains++;
        }
    }
    public static void drawCpu(boolean dh, boolean begin) {
        var s = active;
        if (s == null || s.client != Thread.currentThread() || s.pre == 0) return;
        long now = System.nanoTime();
        if (dh) {
            if (begin) s.dhStart = now;
            else if (s.dhStart != 0) { s.dhNs += now - s.dhStart; s.dhStart = 0; }
        } else {
            if (begin) s.debugStart = now;
            else if (s.debugStart != 0) { s.debugNs += now - s.debugStart; s.debugStart = 0; }
        }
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
    private static final int RING = 16, STRIDE = 7;
    private static final int PASSES = 3, LIMIT=8;
    private final int[] queries = new int[RING * (STRIDE + PASSES * LIMIT * 2)];
    private final int[] started=new int[RING*PASSES], finished=new int[RING*PASSES];
    private final int[] stageCounts = new int[RING];
    private final long[] queryFrames = new long[RING];
    private int issued, collected;
    private boolean gpu;
    private long start, pre, previous, tick, tickCost, stage, frame, lastSample;
    private int ticks, loads, unloads;
    private final FrameProbe probe;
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
        bus.addListener((ClientTickEvent.Pre e) -> {var s=active;if(s!=null){FrameProbe.phase(FrameProbe.Phase.TICK);s.tick=System.nanoTime();}});
        bus.addListener((ClientTickEvent.Post e) -> {
            var s=active;
            if(s!=null && s.tick!=0){s.tickCost+=System.nanoTime()-s.tick;s.ticks++;s.tick=0;FrameProbe.phase(FrameProbe.Phase.TASKS);}
        });
        bus.addListener((RenderFrameEvent.Pre e) -> {var s=active;if(s!=null)s.begin();});
        bus.addListener((RenderFrameEvent.Post e) -> {var s=active;if(s!=null && s.pre!=0)s.end();});
        bus.addListener((RenderLevelStageEvent e) -> {
            var s=active;
            if(s==null || s.pre==0)return;
            s.stageTimestamp(e.getStage());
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
                s.probe.install();
                worker.start();
                tell("Телеметрия включена на срок до 15 минут. /slopium telemetry stop");
                var config = SlopiumConfig.get();
                boolean distance = config.enabled && config.distanceCreateTicks && !config.freezeCreateClientTicks
                        && !config.occludeCreateTicks;
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("slopium.telemetry.record",
                    config.enabled && config.throttleCreateVisuals && !config.freezeCreateAnimations && Slopium.loaded("flywheel") ? config.createVisualBudgetUs : 0,
                    net.minecraft.network.chat.Component.translatable(distance && config.tickerBank && Slopium.createAvailable()
                            ? "options.on" : "options.off"), config.frameGenerationMode.name()), false);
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

    /** Optional types must not be resolved on clients without Distant Horizons. */
    private static final class DistantSettings {
        static int curve() {
            try { return com.seibel.distanthorizons.core.config.Config.Client.Advanced.Graphics.Experimental.earthCurveRatio.get(); }
            catch(RuntimeException | LinkageError unavailable) { return Integer.MIN_VALUE; }
        }
        static Map<String,Object> snapshot() {
            return Map.of(
                "radiusChunks",com.seibel.distanthorizons.core.config.Config.Client.Advanced.Graphics.Quality.lodChunkRenderDistanceRadius.get(),
                "earthCurveRatio",curve(),
                "horizontal",com.seibel.distanthorizons.core.config.Config.Client.Advanced.Graphics.Quality.horizontalQuality.get().name(),
                "vertical",com.seibel.distanthorizons.core.config.Config.Client.Advanced.Graphics.Quality.verticalQuality.get().name(),
                "caveCulling",com.seibel.distanthorizons.core.config.Config.Client.Advanced.Graphics.Culling.enableCaveCulling.get(),
                "compatibleShader",dev.slopium.visibility.DistantWall.safeShaders());
        }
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
        info.put("integrations",Slopium.modules());
        if (dev.slopium.visibility.DistantWall.supported()) {
            try {
                info.put("distantHorizons", DistantSettings.snapshot());
            } catch (RuntimeException | LinkageError unavailable) {
                info.put("distantHorizons","unavailable");
            }
        }
        info.put("settings",JSON.toJsonTree(SlopiumConfig.get()));
        info.put("profileVersion",44);
        info.put("integratedServer",mc.hasSingleplayerServer());
        info.put("schema",List.of(
            "loop: frameId (0=no event, -1=multiple) startUs durationUs clientCpuUs allocatedBytes tasksUs tickUs preEventUs drawUs postEventUs presentUs tailUs detailed invalidPairs tracksEvents tracksWallUs tracksRefreshCalls. CPU/bytes -1 unavailable. Tracks wall nested.",
            "blockCost: frameId tick|dispatch|tracks blockId calls inclusiveNs maxNs emptyChains. Random 1/12 loops. Tracks rows time refresh by owner. Event time on loop may overlap.",
            "gpuCalls: frameId [started measured sumUs] for sodiumSolid, flywheel, DH. Up to 8 per pass, includes idle, -1 missing. Not additive across passes.",
            "room: frameId enabled cumulativeBuilds cumulativeOpaque cumulativeGlass cumulativeRejected cumulativeBuildUs jumped",
            "visibility: frameId sectionsConfigured glassConfigured irisOrOculus allBlocks gpuRequested gpuCurrent nativeDepth gpuModels directWindows windowActive cumulativeCandidates cumulativeCommands cumulativeFlywheelDispatches diagnostics",
            "stackProbe: stackUs captureUs (render thread stack, randomized across all intervals)",
            "frame: endUs id intervalUs renderUs tickUs ticks menu paused focused yaw pitch sourceFps outputFps generatedTotal stage=deltaUs...",
            "cost: frameId entitiesUs blockEntitiesUs particlesUs xaeroWriterUs budgetCalls cumulativeSkippedTicks cumulativeSectionPasses cumulativeSectionSubmitUs lightTextureUs cumulativeFarLists cumulativeFarEntries cumulativePlaneHits cumulativeFilterUs dhCpuUs debugOverlayCpuUs xaeroFinishUs xaeroFinishCount",
            "distant: frameId cumulativeQuads cumulativeOmitted cumulativeBuffers cumulativeRejected cumulativeCompactTicks cumulativeParticleQueries cumulativeParticleHits cumulativeParticleEmpty cumulativeDhWallSkips",
            "dhSettings: endUs settingsJson",
            "bank: frameId cumulativeParkedTicks cumulativeProtectedBeltTicks granted limited overdue synchronousUs",
            "work: frameId xaeroProcessUs cumulativeFlywheelCullUs cumulativeCellTests cumulativeObjectTestsAvoided cumulativeObjectTests (counters require diagnostics)",
            "screen: frameId screenClass (no text or title)",
            "dispatch: frameId cumulativeEarlyDeferrals cumulativeFarGlobalEntries (diagnostics)",
            "cullingMap: frameId cumulativeReuses cumulativeRebuilds",
            "pipeline: frameId flywheelSyncUs flywheelEngineUs immediateUploads vertexBytes uploadUs swapUs vramCalls vramUs reusedVram pendingGpuPairs streamEnabled",
            "mesh: frameId cumulativeHits cumulativeMisses cumulativeReusedBytes cumulativeHitUs cumulativeMissUs",
            "panels: frameId flatIcons originalSegments mergedRuns",
            "paths: frameId rendered skipped cpuWallUs (included in renderUs)",
            "walls: frameId tracked supported altered windowHidden cumulativeWindowChecks cumulativeWindowHits cumulativeInstancesHidden pendingRays cumulativeRays cumulativeBudgetYields cumulativeVisibilityPoolUs cumulativeSkippedDhDraws",
            "gpuDraw: frameId sodiumSolidUs flywheelEngineUs dhRenderUs (-1 if unavailable, first call, includes idle)",
            "gpuStages: frameId toSkyUs solidUs toEntitiesUs blockEntitiesUs toTranslucentUs tailUs (first complete level pass, includes idle)",
            "gpu: frameId timestampSpanUs (includes idle, delayed, missing if unavailable)",
            "scene: us width height view sim limit vsync entities particles chunksIn chunksOut terrain flywheel visuals revision",
            "worker: us group precedingCpuUs state class.method... (one busiest thread per group >10ms, point sample, not the cost of the stack)",
            "cpu: us elapsedMs systemPercent processPercent heapUsedBytes gcMs gcCount group=cpuMs...",
            "stack: us renderThreadState class.method... (all intervals, wall samples, not CPU percentages)",
            "mark: us","settings: us json","All times relative to start. Frame intervals include menus. Summary excludes menu, pause and unfocused frames."));
        gpu=org.lwjgl.opengl.GL.getCapabilities().OpenGL33;
        if(gpu)glGenQueries(queries);
        start=System.nanoTime();
        probe=new FrameProbe(start,this::row);
    }

    private long us(){return (System.nanoTime()-start)/1000;}
    private void row(String value){if(!rows.offer(value))lost.incrementAndGet();}
    private static void stop(String reason) {
        var s=active;
        if(s==null)return;
        active=null;
        FrameProbe.stop();
        if(s.gpu)glDeleteQueries(s.queries);
        s.stopped=reason;
    }

    public static final int SODIUM_SOLID=0, FLYWHEEL=1, DH=2;
    public static boolean beginDraw(int pass) {
        var s=active;
        if(s==null || s.client!=Thread.currentThread() || !s.gpu || s.pre==0 || s.issued-s.collected>=RING) return false;
        int slot=s.issued%RING;
        int key=slot*PASSES+pass;
        int n=s.started[key]++;
        if(n>=LIMIT || n!=s.finished[key])return false;
        glQueryCounter(s.queries[STRIDE*RING+2*(key*LIMIT+n)],GL_TIMESTAMP);
        return true;
    }
    public static void endDraw(int pass) {
        var s=active;
        if(s==null || !s.gpu || s.pre==0 || s.client!=Thread.currentThread()) return;
        int key=(s.issued%RING)*PASSES+pass;
        int n=s.finished[key];
        if(n>=LIMIT || n>=s.started[key])return;
        glQueryCounter(s.queries[STRIDE*RING+2*(key*LIMIT+n)+1],GL_TIMESTAMP);
        s.finished[key]++;
    }
    private void drawTimes(int slot) {
        var first=new StringBuilder("gpuDraw\t").append(queryFrames[slot]);
        var all=new StringBuilder("gpuCalls\t").append(queryFrames[slot]);
        for(int pass=0;pass<PASSES;pass++){
            int key=slot*PASSES+pass;
            long head=-1,sum=0;
            for(int n=0;n<finished[key];n++){
                int i=STRIDE*RING+2*(key*LIMIT+n);
                long ns=glGetQueryObjecti64(queries[i+1],GL_QUERY_RESULT)-glGetQueryObjecti64(queries[i],GL_QUERY_RESULT);
                if(n==0)head=ns/1000;
                sum+=ns;
            }
            first.append('\t').append(head);
            all.append('\t').append(started[key]).append('\t').append(finished[key])
                .append('\t').append(finished[key]==0?-1:sum/1000);
        }
        row(first.toString());row(all.toString());
    }

    // A missing or out-of-order stage must not read old queries from a recycled slot.
    private void stageTimestamp(RenderLevelStageEvent.Stage current) {
        if (!gpu || issued-collected >= RING) return;
        int n = current == RenderLevelStageEvent.Stage.AFTER_SKY ? 1
            : current == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS ? 2
            : current == RenderLevelStageEvent.Stage.AFTER_ENTITIES ? 3
            : current == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES ? 4
            : current == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS ? 5 : 0;
        int slot = issued % RING;
        if (n == 0 || stageCounts[slot] < 0) return;
        if (stageCounts[slot]+1 != n) { stageCounts[slot] = -1; return; }
        glQueryCounter(queries[slot*STRIDE+n],GL_TIMESTAMP);
        stageCounts[slot] = n;
    }

    private void begin() {
        frame++;
        stages.setLength(0);
        if(gpu) {
            while(collected<issued) {
                int slot=collected%RING, i=slot*STRIDE;
                // All timestamps are ordered in the same context. Poll only the
                // final one. Backpressure skips new samples instead of waiting.
                if(glGetQueryObjecti(queries[i+STRIDE-1],GL_QUERY_RESULT_AVAILABLE)==0)break;
                long begin = glGetQueryObjecti64(queries[i],GL_QUERY_RESULT);
                long end = glGetQueryObjecti64(queries[i+STRIDE-1],GL_QUERY_RESULT);
                row("gpu\t"+queryFrames[slot]+"\t"+((end-begin)/1000));
                if (stageCounts[slot] == STRIDE-2) {
                    var spans = new StringBuilder("gpuStages\t").append(queryFrames[slot]);
                    long prev = begin;
                    for (int j=1; j<STRIDE-1; j++) {
                        long stamp = glGetQueryObjecti64(queries[i+j],GL_QUERY_RESULT);
                        spans.append('\t').append((stamp-prev)/1000);
                        prev=stamp;
                    }
                    row(spans.append('\t').append((end-prev)/1000).toString());
                }
                drawTimes(slot);
                collected++;
            }
            if(issued-collected<RING) {
                stageCounts[issued%RING]=0;
                int base=(issued%RING)*PASSES;
                Arrays.fill(started,base,base+PASSES,0);
                Arrays.fill(finished,base,base+PASSES,0);
                glQueryCounter(queries[(issued%RING)*STRIDE],GL_TIMESTAMP);
            }
        }
        pre=stage=System.nanoTime();
    }

    private long revision=-1;
    private boolean reportedDistant,reportedParticleSpace;
    private int reportedBudget;
    private boolean reportedChains, reportedRoom, reportedScreen, reportedQueue;
    private boolean reportedBank, reportedLinear, reportedBounds;
    private void end() {
        long now=System.nanoTime();
        FrameProbe.frame(frame);
        if(gpu && issued-collected<RING) {
            glQueryCounter(queries[(issued%RING)*STRIDE+STRIDE-1],GL_TIMESTAMP);
            queryFrames[issued%RING]=frame;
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
        if(Slopium.createAvailable()) row("bank\t"+frame+"\t"+dev.slopium.visibility.CreateDistanceControl.bankSkipped
            +"\t"+dev.slopium.visibility.CreateDistanceControl.cargoTicks+"\t"
            +dev.slopium.visibility.VisualBudget.report(Slopium.frame()));
        row("distant\t"+frame+"\t"+dev.slopium.visibility.DistantMesh.submitted+"\t"+dev.slopium.visibility.DistantMesh.omitted
            +"\t"+dev.slopium.visibility.DistantMesh.buffers+"\t"+dev.slopium.visibility.DistantMesh.discardedBuffers
            +"\t"+(Slopium.createAvailable()?dev.slopium.visibility.CreateDistanceControl.compactSkipped:0)
            +"\t"+dev.slopium.visibility.ParticleSpace.queries+"\t"+dev.slopium.visibility.ParticleSpace.hits+"\t"+dev.slopium.visibility.ParticleSpace.empty
            +"\t"+dev.slopium.visibility.DistantWall.skipped);
        row("work\t"+frame+"\t"+mapNs/1000+"\t"+SlopiumStats.flywheelCullNanos/1000+"\t"
            +SlopiumStats.cellTests+"\t"+SlopiumStats.cellSkips+"\t"+SlopiumStats.cameraChecks);
        row("cost\t"+frame+"\t"+entityNs/1000+"\t"+blockNs/1000+"\t"+particleNs/1000+"\t"
            +writerNs/1000+"\t"+budgetCalls+"\t"+SlopiumStats.distanceCreateTicksSkipped+"\t"
            +dev.slopium.visibility.GpuSections.passes+"\t"+dev.slopium.visibility.GpuSections.submitNanos/1000+"\t"+lightNs/1000
            +"\t"+dev.slopium.visibility.SectionDrawBudget.sections+"\t"+dev.slopium.visibility.SectionDrawBudget.entries+"\t"
            +dev.slopium.visibility.SectionDrawBudget.planeHits+"\t"+dev.slopium.visibility.SectionDrawBudget.filterNanos/1000
            +"\t"+dhNs/1000+"\t"+debugNs/1000+"\t"+mapDrainNs/1000+"\t"+mapDrains);
        dhStart=dhNs=debugStart=debugNs=0;
        lightNs=0;
        mapDrainNs=0; mapDrains=0;
        mapNs=entityNs=blockNs=particleNs=writerNs=0;
        budgetCalls=0;
        if (paths + rejectedPaths > 0) row("paths\t"+frame+"\t"+paths+"\t"+rejectedPaths+"\t"+pathNanos/1000);
        if (frame % 60 == 0 && Slopium.createAvailable()) row("dispatch\t"+frame+"\t"
            +dev.slopium.visibility.CreateDistanceControl.earlyDeferrals+"\t"
            +dev.slopium.visibility.SectionDrawBudget.globalEntries);
        if (frame % 60 == 0) row("cullingMap\t"+frame+"\t"+dev.slopium.visibility.CullingSnapshot.reused
            +"\t"+dev.slopium.visibility.CullingSnapshot.rebuilt);
        if(SlopiumConfig.get().diagnostics) row("walls\t"+frame+"\t"+SlopiumStats.flywheelTracked+"\t"+SlopiumStats.flywheelSupported
            +"\t"+SlopiumStats.flywheelAltered+"\t"+SlopiumStats.windowHidden+"\t"+SlopiumStats.windowChecks+"\t"+SlopiumStats.windowHits
            +"\t"+SlopiumStats.wallFlywheelInstancesHidden+"\t"+SlopiumStats.visibilityPending+"\t"+SlopiumStats.visibilityRays+"\t"+SlopiumStats.flywheelBudgetYields+"\t"+SlopiumStats.visibilityNanos/1000+"\t"+dev.slopium.visibility.DistantWall.skipped);
        var cfg=SlopiumConfig.get();
        row("room\t"+frame+"\t"+cfg.roomSections+"\t"+dev.slopium.visibility.RoomSections.builds+"\t"
            +dev.slopium.visibility.RoomSections.closed+"\t"+dev.slopium.visibility.RoomSections.glassClosed+"\t"
            +dev.slopium.visibility.RoomSections.hidden+"\t"+dev.slopium.visibility.RoomSections.buildNs/1000+"\t"
            +(Slopium.createAvailable()?dev.slopium.visibility.TickIndex.jumped:0));
        row("visibility\t"+frame+"\t"+cfg.visibleSections+"\t"+cfg.gpuGlassCulling+"\t"+(Slopium.loaded("iris")||Slopium.loaded("oculus"))
            +"\t"+dev.slopium.visibility.ProcessedBlocks.all()+"\t"+dev.slopium.visibility.GpuSections.requested()
            +"\t"+dev.slopium.visibility.GpuSections.current()+"\t"+SlopiumStats.flywheelNativeDepth+"\t"+SlopiumStats.flywheelGpuModels
            +"\t"+SlopiumStats.directWindows+"\t"+SlopiumStats.windowActive+"\t"+dev.slopium.visibility.GpuSections.candidates
            +"\t"+dev.slopium.visibility.GpuSections.commands+"\t"+dev.slopium.visibility.GpuSections.flywheelDispatches+"\t"+cfg.diagnostics);
        row("pipeline\t"+frame+"\t"+syncNs/1000+"\t"+engineNs/1000+"\t"+uploadCalls+"\t"+uploadBytes
            +"\t"+uploadNs/1000+"\t"+swapNs/1000+"\t"+vramCalls+"\t"+vramNs/1000+"\t"+vramReused
            +"\t"+(issued-collected)+"\t"+GeometryStream.enabled);
        syncNs=engineNs=uploadNs=uploadBytes=swapNs=vramNs=0;
        uploadCalls=vramCalls=vramReused=0;
        var cache = dev.slopium.visibility.PackedMeshCache.INSTANCE;
        row("mesh\t"+frame+"\t"+cache.hits+"\t"+cache.misses+"\t"+cache.reusedBytes+"\t"
            +cache.hitNanos/1000+"\t"+cache.missNanos/1000);
        if(icons+segments>0) row("panels\t"+frame+"\t"+icons+"\t"+segments+"\t"+runs);
        icons=segments=runs=0;
        paths = rejectedPaths = 0;
        pathStart = pathNanos = 0;
        previous=now;pre=0;tickCost=0;ticks=0;
        // Benchmark windows change live fields without saving or rebuilding the world.
        var settings = SlopiumConfig.get();
        if (revision != Slopium.configRevision() || reportedChains!=settings.emptyChains
                || reportedRoom!=settings.roomSections || reportedScreen!=settings.terrainScreen || reportedQueue!=settings.wakeQueue || reportedBudget != settings.createVisualBudgetUs
                || reportedBank != settings.tickerBank || reportedLinear != settings.linearTicks
                || reportedBounds != settings.groupBounds || reportedDistant!=settings.distantGeometry
                || reportedParticleSpace!=settings.cacheParticleSpace) {
            reportedChains=settings.emptyChains;
            reportedRoom=settings.roomSections; reportedScreen=settings.terrainScreen; reportedQueue=settings.wakeQueue;
            reportedParticleSpace=settings.cacheParticleSpace;
            reportedDistant=settings.distantGeometry;
            revision = Slopium.configRevision();
            reportedBudget = settings.createVisualBudgetUs;
            reportedBank = settings.tickerBank;
            reportedLinear = settings.linearTicks;
            reportedBounds = settings.groupBounds;
            row("settings\t"+us()+"\t"+JSON.toJson(settings));
        }
        if(lastSample==0 || now-lastSample>=1000000000L) {
            if(dev.slopium.visibility.DistantWall.supported()) {
                try { row("dhSettings\t"+us()+"\t"+JSON.toJson(DistantSettings.snapshot())); }
                catch(RuntimeException | LinkageError ignored) {}
            }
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
                var report=new LoopReport();
                long next=0,stack=0;
                while(stopped==null || !rows.isEmpty()) {
                    String value=rows.poll(Math.max(0,stack-System.nanoTime()),TimeUnit.NANOSECONDS);
                    if(value!=null){out.write(value);out.newLine();report.accept(value);}
                    long now=System.nanoTime();
                    if(stopped==null && now>=next) {
                        row(sampler.sample(us(),this::row));
                        next=now+1000000000L;
                    }
                    if(stopped==null && now>=stack) {
                        long t=us();
                        String trace=sampler.stack(t);
                        long cost=us()-t;
                        report.stack(cost);
                        out.write(trace);out.newLine();
                        out.write("stackProbe\t"+t+"\t"+cost);out.newLine();
                        stack=System.nanoTime()+ThreadLocalRandom.current().nextLong(15_000_000L,32_000_001L);
                    }
                }
                out.flush();
                zip.closeEntry();
                info.put("reason",stopped);info.put("droppedRows",lost.get());
                info.put("gpuIssued",issued);info.put("gpuCollected",collected);
                info.put("gameFrames",measured);
                info.put("loopFps",duration==0?0:measured*1e9/duration);
                info.put("over16ms67",overBudget);info.put("maxMs",worst/1e6);
                info.put("p95Ms",percentile(.95));info.put("p99Ms",percentile(.99));
                zip.putNextEntry(new ZipEntry("profile.json"));
                zip.write(new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report.summary()).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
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
