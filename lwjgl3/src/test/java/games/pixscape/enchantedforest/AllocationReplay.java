package games.pixscape.enchantedforest;

import com.artemis.Aspect;
import com.artemis.EntitySubscription;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.ScreenUtils;
import com.sun.management.ThreadMXBean;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.ParticleEmitterComponent;
import games.pixscape.runtime.component.PixscapeIdentityComponent;
import games.pixscape.runtime.component.TiledLayerComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.loading.SceneLoadPhase;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.system.RenderParticleSyncSystem;
import games.pixscape.runtime.tiled.TileChunk;
import games.pixscape.runtime.tiled.animation.TileAnimationDefData;
import jdk.jfr.Recording;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Random;

/** Desktop-only fixed-step Murmures replay. Run in a fresh JVM for each mode and route. */
public final class AllocationReplay extends ApplicationAdapter {
    private static volatile Object witness;
    private static final long SEED = 64117;
    private static final float DT = 1f / 60;
    private final int warm = Integer.getInteger("warm", 1000);
    private final int frames = Integer.getInteger("frames", 1000);
    private final boolean moving = Boolean.getBoolean("moving");
    private final String mode = System.getProperty("mode", "off");
    private final String output = System.getProperty("output");
    private final boolean lit = !mode.equals("off");
    private final boolean forward = mode.equals("forward");
    private final OrthographicCamera camera = new OrthographicCamera();
    private final PixscapeEngine engine = new PixscapeEngine().setWorldCamera(camera).setForwardLighting(forward);
    private final boolean detail = Boolean.getBoolean("detail");
    private long callbackStart, callbackBytes, worldEnd;
    private int inserted, removed;
    private final Runnable afterWorld = () -> worldEnd = bytes();
    private SceneLoadHandle loading;
    private MageController mage;
    private ForestCamera follow;
    private FlyingCreatureController[] creatures;
    private MonsterGroup monsters;
    private ElfAppearanceController elves;
    private GoldLootSystem loot;
    private GameHud hud;
    private TileChunk chunk;
    private int cell, loads;
    private ThreadMXBean bean;
    private long thread;
    private BufferPoolMXBean direct;

    public static void main(String[] args) throws Exception {
        File jar = new File(PixscapeEngine.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        System.out.println("Runtime " + jar + " " + System.getProperty("mode") + " moving=" + Boolean.getBoolean("moving"));
        if (!jar.getCanonicalFile().equals(new File(System.getProperty("runtime")).getCanonicalFile())) {
            throw new AssertionError("Unexpected Runtime");
        }
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar.toPath()));
        StringBuilder sha = new StringBuilder(64);
        for (byte b : digest) sha.append(String.format("%02x", b & 255));
        System.out.println("Runtime SHA-256 " + sha);
        if (!sha.toString().equalsIgnoreCase(System.getProperty("runtimeSha256"))) {
            throw new AssertionError("Unexpected Runtime digest");
        }
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(960, 540);
        config.setInitialVisible(false);
        config.useVsync(false);
        config.setForegroundFPS(0);
        config.disableAudio(true);
        config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new AllocationReplay(), config);
    }

    private long bytes() {
        long n = bean.getThreadAllocatedBytes(thread);
        if (n < 0) {
            throw new AssertionError("Thread allocation counter unavailable");
        }
        return n;
    }

    @Override public void create() {
        thread = Thread.currentThread().getId();
        bean = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
        if (bean == null || !bean.isThreadAllocatedMemorySupported()) {
            throw new AssertionError("Thread allocation counter unsupported");
        }
        bean.setThreadAllocatedMemoryEnabled(true);
        direct = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream()
            .filter(b -> b.getName().equals("direct")).findFirst().get();
        for (int i = 0; i < 10000; i++) {
            bytes();
        }
        long start = bytes();
        long empty = bytes() - start;
        start = bytes();
        witness = new byte[1024];
        long positive = bytes() - start;
        if (empty != 0 || positive < 1024) {
            throw new AssertionError("Allocation controls failed");
        }
        System.out.println(Gdx.gl.glGetString(GL20.GL_RENDERER) + " empty=" + empty + " positive=" + positive);
        MathUtils.random.setSeed(SEED);
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        EnchantedForestGame.configureReserves(engine);
        engine.loadProject(Gdx.files.internal("."));
        engine.resize(960, 540);
        camera.zoom = ForestBounds.CAMERA_ZOOM;
        camera.update();
        loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
    }

    @Override public void render() {
        loads++;
        loading.update();
        if (!declared && loading.phase() == SceneLoadPhase.RUNTIME) {
            declareGroundAnimation();
        }
        if (loading.isFailed()) {
            throw new IllegalStateException(loading.failure());
        }
        if (!loading.isReady()) {
            return;
        }
        try {
            prepare();
            replay();
            Gdx.app.exit();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private boolean declared;

    // Step zero materializes the map. Declare playback before persistent geometry preparation.
    private void declareGroundAnimation() {
        com.artemis.World world = engine.getWorld();
        IntBag ids = world.getAspectSubscriptionManager().get(
            Aspect.all(TiledLayerComponent.class, PixscapeIdentityComponent.class)).getEntities();
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.get(i);
            if (!"Sol".equals(world.getMapper(PixscapeIdentityComponent.class).get(id).name)) {
                continue;
            }
            TiledLayerComponent layer = world.getMapper(TiledLayerComponent.class).get(id);
            if (layer.data == null) {
                return;
            }
            declared = true;
            if (layer.data.animatedChunkCount() == 0) {
                TileAnimationDefData data = new TileAnimationDefData();
                data.baseTileAssetId = layer.data.getTile(8, 8);
                data.id = data.baseTileAssetId;
                data.frameAssetIds = new int[]{data.baseTileAssetId, layer.data.getTile(9, 8)};
                data.frameDurationsMs = new int[]{100, 100};
                engine.getAnimatedTileRegistry().put(data);
                world.getSystem(games.pixscape.runtime.system.TiledAnimationSystem.class).prepareLayer(layer);
            }
            return;
        }
        throw new AssertionError("Missing Sol layer");
    }

    private void prepare() throws Exception {
        engine.setLightingEnabled(lit);
        mage = new MageController(engine);
        follow = new ForestCamera(engine, camera, mage.transform());
        creatures = FlyingCreatureController.createAll(engine, follow.bounds, SEED);
        monsters = new MonsterGroup(engine, mage, follow.bounds, new Random(SEED));
        int index = 0;
        for (MonsterController monster : monsters.monsters) {
            monster.brain.attackRandom.setSeed(SEED + index++);
            ((Random) field(field(monster, "spawnSearch"), "random")).setSeed(SEED + index++);
        }
        hud = new GameHud(engine, mage);
        loot = engine.getWorld().getSystem(GoldLootSystem.class);
        if (detail) {
            engine.api().render().world(mage.effects().groundLayer(), batch -> callbackStart = bytes());
            engine.api().render().afterHud(batch -> callbackStart = bytes());
        }
        loot.bind(mage);
        if (detail) {
            engine.api().render().world(mage.effects().spellLayer(), batch -> callbackBytes += bytes() - callbackStart);
            engine.api().render().afterHud(batch -> callbackBytes += bytes() - callbackStart);
            engine.getWorld().getAspectSubscriptionManager().get(Aspect.all()).addSubscriptionListener(
                new EntitySubscription.SubscriptionListener() {
                    public void inserted(IntBag ids) {
                        inserted += ids.size();
                    }

                    public void removed(IntBag ids) {
                        removed += ids.size();
                    }
                });
        }
        elves = new ElfAppearanceController(engine, mage, loot);
        ((Random) field(field(elves, "dance"), "random")).setSeed(SEED);
        monsters.setLoot(loot);
        int ground = engine.api().entities().requireName("Sol").entityId();
        TiledLayerComponent layer = engine.getWorld().getMapper(TiledLayerComponent.class).get(ground);
        chunk = layer.data.animatedChunkAt(0);
        cell = chunk.animatedLocalIndices.first();
        System.out.println("READY loads=" + loads + " animated=" + chunk.animatedLocalIndices.size);
    }

    private void game(int phase) {
        int keys = phase < 60 ? MageLocomotion.RIGHT : phase < 120 ? MageLocomotion.LEFT
            : phase < 160 ? MageLocomotion.UP : phase < 200 ? MageLocomotion.DOWN : 0;
        int action = phase == 15 ? MageActions.SPELL : phase == 120 ? MageActions.STAFF : 0;
        mage.update(DT, moving ? keys : 0, moving ? action : 0);
        follow.follow();
        elves.update(DT);
        mage.syncEffects();
        if (moving) {
            monsters.update(DT);
        }
        loot.updateLoot(DT);
        hud.update();
        for (FlyingCreatureController creature : creatures) {
            creature.update(DT);
        }
    }

    private void checkLoot() {
        for (int i = 0; i < 200; i++) {
            GoldLootController pile = new GoldLootController(engine.api(), 100, 100);
            long start = bytes();
            for (int step = 0; step < 60; step++) {
                pile.update(DT, true);
            }
            long allocated = bytes() - start;
            if (pile.getState() != GoldLootController.State.WAITING || (i >= 190 && allocated != 0)) {
                throw new AssertionError("Falling loot allocated " + allocated + " bytes");
            }
            pile.cancel();
        }
        System.out.println("Falling loot: 10 x 60 frames at zero bytes");
    }

    private void checkTrail() {
        MageEffects effects = mage.effects();
        for (int i = 0; i < 200; i++) {
            effects.followWalk(1, 0, 1);
            long start = bytes();
            for (int step = 0; step < 32; step++) {
                effects.followWalk(1, 0, 1);
            }
            long allocated = bytes() - start;
            if (i >= 190 && allocated != 0) {
                throw new AssertionError("Following a newly spawned trail allocated " + allocated + " bytes");
            }
            effects.finishTrail();
            engine.update(DT);
            engine.render();
        }
        System.out.println("Following trails: 10 x 32 calls at zero bytes");
    }

    private void checkIncantation() {
        MageEffects effects = mage.effects();
        final int cycles = 32, steps = 32;
        long[][] windows = new long[16][3];
        for (int i = 0; i < windows.length * cycles; i++) {
            boolean left = (i & 1) != 0;
            long a = bytes();
            effects.startIncantation(left);
            long b = bytes();
            engine.update(DT);
            engine.render();
            int stars = effects.starsEntityId(), waves = effects.wavesEntityId();
            if (stars < 0 || waves < 0 || stars == waves) throw new AssertionError("Missing paired emissions");
            long c = bytes();
            for (int j = 0; j < steps; j++) effects.updateIncantation(left, j * DT, 16);
            long d = bytes();
            effects.stopIncantation();
            long end = bytes();
            engine.update(DT);
            engine.render();
            if (engine.api().entities().existsEntityId(stars) || engine.api().entities().existsEntityId(waves)) {
                throw new AssertionError("Emissions still alive after stop");
            }
            long[] window = windows[i / cycles];
            window[0] += b - a;
            window[1] += d - c;
            window[2] += end - d;
        }
        // Keep early JVM and structural spikes visible separately from subsequent windows.
        for (int i = 0; i < windows.length; i++) {
            System.out.println("Incantation cycles " + (i * cycles) + ".." + ((i + 1) * cycles - 1)
                + " bytes: starts=" + windows[i][0] + ", " + (cycles * steps)
                + " positions=" + windows[i][1] + ", stops=" + windows[i][2]);
        }
    }

    private void checkSpell() {
        MageEffects effects = mage.effects();
        ParticleEffect copy = engine.api().particles().copyPrepared(MageEffects.SPELL_EFFECT);
        try {
            long[][] windows = new long[8][2];
            for (int i = 0; i < windows.length * 32; i++) {
                long a = bytes();
                effects.emit((i & 1) != 0, 0);
                long b = bytes();
                for (int j = 0; j < 32; j++) {
                    ((j & 1) == 0 ? effects.spell.left : effects.spell.right).configure(copy);
                }
                long c = bytes();
                windows[i / 32][0] += b - a;
                windows[i / 32][1] += c - b;
                if (effects.activeSpellCount() != 1) throw new AssertionError("Expected one projectile");
                engine.update(.05f);
                engine.render();
                engine.update(1f);
                engine.render();
                effects.update();
                if (effects.activeSpellCount() != 0) throw new AssertionError("Projectile did not expire");
            }
            for (int i = 0; i < windows.length; i++) {
                System.out.println("Spell window " + i + " bytes: 32 emissions=" + windows[i][0]
                    + ", 1024 isolated orientations=" + windows[i][1]);
            }
        } finally {
            engine.api().particles().releaseCopy(copy);
        }
    }

    private void checkOverlap() {
        com.artemis.World world = engine.getWorld();
        IntBag ids = world.getAspectSubscriptionManager().get(Aspect.all(ParticleEmitterComponent.class)).getEntities();
        int emitting = 0, fading = 0, shots = 0;
        for (int i = 0; i < ids.size(); i++) {
            ParticleEmitterComponent emitter = world.getMapper(ParticleEmitterComponent.class).get(ids.get(i));
            if (MageEffects.TRAIL.equals(emitter.effectPath)) {
                if (emitter.looping) emitting++;
                else fading++;
            }
            if (MageEffects.SPELL_EFFECT.equals(emitter.effectPath)) shots++;
        }
        if (emitting != 1 || fading != 1 || shots != 1) {
            throw new AssertionError("Step 35: emitting=" + emitting + ", fading=" + fading + ", shots=" + shots);
        }
    }

    private void replay() throws Exception {
        if (Boolean.getBoolean("checkSpell")) {
            checkSpell();
            return;
        }
        if (Boolean.getBoolean("checkIncantation")) {
            checkIncantation();
            return;
        }
        if (Boolean.getBoolean("checkTrail")) {
            checkTrail();
            return;
        }
        if (Boolean.getBoolean("checkLoot")) {
            checkLoot();
            return;
        }
        int n = 1 + warm + frames;
        long[][] rows = new long[n][21];
        Object availability = field(engine.getWorld().getSystem(RenderParticleSyncSystem.class), "particleAvailability");
        Field constructions = availability.getClass().getDeclaredField("effectConstructionCount");
        constructions.setAccessible(true);
        int preparedEffects = constructions.getInt(availability);
        int preparedRevision = lit ? engine.getFrameQueue().lighting.staticCasterRevision : 0;
        System.out.println("Prepared effects=" + preparedEffects);
        AssetRefComponent asset = engine.getWorld().getMapper(AssetRefComponent.class).get(mage.actor().entityId());
        Recording recording = null;
        if (Boolean.getBoolean("profile")) {
            recording = new Recording();
            recording.enable("jdk.ObjectAllocationOutsideTLAB").withStackTrace();
        }
        for (int i = 0; i < n; i++) {
            if (i == warm + 1 && recording != null) {
                recording.start();
            }
            ScreenUtils.clear(.035f, .065f, .055f, 1);
            long[] row = rows[i];
            long count = direct.getCount();
            long start = System.nanoTime();
            long a = bytes();
            game(i % 250);
            long b = bytes();
            engine.update(DT);
            long c = bytes();
            if (detail) {
                callbackBytes = 0;
                engine.render(afterWorld);
            } else {
                engine.render();
            }
            long d = bytes();
            long stop = System.nanoTime();
            row[0] = b - a;
            row[1] = c - b;
            row[2] = d - c;
            row[3] = stop - start;
            row[4] = direct.getCount() - count;
            row[5] = monsters.spawned;
            row[6] = mage.effects().totalEmissions;
            row[7] = mage.effects().activeSpellCount();
            row[8] = engine.getVfxState().getGrowthCount() + engine.getFrameQueue().getGrowthCount()
                + engine.getDynamicEntityRenderState().getGrowthCount();
            row[9] = engine.getVfxState().activeCount;
            row[10] = chunk.getAnimFrameIndex(cell);
            row[11] = asset.assetId;
            row[12] = engine.getRenderStats().shadowDraws;
            row[13] = lit ? engine.getFrameQueue().lighting.staticCasterRevision : 0;
            row[14] = Float.floatToIntBits(camera.position.x);
            row[15] = mage.health();
            row[16] = constructions.getInt(availability);
            row[17] = inserted;
            row[18] = removed;
            row[19] = callbackBytes;
            row[20] = detail ? d - worldEnd : 0;
            if (row[16] != preparedEffects || row[13] != preparedRevision) {
                throw new AssertionError("Unexpected effect construction or static index rebuild at " + i);
            }
            if (engine.isLightingEnabled() != lit || engine.isForwardLighting() != forward
                || engine.getRenderStats().forwardLighting != forward || lit && (row[12] == 0
                || engine.getFrameQueue().lighting.lights.size != 1 || engine.getFrameQueue().lighting.lights.first().quality == 0)) {
                throw new AssertionError("Mode mismatch at " + i + " forward=" + engine.isForwardLighting()
                    + " shadowDraws=" + row[12] + " lights=" + engine.getFrameQueue().lighting.lights.size);
            }
            if (i == 35 && moving && Boolean.getBoolean("checkOverlap")) checkOverlap();
            if (i == warm && recording == null) {
                Pixmap pixels = Pixmap.createFromFrameBuffer(0, 0, 960, 540);
                PixmapIO.writePNG(Gdx.files.absolute(output + ".png"), pixels);
                pixels.dispose();
            }
        }
        if (recording != null) {
            recording.stop();
            recording.dump(new File(output + ".jfr").toPath());
            recording.close();
        }
        try (PrintWriter out = new PrintWriter(output + ".csv")) {
            out.println("frame,game,update,render,ns,direct,spawn,emit,active,growth,vfx,tile,clip,shadow,revision,x,hp,effects,inserted,removed,callbacks,afterWorld");
            for (int i = 0; i < n; i++) {
                out.print(i - warm);
                for (long value : rows[i]) {
                    out.print(",");
                    out.print(value);
                }
                out.println();
            }
        }
        System.out.println("Finished " + output + " spawned=" + monsters.spawned + " emissions=" + mage.effects().totalEmissions);
    }

    @Override public void dispose() {
        if (monsters != null) monsters.dispose();
        if (loot != null) loot.cancel();
        if (mage != null) mage.dispose();
        engine.dispose();
    }
}
