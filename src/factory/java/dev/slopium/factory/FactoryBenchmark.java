package dev.slopium.factory;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.impl.visualization.VisualManagerImpl;
import jdk.jfr.Recording;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.*;
import java.util.*;
import static org.lwjgl.opengl.GL33C.*;

/** Separate test mod. No linkage to Slopium in the control JVM. */
@Mod(value = "slopium_factory", dist = Dist.CLIENT)
public final class FactoryBenchmark {
    private static final String MODE = System.getProperty("slopium.factoryMode");
    private final CityTrial city = ("export39".equals(MODE)||"export42".equals(MODE)) ? new CityTrial() : null;
    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    private static final BlockPos ORIGIN = new BlockPos(28, 69, 102); // absolute controller coordinates in factory04
    private final long id = System.currentTimeMillis();
    private final List<BlockPos> machines = new ArrayList<>();
    private boolean started, building, measuring, backedUp;
    private volatile boolean placed;
    private static boolean triple() { return MODE.equals("triple"); }
    private static int lift() { return triple() ? 96 : 0; }
    private static boolean menuTest() { return MODE.equals("menu"); }
    private static boolean urban() { return MODE.equals("urban") || menuTest() || triple(); }
    private net.minecraft.client.gui.screens.Screen benchmarkScreen;
    private static boolean nearView() { return MODE.equals("near") || MODE.equals("wall") || MODE.equals("detail") || urban(); }
    private static boolean metroTest() { return MODE.equals("metro") || MODE.equals("district") || MODE.equals("wall") || MODE.equals("detail") || urban(); }
    private static boolean cityTest() { return MODE.equals("city") || metroTest(); }
    private static boolean panelTest() { return MODE.equals("panels") || nearView(); }
    private boolean panelView;
    private static final boolean CULL_AB=triple() && Boolean.getBoolean("slopium.factoryCullAB");
    private CullTrial trial;
    private static final boolean BANK_AB=triple() && Boolean.getBoolean("slopium.factoryBankAB");
    private BankTrial bankTrial;
    private static final String REPLAY=System.getProperty("slopium.factoryReplay");
    private final BeltProbe probe=new BeltProbe();
    private static final boolean REVERSE = metroTest() && Boolean.getBoolean("slopium.factoryReverse");
    private void profile(boolean city) throws Exception {
        if (CULL_AB) {
            var mc=Minecraft.getInstance();
            CullTrial.wall(mc,phase==1 ? net.minecraft.world.level.block.Blocks.GLASS : net.minecraft.world.level.block.Blocks.AIR);
            if(phase==2) {
                var server=Objects.requireNonNull(mc.getSingleplayerServer());
                server.execute(()->server.getPlayerList().getPlayers().getFirst().teleportTo(59.8,193,123.5));
            }
            return;
        }
        if (triple()) {
            var server = Objects.requireNonNull(Minecraft.getInstance().getSingleplayerServer());
            server.execute(() -> server.getPlayerList().getPlayers().getFirst()
                .teleportTo(phase == 1 ? 56 : 45,97+lift(),123.5));
            return;
        }
        // Changing worker count rebuilds the renderer and repopulates Flywheel.
        // Keep workers fixed inside the timed urban A/B/A and isolate the tick path.
        if (urban() && (phase == 1 || phase == 2)) {
            var type = Class.forName("dev.slopium.client.SlopiumConfig");
            type.getField("batchCreateTicks").setBoolean(type.getMethod("get").invoke(null), city);
            Class.forName("dev.slopium.client.Slopium")
                .getMethod("refreshOptions",boolean.class,boolean.class,boolean.class).invoke(null,false,false,false);
            return;
        }
        var analysis=Class.forName("dev.slopium.benchmark.PerformanceAnalysis");
        if(city) {
            previousSettings=analysis.getMethod("snapshot").invoke(null);
            var type=Class.forName("dev.slopium.client.SlopiumConfig");
            type.getMethod("applyCityProfile").invoke(type.getMethod("get").invoke(null));
        } else if(previousSettings!=null) {
            analysis.getMethod("restore",previousSettings.getClass()).invoke(null,previousSettings);
        }
        Class.forName("dev.slopium.client.Slopium").getMethod("refreshOptions").invoke(null);
    }
    private Object previousSettings;
    private volatile Throwable failure;
    private long warmup, start, last, firstTick;
    private long nextReadinessCheck;
    private boolean ready;
    private static final boolean WAIT_FOR_CHUNKS = Boolean.getBoolean("slopium.factoryReady");
    private int phase;
    private UploadTrial uploads;
    private final List<Double> times = new ArrayList<>();
    private Recording recording;
    private boolean background;
    private long tickStart, tickCost, renderStart, renderCost, lastProgress;
    private int ticks;
    private final int[] queries = new int[32];
    private int issued, collected;
    private boolean timing;
    private double gpuSpan;
    private FactoryLoad load;
    private final Map<RenderLevelStageEvent.Stage,Long> stages = new LinkedHashMap<>();
    private long previousStage;
    private static final Map<Class<?>, long[]> draws = new IdentityHashMap<>();
    private static boolean countDraws;
    private static long drawStart;

    public static void beginDraw() {
        if (countDraws) drawStart = System.nanoTime();
    }

    public static void endDraw(Class<?> type) {
        if (!countDraws) return;
        long cost = System.nanoTime() - drawStart;
        var stats = draws.computeIfAbsent(type, ignored -> new long[2]);
        stats[0] += cost;
        stats[1]++;
    }

    public FactoryBenchmark() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> tickStart = System.nanoTime());
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> {
            renderStart = System.nanoTime();
            previousStage = renderStart;
            if (!measuring) return;
            // Timestamp pairs include stalls between submissions. Never wait for a result.
            while (collected < issued) {
                int slot = (collected % 16) * 2;
                if (glGetQueryObjecti(queries[slot+1],GL_QUERY_RESULT_AVAILABLE)==0) break;
                gpuSpan += (glGetQueryObjecti64(queries[slot+1],GL_QUERY_RESULT)
                    - glGetQueryObjecti64(queries[slot],GL_QUERY_RESULT)) / 1e6;
                collected++;
            }
            if (issued-collected < 16) {
                glQueryCounter(queries[(issued%16)*2],GL_TIMESTAMP);
                timing=true;
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (!measuring) return;
            long now = System.nanoTime();
            stages.merge(e.getStage(), now-previousStage, Long::sum);
            previousStage = now;
        });
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if(BANK_AB && ready && !measuring && phase==0) probe.tick(mc,machines);
        if (measuring) { tickCost += System.nanoTime()-tickStart; ticks++; }
        if (!background && mc.getWindow() != null) {
            org.lwjgl.glfw.GLFW.glfwHideWindow(mc.getWindow().getWindow());
            background = true;
        }
        mc.noRender = false;
        mc.options.pauseOnLostFocus = false;
        mc.setWindowActive(true);
        if (System.nanoTime()-lastProgress > 15000000000L) {
            LOG.info("FACTORY progress screen={} overlay={} placed={} phase={} ticks={}",
                mc.screen,mc.getOverlay(),placed,phase,ticks);
            lastProgress = System.nanoTime();
        }
        // The freshly copied Still Life fixture carries an experimental worldgen marker.
        // Make Minecraft's normal backup of this disposable copy. Never erase its cache.
        if((REPLAY!=null || city!=null) && started && !backedUp && !building && mc.level==null
                && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen screen
                && screen.getTitle().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                && text.getKey().equals("selectWorld.backupQuestion.experimental")
                && mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith(city!=null ? CityTrial.ROOT : "run/smoke-factory-triple-38")) {
            try {
                backedUp=true;
                var field=screen.getClass().getDeclaredField("onProceed");
                field.setAccessible(true);
                ((net.minecraft.client.gui.screens.BackupConfirmScreen.Listener)field.get(screen)).proceed(true,false);
                return;
            } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
        }
        // A release notification can replace the title before the overlay closes.
        // Never install updates or touch the player's profile from the fixture.
        if ((triple() || city!=null) && !started && mc.level == null && mc.getOverlay() == null && mc.screen != null
                && mc.screen.getClass().getName().equals("xaero.lib.client.gui.GuiUpdateAll")
                && mc.gameDirectory.toPath().toAbsolutePath().normalize().endsWith(city!=null ? CityTrial.ROOT : "run/smoke-factory-triple-38")) {
            mc.setScreen(new TitleScreen());
        }
        if (!started && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
            started = true;
            if (!mc.gameDirectory.getAbsoluteFile().toPath().normalize().endsWith("run/smoke-factory-" + MODE + (triple() ? "-38" : ""))
                || ModList.get().isLoaded("slopium") == MODE.equals("baseline")) throw new AssertionError("Wrong profile");
            if (city==null && !MODE.equals("baseline") && !cityTest() && !panelTest()) configure();
            mc.options.pauseOnLostFocus = false;
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            mc.options.renderDistance().set(CityTrial.heavy ? 12 : triple() || city!=null ? 32 : 10);
            mc.options.simulationDistance().set(CityTrial.heavy ? 32 : 8);
            mc.options.bobView().set(false);
            mc.options.hideGui = true;
            mc.options.graphicsMode().set(net.minecraft.client.GraphicsStatus.FANCY);
            mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
            if(city!=null) { city.open(mc); return; }
            if(REPLAY!=null) {
                try {
                    String copy=copyFixture(mc.gameDirectory.toPath());
                    mc.createWorldOpenFlows().openWorld(copy,()->{throw new AssertionError("Could not open factory copy");});
                } catch(java.io.IOException ex) { throw new AssertionError("Factory replay copy failed",ex); }
                return;
            }
            mc.createWorldOpenFlows().createFreshLevel("factory-" + id,
                new LevelSettings("Factory " + id, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                    new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(42, false, false),
                r -> {
                    var presets = r.registryOrThrow(Registries.WORLD_PRESET);
                    if (!triple()) return presets.getOrThrow(WorldPresets.FLAT).createWorldDimensions();
                    if (!ModList.get().isLoaded("distanthorizons")) throw new AssertionError("DH missing");
                    var path = ModList.get().getModFileById("mr_still_life").getFile()
                        .findResource("data","minecraft","dimension","overworld.json");
                    try (var reader = Files.newBufferedReader(path)) {
                        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, r);
                        var stem = net.minecraft.world.level.dimension.LevelStem.CODEC.parse(ops,
                            com.google.gson.JsonParser.parseReader(reader)).getOrThrow();
                        var dims = new HashMap<>(presets.getOrThrow(WorldPresets.NORMAL).createWorldDimensions().dimensions());
                        dims.put(net.minecraft.world.level.dimension.LevelStem.OVERWORLD,stem);
                        return new net.minecraft.world.level.levelgen.WorldDimensions(dims);
                    } catch (java.io.IOException e) { throw new AssertionError(e); }
                }, mc.screen);
        }
        if (triple() && started && mc.level == null && mc.screen instanceof TitleScreen
                && System.currentTimeMillis() - id > 180000) throw new AssertionError("Triple world failed to open");
        if (!started || mc.level == null || mc.player == null || mc.screen != benchmarkScreen) return;
        if (city!=null) { city.tick(mc); return; }
        if (!building) {
            building = true;
            var server = Objects.requireNonNull(mc.getSingleplayerServer());
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayers().getFirst();
                    player.setGameMode(GameType.SPECTATOR);
                    if (CULL_AB) player.teleportTo(47.5,224,124.5);
                    else if (nearView()) player.teleportTo(menuTest() || triple() ? 59.8 : 56,97+lift(),123.5);
                    else player.teleportTo(48.5, 79, 123.5);
                    player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.NIGHT_VISION, 24000, 0, false, false));
                    place(server.overworld());
                    placed = true;
                } catch (Throwable ex) { failure = ex; }
            });
        }
        mc.player.setYRot(phase == 1 && !cityTest() && !panelTest() ? 90 : -90);
        if (panelTest() && warmup != 0 && System.nanoTime()-warmup > 40_000_000_000L) panelView=true;
        mc.player.setXRot(panelView && !nearView() ? -56 : 10);
        if (CULL_AB) {
            mc.player.setYRot(-90);
            mc.player.setXRot(phase==2?10:90);
        } else if (!BANK_AB && (nearView() || metroTest())) mc.player.setYRot(-90 + (float)(8*Math.sin(mc.player.tickCount*Math.PI/50)));
    }

    private static void configure() {
        try {
            Class<?> type = Class.forName("dev.slopium.client.SlopiumConfig");
            Object config = type.getMethod("get").invoke(null);
            Object defaults = type.getConstructor().newInstance();
            for (var field : type.getFields()) if (!java.lang.reflect.Modifier.isStatic(field.getModifiers()))
                field.set(config, field.get(defaults));
            if (MODE.equals("walls")) {
                for (String field : List.of("cameraCulling","occludeCreateRendering","occludeFlywheel",
                        "occludeCreateAnimations","occludeParticles")) type.getField(field).setBoolean(config,true);
            }
            if (MODE.equals("tuned") || MODE.equals("telemetry")) type.getMethod("applyFactoryProfile").invoke(config);
            Class.forName("dev.slopium.client.Slopium").getMethod("refreshOptions").invoke(null);
        } catch (ReflectiveOperationException ex) { throw new AssertionError("Could not configure Slopium", ex); }
    }

    /** Reuse a completed smoke fixture without ever opening the source for writing.
     * Each launch gets an independent world, including a private DH database. */
    private String copyFixture(Path directory) throws java.io.IOException {
        if(!triple() || !BANK_AB || !REPLAY.matches("[0-9]{13}")) throw new AssertionError("Invalid fixture");
        Path root=directory.toRealPath();
        if(!root.endsWith("run/smoke-factory-triple-38") || !Files.isRegularFile(root.resolve("factory-"+REPLAY+"-2.png")))
            throw new AssertionError("Expected complete triple fixture");
        Path saves=root.resolve("saves"), source=saves.resolve("factory-"+REPLAY);
        if(!source.equals(source.toRealPath()) || !Files.isRegularFile(source.resolve("level.dat")))
            throw new AssertionError("Invalid source path");
        String name="replay-"+id;
        Path dest=Files.createDirectory(saves.resolve(name));
        try(var files=Files.walk(source)) {
            for(var p:files.toList()) {
                if(p.equals(source) || p.getFileName().toString().equals("session.lock")) continue;
                if(Files.isSymbolicLink(p) || !p.toRealPath().equals(p)) throw new AssertionError("Linked world data");
                var target=dest.resolve(source.relativize(p));
                if(Files.isDirectory(p)) Files.createDirectory(target);
                else Files.copy(p,target);
            }
        }
        LOG.info("FACTORY replayed isolated copy of {} as {}",REPLAY,name);
        return name;
    }

    private void place(ServerLevel level) throws Exception {
        Path input = Path.of(System.getProperty("slopium.factoryFile"));
        String hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        if (!hash.equals("33d457d9de5fb48dac074e93935204427488b4d7c136016029119390117ae8c9"))
            throw new IllegalArgumentException("Expected factory04_final_nosmoke.nbt");
        CompoundTag file = NbtIo.readCompressed(input, NbtAccounter.create(128L << 20));
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, level.getServer());
        var palette = new ArrayList<BlockState>();
        var missing = new TreeSet<String>();
        for (Tag tag : file.getList("palette", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            String name = entry.getString("Name");
            if (!BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(name))) missing.add(name);
            var state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), entry);
            // Bypass redstone interlocks only in this throwaway world, leaving real shaft propagation to Create.
            if (name.equals("create:clutch")) state = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(BlockStateProperties.AXIS, state.getValue(BlockStateProperties.AXIS));
            palette.add(state);
        }
        var blocks = file.getList("blocks", Tag.TAG_COMPOUND);
        LOG.info("FACTORY placing {} blocks, unavailable palette entries {}", blocks.size(), missing);
        if (triple()) {
            var generator = level.getChunkSource().getGenerator();
            var source = level.getServer().getResourceManager().getResource(
                ResourceLocation.parse("minecraft:worldgen/noise_settings/overworld.json")).orElseThrow();
            LOG.info("FACTORY world={} settings={} depth={} DH={}",generator.getClass().getName(),source.sourcePackId(),
                generator.getGenDepth(), ModList.get().isLoaded("distanthorizons"));
            if (generator.getGenDepth() != 576) throw new AssertionError("Still Life settings missing");
        }
        if(REPLAY!=null) {
            for(int offset:new int[]{0,-48,48}) for(Tag tag:blocks) {
                CompoundTag entry=(CompoundTag)tag;
                if(!entry.contains("nbt")) continue;
                var xyz=entry.getList("pos",Tag.TAG_INT);
                machines.add(ORIGIN.offset(xyz.getInt(0),xyz.getInt(1)+lift(),xyz.getInt(2)+offset));
            }
            // Do not place new blocks, inject speeds or reconstruct inventories on replay.
            return;
        }
        for (int offset : triple() ? new int[]{0,-48,48} : new int[]{0}) {
            for (int pass = 0; pass < 2; pass++) for (Tag tag : blocks) {
                CompoundTag entry = (CompoundTag) tag;
                var xyz = entry.getList("pos", Tag.TAG_INT);
                BlockPos pos = ORIGIN.offset(xyz.getInt(0), xyz.getInt(1)+lift(), xyz.getInt(2)+offset);
                if (pass == 0) {
                    level.setBlock(pos, palette.get(entry.getInt("state")), 2 | 16 | 64);
                } else if (entry.contains("nbt") && level.getBlockEntity(pos) != null) {
                    var be = level.getBlockEntity(pos);
                    var data = entry.getCompound("nbt").copy();
                    if (triple()) for (String key : List.of("Controller","ControllerPos","LastKnownPos","Breaking")) {
                        int[] coord = data.getIntArray(key);
                        if (coord.length == 3) {
                            coord[1] += lift();
                            coord[2] += offset;
                            data.putIntArray(key,coord);
                        }
                    }
                    if (be instanceof KineticBlockEntity) {
                        machines.add(pos);
                        data.remove("Source");
                        data.remove("Network");
                        data.remove("Speed");
                        data.putBoolean("NeedsSpeedUpdate", true);
                    }
                    be.loadWithComponents(data, level.registryAccess());
                    be.setChanged();
                }
            }
            // The isolated 25th conveyor has no connections and no source in the original file.
            level.setBlock(ORIGIN.offset(9,11+lift(),40+offset), BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(BlockStateProperties.FACING, net.minecraft.core.Direction.DOWN), 3);
        }
        // The schematic has gauges but no incoming paths. Add a separate stress wall in this test only.
        if (panelTest()) {
            var template = new BlockPos(46,79+lift(),112);
            var state = level.getBlockState(template).rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_180);
            var data = level.getBlockEntity(template).saveWithoutMetadata(level.registryAccess());
            if (!data.contains("top_left")) throw new AssertionError("Expected top-left gauge");
            for (int y=96; y<102; y++) for (int z=114; z<132; z++) {
                var pos = new BlockPos(61,y+lift(),z);
                level.setBlock(pos.east(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
                level.setBlock(pos, state, 2);
                var tag = data.copy();
                tag.putBoolean("Restocker",false);
                if (urban() && z % 3 == 0) {
                    var item = y % 2 == 0 ? net.minecraft.world.item.Items.CHEST : net.minecraft.world.item.Items.OAK_STAIRS;
                    tag.getCompound("top_left").put("Filter", new net.minecraft.world.item.ItemStack(item).save(level.registryAccess()));
                }
                var links = new ListTag();
                for (int i=1;i<=6;i++) {
                    var from = new CompoundTag();
                    int sourceY = (menuTest() || triple()) && i == 6 ? 96 + (y-96+3)%6 : y;
                    from.putIntArray("pos",new int[]{61,sourceY+lift(),114+(z-114+i*2)%18});
                    from.putString("slot","top_left");
                    var link = new CompoundTag();
                    link.put("position",from);
                    link.putInt("amount",1);
                    link.putInt("arrow_bending",0);
                    links.add(link);
                }
                tag.getCompound("top_left").put("TargetedBy",links);
                var gauge = level.getBlockEntity(pos);
                gauge.loadWithComponents(tag,level.registryAccess());
                gauge.setChanged();
            }
        }
        if (!triple() && (MODE.equals("district") || urban())) {
            // Four powered banks under factory04, 192 independent rows. The fixture
            // lets Create propagate rotation. No synthetic speeds or simulated ticks.
            var shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(BlockStateProperties.AXIS, net.minecraft.core.Direction.Axis.X);
            var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(BlockStateProperties.FACING, net.minecraft.core.Direction.EAST);
            // The higher panel camera sees fewer sections below y=64.
            int[] heights = urban() ? new int[]{64,65,66,67,68,96,97,98,99,100,101} : new int[]{56,60,64,66};
            // Six shorter banks north of factory04 (its first Z is 102).
            for (int y : heights) for (int z = y >= 96 ? 84 : 100; z < (y >= 96 ? 100 : 148); z++) {
                for (int x=24;x<88;x++) {
                    var p = new BlockPos(x,y,z);
                    level.setBlock(p,shaft,2 | 16 | 64);
                    machines.add(p);
                }
                level.setBlock(new BlockPos(23,y,z),motor,3);
            }
        }
        LOG.info("FACTORY placed {} kinetics", machines.size());
    }

    private static void verifyResolution(Minecraft mc) {
        if (!urban()) return;
        var target = mc.getMainRenderTarget();
        if (target.width != 2560 || target.height != 1385)
            throw new AssertionError("Invalid urban benchmark resolution " + target.width + "x" + target.height);
    }

    private void frame(RenderFrameEvent.Post event) {
        if (city!=null) {
            if (System.currentTimeMillis()-id > 3000000L) throw new AssertionError("City timeout");
            try { city.frame(Minecraft.getInstance(),id); }
            catch(Exception e) { throw new AssertionError(e); }
            return;
        }
        if (timing) {
            glQueryCounter(queries[(issued%16)*2+1],GL_TIMESTAMP);
            issued++;
            timing=false;
        }
        if (failure != null) throw new AssertionError("Factory placement failed", failure);
        if (System.currentTimeMillis() - id > (triple() && WAIT_FOR_CHUNKS ? 1800000 : triple() ? 900000 : 450000)) throw new AssertionError("Factory timeout");
        Minecraft mc = Minecraft.getInstance();
        if (!placed || mc.player == null || mc.level == null || mc.screen != benchmarkScreen || mc.getOverlay() != null) return;
        try {
            long now = System.nanoTime();
            if (warmup == 0) {
                if (REVERSE && phase == 0) profile(true);
                warmup = now;
            }
            if (!measuring) {
                if (menuTest() && phase == 2 && benchmarkScreen instanceof net.minecraft.client.gui.screens.PauseScreen
                        && now - warmup >= 4_000_000_000L) {
                    benchmarkScreen = new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player);
                    mc.setScreen(benchmarkScreen);
                }
                if (now - warmup < (phase == 0 ? 55L : metroTest() ? 12L : 6L) * 1_000_000_000L) return;
                if (triple() && WAIT_FOR_CHUNKS && !ready) {
                    if (now < nextReadinessCheck) return;
                    nextReadinessCheck = now + 10_000_000_000L;
                    // Passive check only. Never request chunks or change the server distances.
                    var center = mc.player.chunkPosition();
                    int missing = 0;
                    for (int dx = -31; dx <= 31; dx++) for (int dz = -31; dz <= 31; dz++)
                        if (dx * dx + dz * dz <= 31 * 31 && !mc.level.getChunkSource().hasChunk(center.x+dx,center.z+dz)) missing++;
                    LOG.info("FACTORY readiness loaded={} missingInterior={}",
                        mc.level.getChunkSource().getLoadedChunksCount(),missing);
                    if (missing > 0) return;
                    if(CULL_AB) CullTrial.wall(mc,net.minecraft.world.level.block.Blocks.STONE);
                    if(BANK_AB && BankTrial.PARTICLES) BankTrial.verifySpace(true);
                    ready = true;
                    warmup = now;
                    return;
                }
                if(BANK_AB && BankTrial.PARTICLES && phase==0) BankTrial.verifySpace(false);
                verifyResolution(mc);
                if (triple()) {
                    int view = mc.options.getEffectiveRenderDistance();
                    String dh = Files.readString(Path.of("config/DistantHorizons.toml"));
                    boolean lod = dh.lines().anyMatch(line -> line.trim().equals("lodChunkRenderDistanceRadius = 256"));
                    boolean extreme=dh.contains("horizontalQuality = \"EXTREME\"") && dh.contains("verticalQuality = \"EXTREME\"") && dh.contains("enableCaveCulling = false");
                    LOG.info("FACTORY view={} dh256={} extreme={} loaded={}", view, lod, extreme, mc.level.getChunkSource().getLoadedChunksCount());
                    if(BANK_AB && !extreme) throw new AssertionError("Expected DH Extreme without cave culling");
                    if (view != 32 || !lod) throw new AssertionError("Expected 32/256");
                }
                inspect(mc);
                if (MODE.equals("telemetry") || ((nearView() || metroTest()) && phase == 0)) {
                    var dispatcher=net.neoforged.neoforge.client.ClientCommandHandler.getDispatcher();
                    String action=switch(phase){case 0 -> "start";case 1 -> "mark";default -> "stop";};
                    if(dispatcher.execute("slopium telemetry "+action,
                            net.neoforged.neoforge.client.ClientCommandHandler.getSource())!=1)
                        throw new AssertionError("Telemetry failed: "+action);
                }
                if (Boolean.getBoolean("slopium.factoryJfr") && (triple() || phase == 2)) {
                    recording = new Recording();
                    recording.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(4));
                    recording.enable("jdk.NativeMethodSample").withPeriod(java.time.Duration.ofMillis(10));
                    recording.enable("jdk.GCPhasePause");
                    recording.enable("jdk.CPULoad").withPeriod(java.time.Duration.ofSeconds(1));
                    recording.start();
                }
                if(BANK_AB) bankTrial=new BankTrial(mc,phase);
                if(CULL_AB) trial=new CullTrial(mc,phase);
                times.clear();
                stages.clear();
                draws.clear();
                countDraws = Boolean.getBoolean("slopium.factoryBreakdown");
                ticks = 0;
                glGenQueries(queries);
                issued = collected = 0;
                gpuSpan = 0;
                tickCost = renderCost = 0;
                if (Boolean.getBoolean("slopium.factoryLoad")) {
                    load = new FactoryLoad();
                    load.sample(System.nanoTime(),0,0,0,0,stages);
                }
                if (triple() && (Boolean.getBoolean("slopium.factoryUploads") || Boolean.getBoolean("slopium.factoryStream"))) uploads = new UploadTrial(phase);
                firstTick = mc.level.getGameTime();
                start = last = System.nanoTime();
                measuring = true;
                return;
            }
            if (bankTrial!=null) bankTrial.record(mc,now-start);
            if (trial!=null) trial.record(mc,now-start);
            if (uploads != null) uploads.record(now - start, now - last);
            times.add((now - last) * 1e-6);
            renderCost += now-renderStart;
            if (load != null) load.sample(now,times.size(),tickCost,renderCost,gpuSpan,stages);
            last = now;
            verifyResolution(mc);
            long seconds = metroTest() ? 20 : 10;
            if (phase == 2) {
                if (Boolean.getBoolean("slopium.factorySustained")) seconds = 120;
                else if (Boolean.getBoolean("slopium.factoryLong")) seconds = 60;
            }
            if (BANK_AB) seconds=BankTrial.SECONDS;
            if (CULL_AB) seconds=CullTrial.SECONDS;
            if (now - start < seconds * 1_000_000_000L) return;
            if (uploads != null) {
                uploads.close();
                uploads = null;
            }
            if (bankTrial!=null) { bankTrial.close();bankTrial=null; }
            if (trial!=null) { trial.close();trial=null; }
            var sorted = times.stream().mapToDouble(Double::doubleValue).sorted().toArray();
            int[] perSecond = new int[(int)seconds];
            double elapsed = 0;
            for (double ms : times) {
                elapsed += ms;
                int second = (int)(elapsed/1000);
                if (second < perSecond.length) perSecond[second]++;
            }
            LOG.info("FACTORY completed frames per second={}", Arrays.toString(perSecond));
            LOG.info("FACTORY {} {} phase={} frames={} fps={} p50={} p95={} p99={} worldTicks={} particles={} camera={}",
                id, MODE, phase, sorted.length, sorted.length * 1e9 / (now - start), sorted[sorted.length / 2],
                sorted[(int)(sorted.length * .95)], sorted[(int)(sorted.length * .99)],
                mc.level.getGameTime() - firstTick, mc.particleEngine.countParticles(), mc.gameRenderer.getMainCamera().getPosition());
            Path output = mc.gameDirectory.toPath().resolve("factory-" + id + "-" + phase);
            glDeleteQueries(queries);
            countDraws = false;
            draws.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue()[0])).limit(12)
                .forEach(e -> LOG.info("FACTORY draw={} msPerFrame={} callsPerFrame={}", e.getKey().getSimpleName(),
                    e.getValue()[0]/1e6/sorted.length, (double)e.getValue()[1]/sorted.length));
            stages.forEach((stage, cost) -> LOG.info("FACTORY stage={} meanMs={}", stage, cost/1e6/sorted.length));
            LOG.info("FACTORY GPU timestamp spanMs={} samples={} vsync={} resolution={}x{}",
                gpuSpan/Math.max(1,collected),collected,mc.options.enableVsync().get(),
                mc.getMainRenderTarget().width,mc.getMainRenderTarget().height);
            if (panelTest())
                LOG.info("FACTORY panel paths skipped total={}", Class.forName("dev.slopium.client.SlopiumStats").getField("factoryPathsSkipped").getLong(null));
            LOG.info("FACTORY phase={} ticks={} tickMs={} renderMs={} otherMsPerFrame={} within16ms67={}%",
                phase,ticks,tickCost/1e6/Math.max(1,ticks),renderCost/1e6/sorted.length,
                (now-start-tickCost-renderCost)/1e6/sorted.length,
                Arrays.stream(sorted).filter(t -> t <= 1000.0/60).count()*100.0/sorted.length);
            Files.writeString(Path.of(output + ".json"), new com.google.gson.Gson().toJson(times));
            if (recording != null) {
                recording.stop();
                recording.dump(Path.of(output + ".jfr"));
                recording.close();
                recording = null;
            }
            try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { shot.writeToFile(Path.of(output + ".png")); }
            measuring = false;
            warmup = 0;
            if ((nearView() || metroTest()) && phase == 2)
                net.neoforged.neoforge.client.ClientCommandHandler.getDispatcher().execute("slopium telemetry stop",
                    net.neoforged.neoforge.client.ClientCommandHandler.getSource());
            if (++phase == 3) {
                if (triple()) { MeshReplay.measure(mc); WindowReplay.verify(mc); }
                if (menuTest()) mc.setScreen(null);
                if (REVERSE) profile(false);
                mc.stop();
            }
            else if (cityTest() || panelTest()) {
                if (menuTest()) {
                    benchmarkScreen = phase == 1 ? new net.minecraft.client.gui.screens.ChatScreen("")
                        : new net.minecraft.client.gui.screens.PauseScreen(true);
                    mc.setScreen(benchmarkScreen);
                } else profile((phase == 1) != REVERSE);
            }
        } catch (Exception ex) {
            if(bankTrial!=null)bankTrial.close();
            if(trial!=null)trial.close();
            if (uploads != null) uploads.close();
            throw new AssertionError("Factory trial failed", ex);
        }
    }

    static void cityDraws(boolean enable, int frames) {
        countDraws = enable;
        if (!enable) draws.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue()[0])).limit(8)
            .forEach(e -> LOG.info("CITY draw {} us/frame={} calls/frame={}",e.getKey().getSimpleName(),
                e.getValue()[0]/1000/frames,e.getValue()[1]/frames));
        draws.clear();
    }

    private void inspect(Minecraft mc) throws Exception {
        var running = new TreeMap<String,Integer>();
        for (var pos : machines) if (mc.level.getBlockEntity(pos) instanceof KineticBlockEntity be && be.getSpeed() != 0)
            running.merge(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString(), 1, Integer::sum);
        var manager = VisualizationManager.getOrThrow(mc.level);
        var storage = ((VisualManagerImpl<?,?>)manager.blockEntities()).getStorage();
        LOG.info("FACTORY backend={} visuals={} particles={} running={}", Backend.REGISTRY.getId(BackendManager.currentBackend()),
            storage.getAllVisuals().size(), mc.particleEngine.countParticles(), running);
        if (panelTest()) {
            int links = 0;
            for (int y=96;y<102;y++) for (int z=114;z<132;z++) {
                if (mc.level.getBlockEntity(new BlockPos(61,y+lift(),z)) instanceof com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlockEntity board)
                    for (var panel : board.panels.values()) if (panel.isActive()) links += panel.targetedBy.size();
            }
            LOG.info("FACTORY panel active links={}",links);
            if (links != 648 || !panelView) throw new AssertionError("Incomplete panel wall");
        }
        if (!triple() && (MODE.equals("district") || urban()) && (running.getOrDefault("create:shaft",0) < (urban() ? 21504 : 12288) + 153
                || storage.getAllVisuals().size() < 11500))
            throw new AssertionError("Incomplete district load");
        if (triple()) {
            LOG.info("FACTORY range={} camera={}",phase,mc.gameRenderer.getMainCamera().getPosition());
            for (int dz : new int[]{0,-48,48}) {
                var copy = new TreeMap<String,Integer>();
                for (var pos : machines) if (pos.getZ() >= 102+dz && pos.getZ() < 149+dz
                    && mc.level.getBlockEntity(pos) instanceof KineticBlockEntity be && be.getSpeed()!=0)
                    copy.merge(BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString(),1,Integer::sum);
                LOG.info("FACTORY copy={} drills={} belts={} chains={} shafts={}",dz,copy.get("create:mechanical_drill"),
                    copy.get("create:belt"),copy.get("create:chain_conveyor"),copy.get("create:shaft"));
                if (copy.getOrDefault("create:mechanical_drill",0)!=196 || copy.getOrDefault("create:belt",0)!=1415
                    || copy.getOrDefault("create:chain_conveyor",0)!=25 || copy.getOrDefault("create:shaft",0)<153)
                    throw new AssertionError("Incomplete running copy " + dz);
            }
        } else if (running.getOrDefault("create:mechanical_drill",0) != 196 || running.getOrDefault("create:belt",0) != 1415
            || running.getOrDefault("create:chain_conveyor",0) != 25 || running.getOrDefault("create:shaft",0) < 153
            // Panel benchmark checks all 648 paths and the running machines above. Looking
            // upward changes the visible Flywheel population relative to the factory view.
            || storage.getAllVisuals().size() < (panelTest() ? 1000 : 3000)) throw new AssertionError("Incomplete running factory");
        if (!MODE.equals("baseline")) {
            var config = Class.forName("dev.slopium.client.SlopiumConfig").getMethod("get").invoke(null);
            var terrain = Class.forName("dev.slopium.terrain.TerrainBackend").getMethod("status").invoke(null);
            LOG.info("FACTORY terrain={} config={}", terrain, new com.google.gson.Gson().toJson(config));
            if (!config.getClass().getField("frameGenerationMode").get(config).toString().equals("OFF"))
                throw new AssertionError("Frame generation on");
        }
    }
}
