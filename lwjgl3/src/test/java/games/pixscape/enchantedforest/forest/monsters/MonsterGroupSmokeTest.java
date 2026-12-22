package games.pixscape.enchantedforest.forest.monsters;

import com.artemis.Aspect;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.ValidationFiles;
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.loot.LootChecks;
import games.pixscape.enchantedforest.forest.loot.LootController;
import games.pixscape.enchantedforest.forest.loot.LootKind;
import games.pixscape.enchantedforest.forest.loot.LootSystem;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.forest.mage.SpellCalibration;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.GameObjectFactory;
import games.pixscape.runtime.api.GameObjectInstance;
import games.pixscape.runtime.api.GameObjectMemberInfo;
import games.pixscape.runtime.api.MemberPlacement;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.GameObjectComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.tools.events.EventBus;

import java.util.Random;

/** Actual hierarchy scaling, eight-actor scheduling and shared combat wiring. */
public final class MonsterGroupSmokeTest extends ApplicationAdapter {
    private GameProgress progress = new GameProgress();
    private ForestBounds terrain;
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private OrthographicCamera camera;
    private MageController mageController;
    private EntityRef mage;
    private CameraAPI follow;
    private MonsterGroup group;
    private LootSystem loot;
    private EventBus.Subscription drops;
    private int deliveries;
    private int assertions;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration c = new Lwjgl3ApplicationConfiguration();
        c.setTitle("Enchanted Forest - alternating enemies check");
        c.setWindowedMode(1280, 720);
        c.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new MonsterGroupSmokeTest(), c);
    }
    @Override public void create() {
        camera = new OrthographicCamera(1280, 720); camera.update();
        engine = new PixscapeEngine().setWorldCamera(camera);
        LootSystem.configureWorld(engine);
        engine.loadProject(Gdx.files.internal("."));
        loading = engine.beginLoadScene(ForestTestSupport.sceneName());
    }
    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        try {
            terrain = ForestBounds.fromGround(engine);
            mageController = new MageController(engine, terrain);
            mage = engine.api().entities().requireName("mage");
            follow = ForestTestSupport.follow(engine, terrain, mageController.transform());
            checkRootQuery();
            group = seededGroup(64117);
            bindLoot();
            var observer = group.onDisappearance(this::checkReleasedActor);
            step(0, 0, 0);
            check(count() == 0, "previews removed once before group starts");
            checkRootQuery();
            checkDefinitions();
            checkSpatialSizes();
            EntityRef[] roots = new EntityRef[MonsterGroup.COUNT];
            for (int i = 0; i < MonsterGroup.COUNT; i++) {
                step(0, 0, 3.99f);
                check(group.spawned == i, "spawn interval is four active seconds");
                step(0, 0, 0);
                check(group.spawned == i, "pause freezes spawn schedule");
                step(0, 0, .02f);
                check(group.spawned == i + 1 && count() == i + 1, "one additional actor per interval");
                MonsterController actor = group.monsters[i];
                check(actor.kind == (i % 2 == 0 ? MonsterKind.MONSTER : MonsterKind.SPIDER),
                    "spawn order strictly alternates monster then spider");
                roots[i] = actor.instance().root();
                checkRootQuery();
                for (int j = 0; j < i; j++) {
                    check(roots[j].exists(), "later spawns do not remove earlier monsters");
                    check(Math.hypot(actor.spawnX - group.monsters[j].spawnX, actor.spawnY - group.monsters[j].spawnY) >= 160,
                        "spawn positions are distinct and spaced apart");
                    check(Math.abs(actor.size - group.monsters[j].size) > .02f, "each monster has a distinct slight size variation");
                }
                check(actor.brain.health == 3, "every spawned creature starts with three health units");
                check(actor.size >= .8999f && actor.size <= 1.1001f, "size stays within ten percent");
                check(Math.abs(roots[i].transform().scaleX() - actor.size) < .001f, "instance root carries uniform scale");
                AABBComponent box = engine.getWorld().getMapper(AABBComponent.class).get(actor.visual().entityId());
                float hw = camera.viewportWidth * camera.zoom / 2, hh = camera.viewportHeight * camera.zoom / 2;
                check(box.minX >= camera.position.x - hw && box.maxX <= camera.position.x + hw
                    && box.minY >= camera.position.y - hh && box.maxY <= camera.position.y + hh, "scaled sprite is fully visible at spawn");
                check(terrain.contains(box.minX, box.minY) && terrain.contains(box.maxX, box.maxY)
                    && terrain.contains(box.minX, box.maxY) && terrain.contains(box.maxX, box.minY),
                    "scaled sprite stays inside forest");
                EntityRef owner = actor.visual().spatial().resolvedOwner();
                Vector2 center = owner.transform().localToWorld(0, 0, new Vector2());
                float angle = owner.transform().rotationRad();
                float fx = center.x + owner.spatial().footprintOffsetX() * (float) Math.cos(angle)
                    - owner.spatial().footprintOffsetY() * (float) Math.sin(angle);
                float fy = center.y + owner.spatial().footprintOffsetX() * (float) Math.sin(angle)
                    + owner.spatial().footprintOffsetY() * (float) Math.cos(angle);
                check(Math.hypot(fx - actor.brain.x, fy - actor.brain.y) < .02f,
                    "scaled Spatial ground point matches movement and hit detection");
            }
            checkRoster();
            snapshot("eight-enemies");
            step(0, 0, 20);
            check(group.spawned == 8 && count() == 8, "eight total enemies, no endless spawning");
            checkStaff();

            MageTestDriver.cancel(mageController); step(0, 0, 0);
            Vector2 chantGround = mageGround();
            for (int i = 0; i < group.spawned; i++) {
                MonsterBrain b = group.monsters[i].brain;
                b.state = MonsterBrain.State.CHASE; b.elapsed = 0; b.revision++;
                b.x = chantGround.x + (i % 2 == 0 ? 90 : -90); b.y = chantGround.y;
            }
            int healthBeforeChant = mageController.health();
            step(0, MageTestDriver.chant(), .01f);
            for (MonsterController actor : group.monsters) check(actor.brain.state == MonsterBrain.State.IDLE,
                "I holds every monster and spider in idle even at attack range");
            step(0, MageTestDriver.chant(), 2.7f);
            for (MonsterController actor : group.monsters) check(actor.brain.state == MonsterBrain.State.ANGER,
                "both species animate anger while immobilized");
            step(0, MageTestDriver.chant(), 2.28f);
            check(mageController.health() == healthBeforeChant, "immobilized enemies cannot damage mage");
            step(0, MageTestDriver.chant(), .02f);
            check(mageController.incantationStep() > 0 && mageController.incantationStep() < .02f,
                "the last step straddles the end of the chant");
            for (MonsterController actor : group.monsters) {
                check(actor.brain.state == MonsterBrain.State.CHASE && actor.brain.elapsed == 0,
                    "the free portion starts chase without skipping its first pose");
                check(actor.visual().animation().stateTime() == 0, "the visual follows the new clip clock");
            }
            MageTestDriver.cancel(mageController); step(0, 0, 0);

            // Retiring one actor must not detach the shared spell listener for the others.
            group.monsters[0].dispose();
            step(0, 0, 0);
            MageTestDriver.emit(mageController, false, 0);
            check(group.monsters[0].activeShots() == 0, "retired actor receives no projectiles");
            for (int i = 1; i < MonsterGroup.COUNT; i++) check(group.monsters[i].activeShots() == 1, "spell delivered to every surviving actor");
            // Expire the test projectile, then exercise independent rotation-hit cooldowns.
            step(0, 0, .01f); // First update consumes the emission frame's initial age (zero here).
            step(0, 0, 1);
            MageTestDriver.cancel(mageController); step(0, 0, 0);
            Vector2 ground = mageGround();
            for (int i = 1; i < MonsterGroup.COUNT; i++) {
                MonsterBrain b = group.monsters[i].brain;
                b.health = MonsterBrain.MAX_HEALTH; b.state = MonsterBrain.State.CHASE; b.elapsed = 0; b.revision++;
                b.x = ground.x + (i == 1 ? -90 : i == 2 ? 90 : 900); b.y = ground.y;
            }
            int scoreBeforeSpin = progress.gold();
            step(0, MageTestDriver.spin(), .01f);
            check(progress.gold() == scoreBeforeSpin, "two enemies hit award no points before collection");
            check(group.monsters[1].rotationHits == 1 && group.monsters[2].rotationHits == 1,
                "same rotation can hurt two separate monsters");
            step(0, MageTestDriver.spin(), 1.01f);
            ground = mageGround();
            group.monsters[1].brain.x = ground.x - 90; group.monsters[2].brain.x = ground.x + 90;
            step(0, MageTestDriver.spin(), .01f);
            check(group.monsters[1].rotationHits == 2 && group.monsters[2].rotationHits == 2,
                "each monster independently allows repeated rotation impacts");
            check(group.monsters[1].brain.health == 1 && group.monsters[2].brain.health == 1,
                "both species survive two impacts with one health unit");
            step(0, MageTestDriver.spin(), 1.01f);
            ground = mageGround();
            group.monsters[1].brain.x = ground.x - 90; group.monsters[2].brain.x = ground.x + 90;
            step(0, MageTestDriver.spin(), .01f);
            check(group.monsters[1].rotationHits == 3 && group.monsters[2].rotationHits == 3
                && group.monsters[1].brain.health == 0 && group.monsters[2].brain.health == 0,
                "third impact during same rotation kills both species");
            check(progress.gold() == scoreBeforeSpin, "even lethal hits await loot collection");
            step(0, MageTestDriver.spin(), 1.01f);
            expect(group.monsters[1], "spider_dead");
            expect(group.monsters[2], "monster_disappears");
            check(LootChecks.piles(loot).size == 0, "neither death nor disappearance starts with a reward");
            float deathTime = group.monsters[1].brain.elapsed;
            step(0, 0, 0);
            check(group.monsters[1].brain.elapsed == deathTime, "pause freezes spider death");
            stepMonsterClip(.66f); snapshot("spider-dead");
            expect(group.monsters[1], "spider_dead");
            stepMonsterClip(.66f); expect(group.monsters[1], "spider_dead");
            check(LootChecks.piles(loot).size == 1 && group.monsters[2].brain.state == MonsterBrain.State.DONE,
                "only the monster has completed its disappearance");
            check(deliveries == 1, "one notification for the first disappearance");
            checkDrop(LootChecks.piles(loot).first(), group.monsters[2]);
            stepMonsterClip(.02f); expect(group.monsters[1], "spider_disappears");
            stepMonsterClip(.33f); snapshot("spider-disappears");
            check(roots[1].exists(), "spider remains for full disappearance");
            stepMonsterClip(.34f);
            check(!roots[1].exists() && !roots[2].exists(), "both hierarchies removed after their death sequences");
            check(LootChecks.piles(loot).size == 2, "monster and spider each leave one pile at disappearance, never at the lethal hit");
            check(LootChecks.kind(LootChecks.piles(loot).first()) == LootKind.GOLD && LootChecks.kind(LootChecks.piles(loot).peek()) == LootKind.GOLD,
                "monster and spider drop only gold");
            checkDrop(LootChecks.piles(loot).peek(), group.monsters[1]);
            group.update(.01f);
            check(group.spawned == 8 && LootChecks.piles(loot).size == 2, "completed slots never duplicate a reward");
            check(deliveries == 2, "one notification per completed disappearance");
            group.dispose();
            check(!observer.active() && !drops.active(), "group disposal detaches both listeners");
            step(0, 0, 10);
            check(LootChecks.piles(loot).size == 2, "disposal creates no loot and finished enemies cannot duplicate it");
            for (LootController pile : LootChecks.piles(loot)) {
                MagePose pose = mageController.transform();
                MageTestDriver.moveBy(pose, LootChecks.x(pile) - pose.groundX(), LootChecks.y(pile) - pose.groundY());
                loot.update(.01f);
            }
            loot.update(.86f);
            loot.update(2);
            check(LootChecks.piles(loot).size == 0 && progress.gold() == scoreBeforeSpin + 40 && progress.diamonds() == 0,
                "collecting two defeated enemies awards forty gold and no diamonds");
            check(count() == 0, "group disposal removes every remaining hierarchy");
            group = new MonsterGroup(engine, mageController, terrain);
            group.dispose(); step(0, 0, 30);
            check(group.spawned == 0 && count() == 0, "disposed schedule cannot spawn later");
            group = new MonsterGroup(engine, mageController, terrain);
            step(0, 0, 5);
            check(group.spawned == 1, "one live monster before target removal");
            mage.remove();
            engine.update(0); engine.render();
            check(!mage.exists(), "target removal published before group update");
            group.update(5);
            engine.update(0); engine.render();
            check(group.spawned == 1 && count() == 0, "missing mage retires the group without another spawn");
            checkRetryAndOrder();
            checkMissingVisual();
            checkCrossing(64117, 3);
            check(deliveries == 2, "previous visit receives no later disappearances");
            System.out.println("MonsterGroupSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }

    private void bindLoot() {
        loot = engine.system(LootSystem.class);
        loot.bind(mageController, progress, new GameHud(engine, mageController, progress));
        drops = group.onDisappearance(loot::dropGold);
    }

    private void checkReleasedActor(float x, float y) {
        check(deliveries < 2, "unexpected disappearance");
        MonsterController actor = group.monsters[deliveries == 0 ? 2 : 1];
        // The controller releases its handle before delivery. ECS removal may still be pending.
        check(actor.instance() == null && actor.visual() == null, "controller released before callback");
        check(x == actor.brain.x && y == actor.brain.y, "final ground coordinates");
        deliveries++;
    }

    // The mage crosses each site only on the step that finishes the disappearances.
    private void checkCrossing(long seed, int count) {
        reloadForest(seed);
        for (int i = 0; i < count; i++) {
            group.update(4);
            publish();
            check(group.spawned == i + 1, "spawn crossing fixture " + i);
        }

        MagePose pose = mageController.transform();
        float start = pose.groundX(), y = pose.groundY();
        loot.update(0);
        for (int i = 0; i < count; i++) {
            MonsterBrain brain = placeEnemy(i, 350 + 10 * i, 0);
            brain.state = MonsterBrain.State.DISAPPEARING;
            brain.elapsed = 10;
            brain.health = 0;
        }
        group.update(0);
        check(LootChecks.piles(loot).size == 0, "paused disappearance cannot drop gold");

        MageTestDriver.moveBy(pose, 800, 0);
        group.update(.1f);
        Array<LootController> piles = LootChecks.piles(loot);
        check(piles.size == count, "missing gold before the first loot sweep");
        for (int i = 0; i < count; i++) {
            LootController pile = piles.get(i);
            check(LootChecks.x(pile) == start + (350 + 10 * i) && LootChecks.y(pile) == y,
                "disappearance FIFO and position " + i);
            check(!LootChecks.requested(pile), "pickup cannot precede the sweep");
        }
        loot.update(.1f);
        for (LootController pile : piles) {
            check(LootChecks.requested(pile), "the only crossing must reserve every pile");
        }
        group.update(.01f);
        check(piles.size == count, "completed slots cannot drop again");
        loot.update(.76f);
        loot.update(.64f);
        check(progress.gold() == 0, "no credit before arrival");
        loot.update(.011f);
        check(progress.gold() == count, "first arrival in each pile");
        loot.update(.5f);
        check(progress.gold() == 20 * count && piles.size == 0, "all arrivals credited once");
    }

    private void checkDrop(LootController pile, MonsterController actor) {
        check(LootChecks.x(pile) == actor.brain.x && LootChecks.y(pile) == actor.brain.y, "gold belongs to " + actor.kind);
    }

    private MonsterGroup seededGroup(long seed) {
        MonsterGroup result = new MonsterGroup(engine, mageController, terrain, new Random(seed));
        try {
            MonsterChecks.seed(result, seed);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        return result;
    }

    private static Random spawnRandom(MonsterController actor) {
        return (Random) field(field(actor, "spawnSearch"), "random");
    }

    private static Object field(Object owner, String name) {
        try {
            java.lang.reflect.Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(name, e);
        }
    }

    // Before spawn six, slots 1 and 2 strike together. Recoil from the closer slot 2
    // changes the camera, subsequent spawn sites and which actors start new attacks.
    private void checkRoster() {
        checkSlot(0, 0.95714283f, 3, 1560.6132f, 5239.148f, 9206555571820408902L, 5710971524215971317L);
        checkSlot(1, 0.9285714f, 1, 1831.5658f, 5601.1147f, 5638355525037572716L, -6331332014169934296L);
        checkSlot(2, 0.9f, 0, 1883.9146f, 5279.2725f, -4757814312888686439L, 8092817961886228830L);
        checkSlot(3, 1.0142857f, 1, 1454.5472f, 5441.3765f, -6047975427650348980L, -2321477295951159382L);
        checkSlot(4, 1.0428572f, 2, 1022.60767f, 5141.8076f, -4677579939927678716L, 1664021230046675486L);
        checkSlot(5, 0.98571426f, 2, 1341.8911f, 5128.3477f, -7341833430528712224L, 1667326196480043742L);
        checkSlot(6, 1.0714285f, 3, 1981.9165f, 5146.04f, -7695453988936155714L, 2027567696630973606L);
        checkSlot(7, 1.1f, 0, 2314.1853f, 5149.7773f, 2353514451644468559L, 2030872667359309159L);
    }

    private void checkSlot(int index, float size, int sector, float x, float y, long siteDraw, long attackDraw) {
        MonsterController actor = group.monsters[index];
        check(actor.spawnCount == 1 && actor.size == size && (int) field(actor, "preferredSide") == sector,
            "size, sector and count at slot " + index);
        check(actor.spawnX == x && actor.spawnY == y, "original site at slot " + index);
        check(spawnRandom(actor).nextLong() == siteDraw && actor.brain.attackRandom.nextLong() == attackDraw,
            "independent random streams at slot " + index);
    }

    private void reloadForest() {
        reloadForest(64117);
    }

    private void reloadForest(long seed) {
        group.dispose();
        check(!drops.active(), "no loot listener survives the visit");
        loot.cancel();
        mageController.dispose();
        engine.loadScene(ForestTestSupport.sceneName());
        progress = new GameProgress();
        terrain = ForestBounds.fromGround(engine);
        mageController = new MageController(engine, terrain);
        mage = mageController.actor();
        MageTestDriver.placeAt(mageController.transform(), 4000, 4000);
        follow = ForestTestSupport.follow(engine, terrain, mageController.transform());
        group = seededGroup(seed);
        bindLoot();
        publish();
    }

    private void publish() {
        engine.update(0);
        engine.render();
    }

    private void checkRetryAndOrder() {
        reloadForest();
        float width = camera.viewportWidth, height = camera.viewportHeight;
        camera.viewportWidth = camera.viewportHeight = 100;
        follow.zoom(terrain.zoomFor(camera.viewportWidth, camera.viewportHeight));
        group.update(20);
        publish();
        MonsterController a = group.monsters[0], b = group.monsters[1];
        check(group.spawned == 0 && a.spawnCount == 0 && count() == 0, "no site in a tiny viewport");
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        follow.zoom(terrain.zoomFor(camera.viewportWidth, camera.viewportHeight));
        group.update(.99f);
        check(group.spawned == 0, "retry waits a full second");
        group.update(.02f);
        publish();
        check(group.spawned == 1 && count() == 1 && a.spawnCount == 1, "same candidate retries once");
        group.update(20);
        publish();
        check(group.spawned == 2 && count() == 2 && b.spawnCount == 1, "a long step cannot burst-spawn");

        for (boolean reverse : new boolean[]{false, true}) {
            checkOrder(reverse, false, 100, 13.8843f);
            checkOrder(reverse, false, 80, -13.8843f);
            checkOrder(reverse, true, 65, 13.8843f);
            checkCompetingJets(reverse);
            checkChantEnd(reverse);
        }
        checkRemovalAndReload(a, b);
    }

    private void resetCombat() {
        MageTestDriver.cancel(mageController);
        MageTestDriver.placeAt(mageController.transform(), 4000, 4000);
        MageTestDriver.stepMage(mageController, 0, MageTestDriver.right(), 0);
        try {
            java.lang.reflect.Field health = MageController.class.getDeclaredField("health");
            health.setAccessible(true);
            health.setInt(mageController, 10);
            java.lang.reflect.Field cooldown = MonsterController.class.getDeclaredField("rotationHitCooldown");
            cooldown.setAccessible(true);
            cooldown.setFloat(group.monsters[0], 0);
            cooldown.setFloat(group.monsters[1], 0);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void checkOrder(boolean reverse, boolean spin, float spiderX, float expectedRecoil) {
        MonsterController a = group.monsters[0], b = group.monsters[1];
        resetCombat();
        stageAttack(0, spin ? 4 - a.brain.attackRange : -100, 101, 8f / 12);
        stageAttack(1, spiderX, 202, spin ? 0 : 1);
        MageTestDriver.stepMage(mageController, .01f, 0, spin ? MageTestDriver.spin() : 0);
        follow.sync();
        mageController.syncEffects();
        check(mageController.rotationContactActive() == spin, "same offensive window before traversal");
        float start = mageController.transform().x();
        updatePair(reverse);
        check(mageController.health() == 9 && !mageController.rotationContactActive(),
            "a single hit interrupts the mage after contacts");
        check(mageController.transform().x() == start, "recoil waits for the next mage step");
        check(a.brain.attackVariant == 1 && Math.abs(a.brain.attackDelay - .40185f) < .00001f
            && b.brain.attackVariant == 0 && Math.abs(b.brain.attackDelay - .51379f) < .00001f,
            "attack draws stay attached to their actors");
        publish();
        MageTestDriver.stepMage(mageController, .01f, 0, 0);
        float recoil = mageController.transform().x() - start;
        String result = (reverse ? "BA" : "AB") + " spin=" + spin + " spiderX=" + spiderX
            + " mageHP=" + mageController.health() + " recoil=" + recoil
            + " spider=" + b.brain.state + "/" + b.brain.health;
        System.out.println("Combat " + result);
        check(a.brain.attackImpact && a.brain.health == 3, "A strikes in both orders");
        if (spin) {
            check(b.brain.state == MonsterBrain.State.HURT && b.brain.health == 2,
                "rotation reaches B before the mage is interrupted: " + result);
        } else {
            check(b.brain.attackImpact && b.brain.health == 3, "both attacks reach their marker");
        }
        check(Math.abs(recoil - expectedRecoil) < .001f, "unexpected recoil: " + result);

        // Remove invulnerability so it cannot hide a replayed losing strike.
        MageTestDriver.cancel(mageController);
        group.update(0);
        updatePair(reverse);
        check(mageController.health() == 9 && !a.brain.attackImpact && !b.brain.attackImpact,
            "neither strike carries over to another step");
    }

    private void checkCompetingJets(boolean reverse) {
        MonsterController a = group.monsters[0], b = group.monsters[1];
        resetCombat();
        stageAttack(0, -60, 101, 8f / 12);
        stageAttack(1, 100, 202, 1);
        follow.sync();
        int hits = a.acceptedHits;
        a.emitted(a.brain.x, a.brain.y + 70, true, 0);
        Array<?> shots = (Array<?>) field(a, "shots");
        Object older = shots.first();
        a.emitted(a.brain.x, a.brain.y + 70, true, 0);
        updatePair(reverse);
        check(a.activeShots() == 1 && shots.first() == older && a.acceptedHits == hits + 1,
            "only the newest overlapping jet is consumed");
        check(a.brain.state == MonsterBrain.State.HURT && a.brain.health == 2 && !a.brain.attackImpact,
            "the jet interrupts the closer attacker");
        check(b.brain.attackImpact && mageController.health() == 9, "the other swing still lands");
        float start = mageController.transform().x();
        MageTestDriver.stepMage(mageController, .01f, 0, 0);
        check(mageController.transform().x() < start, "only the surviving strike from the right applies recoil");
        SpellCalibration spell = mageController.effects().spell();
        group.update(spell.life() + spell.emission());
        check(a.activeShots() == 0 && a.acceptedHits == hits + 1, "the older jet expires during hurt");
    }

    private void checkChantEnd(boolean reverse) {
        resetCombat();
        MageTestDriver.stepMage(mageController, 4.995f, 0, MageTestDriver.chant());
        stageAttack(0, -100, 101, 8f / 12);
        stageAttack(1, 100, 202, 1);
        MageTestDriver.stepMage(mageController, .01f, 0, MageTestDriver.chant());
        mageController.syncEffects();
        float held = mageController.incantationStep();
        check(held > 0 && held < .01f, "the chant expires during this step");
        updatePair(reverse);
        for (int i = 0; i < 2; i++) {
            MonsterBrain brain = group.monsters[i].brain;
            check(!brain.attackImpact && brain.state == MonsterBrain.State.CHASE && brain.elapsed == 0,
                "each actor processes the held interval before resuming pursuit");
        }
        check(mageController.health() == 10, "the chant interrupted both attacks");
    }

    private void updatePair(boolean reverse) {
        MonsterController a = group.monsters[0], b = group.monsters[1];
        // Permute only the traversal, after input, placement, emission and random seeding.
        if (reverse) {
            group.monsters[0] = b;
            group.monsters[1] = a;
        }
        try {
            group.update(.01f);
        } finally {
            group.monsters[0] = a;
            group.monsters[1] = b;
        }
    }

    private void stageAttack(int index, float offset, long seed, float duration) {
        MonsterBrain brain = placeEnemy(index, offset, 0);
        brain.state = MonsterBrain.State.CHASE;
        brain.attackRandom.setSeed(seed);
        if (duration == 0) return;
        brain.update(.001f, mageController.transform().groundX(), mageController.transform().groundY(), terrain);
        check(brain.state == MonsterBrain.State.ATTACK, "in range before impact");
        brain.elapsed = duration * .5f - .005f;
    }

    private void checkRemovalAndReload(MonsterController a, MonsterController b) {
        PreparedMonster monster = a.prepared(), spider = b.prepared();
        group.emitted(0, 0, false, 0);
        check(a.activeShots() == 1 && b.activeShots() == 1, "one live jet per target");
        GameObjectInstance old = b.instance();
        EntityRef root = old.root(), child = b.visual();
        int id = root.entityId();
        old.despawn();
        publish();
        group.update(.01f);
        check(!root.exists() && !child.exists() && b.instance() == null && b.visual() == null
            && b.activeShots() == 0 && b.brain.state == MonsterBrain.State.DONE, "external removal releases the target");
        check(group.spawned == 2 && LootChecks.piles(loot).size == 0, "retirement keeps the schedule and awards nothing");

        checkRecycledId(spider, old, root, child, id);
        EntityRef first = a.instance().root(), visual = a.visual();
        check(a.activeShots() == 1, "the survivor still owns its jet");
        reloadForest();
        check(!first.exists() && !visual.exists() && a.instance() == null && a.activeShots() == 0,
            "scene exit retires references and returns outstanding jets");
        check(a.prepared() == null && b.prepared() == null, "retired actors release their prepared types");
        check(group.spawned == 0 && count() == 0 && LootChecks.piles(loot).size == 0, "new forest has no old actors or rewards");
        checkDefinitions();
        checkNewVisit(monster, group.monsters[0].prepared());
        checkNewVisit(spider, group.monsters[1].prepared());
        checkInterruptedSpawn();
        group.update(4);
        publish();
        check(group.spawned == 1 && group.monsters[0].spawnCount == 1 && group.monsters[0].visual().exists()
            && count() == 1 && LootChecks.piles(loot).size == 0, "the failed slot can retry exactly once");
    }

    private void checkRecycledId(PreparedMonster type, GameObjectInstance old, EntityRef root, EntityRef child, int id) {
        GameObjectFactory factory = type.factory;
        boolean reused = false;
        for (int attempt = 0; attempt < 32 && !reused; attempt++) {
            GameObjectInstance next = factory.spawn(4000, 4000, mageController.transform().layer());
            publish();
            EntityRef member = next.requireMember(type.kind.member);
            reused = next.root().entityId() == id || member.entityId() == id;
            if (reused) {
                old.despawn();
                root.remove();
                child.remove();
                publish();
                check(!root.exists() && next.exists() && member.exists(), "stale handles cannot retire a reused ID");
            }
            next.despawn();
            publish();
        }
        check(reused, "exercise actual Artemis ID reuse");
    }

    private void checkMissingVisual() {
        // The previous retry created the first actor in a fresh forest.
        group.update(4);
        publish();
        MonsterController attacker = group.monsters[0], survivor = group.monsters[1];
        placeEnemy(0, 90, 0).state = MonsterBrain.State.CHASE;
        placeEnemy(1, 900, 0).state = MonsterBrain.State.CHASE;
        survivor.visual().sprite().setVisible(false);
        group.update(.01f);
        publish();
        check(attacker.brain.state == MonsterBrain.State.ATTACK && mageController.health() == 10,
            "armed attack before visual removal");
        PreparedMonster type = attacker.prepared();
        GameObjectInstance old = attacker.instance();
        EntityRef root = old.root(), child = attacker.visual();
        int id = root.entityId();
        group.emitted(0, 0, false, 0);
        check(attacker.activeShots() == 1 && survivor.activeShots() == 1, "both targets own a jet");
        child.remove();
        publish();
        check(!child.exists() && root.exists(), "only the animated member was removed");

        int firstDamage = 0, impacts = 0;
        boolean retiredImmediately = false;
        for (int tick = 1; tick <= 30; tick++) {
            step(0, 0, .01f);
            if (tick == 1) {
                retiredImmediately = !root.exists() && attacker.instance() == null && attacker.visual() == null
                    && attacker.prepared() == null && attacker.activeShots() == 0
                    && attacker.brain.state == MonsterBrain.State.DONE && survivor.activeShots() == 1;
            }
            if (attacker.brain.attackImpact) impacts++;
            if (mageController.health() < 10 && firstDamage == 0) firstDamage = tick;
        }
        System.out.println("Missing visual: firstDamage=" + firstDamage + " hp=" + mageController.health()
            + " impacts=" + impacts + " retiredImmediately=" + retiredImmediately + " piles=" + LootChecks.piles(loot).size);
        check(firstDamage == 0 && impacts == 0 && mageController.health() == 10, "removed member cannot strike");
        check(retiredImmediately && count() == 1 && LootChecks.piles(loot).size == 0, "external loss retires only that actor");
        check(survivor.visual().exists() && survivor.instance().exists(), "hiding a sprite keeps the actor alive");
        int revision = attacker.brain.revision;
        attacker.dispose();
        check(attacker.brain.revision == revision && group.spawned == 2, "retirement happens once");
        checkRecycledId(type, old, root, child, id);
    }

    private void checkDefinitions() {
        PreparedMonster monster = group.monsters[0].prepared(), spider = group.monsters[1].prepared();
        check(monster.kind == MonsterKind.MONSTER && spider.kind == MonsterKind.SPIDER,
            "each kind owns a separate definition");
        for (int i = 0; i < group.monsters.length; i++) {
            MonsterController actor = group.monsters[i];
            check(actor.prepared() == (i % 2 == 0 ? monster : spider), "shared definition at slot " + i);
            check(field(actor.brain, "attacks") == field(group.monsters[i % 2].brain, "attacks"),
                "attack durations are read-only and shared by kind");
        }
    }

    private void checkNewVisit(PreparedMonster old, PreparedMonster fresh) {
        check(old != fresh && old.factory != fresh.factory && old.member != fresh.member,
            "new visit resolves new World resources for " + old.kind);
        try {
            old.factory.nodeCount();
            throw new AssertionError("retired factory still usable");
        } catch (IllegalStateException expected) {
            check(fresh.factory.nodeCount() > 0, "only the current factory is usable");
        }
    }

    private void checkInterruptedSpawn() {
        MonsterController actor = group.monsters[0];
        int entities = engine.getWorld().getAspectSubscriptionManager().get(Aspect.all()).getEntities().size();
        // Inject an unowned clip only in this test, after validation. The hierarchy is already
        // spawned, scaled and bound when the Runtime rejects the first animation.
        AnimationDefinition[] clips = (AnimationDefinition[]) field(actor.prepared(), "clips");
        int index = MonsterBrain.State.APPEARING.ordinal();
        AnimationDefinition original = clips[index];
        clips[index] = group.monsters[1].prepared().clip(MonsterBrain.State.APPEARING, -1);
        try {
            group.update(4);
            throw new AssertionError("expected the Runtime to reject a spider clip on the monster");
        } catch (IllegalArgumentException expected) {
            check(actor.instance() == null && actor.visual() == null, "failed binding releases the hierarchy");
        } finally {
            clips[index] = original;
        }
        publish();
        check(engine.getWorld().getAspectSubscriptionManager().get(Aspect.all()).getEntities().size() == entities
            && count() == 0, "no orphan root or member after a failed appearance");
        check(group.spawned == 0 && actor.spawnCount == 0 && actor.brain.state == MonsterBrain.State.WAITING
            && LootChecks.piles(loot).size == 0, "failed appearance leaves the same slot pending without reward");
    }

    private void checkStaff() {
        MageTestDriver.cancel(mageController);
        step(0, 0, 0);
        check(mage.animation().hasAnimation("mage_baton", null), "Murmures mage owns the prepared staff animation");
        float fps = engine.api().animations().definition("mage_baton").fps() * AnimationSpeed.mage();
        Vector2 ground = mageGround();
        for (int side : new int[]{1, -1}) {
            int facing = side > 0 ? MageTestDriver.right() : MageTestDriver.left(), opposite = side > 0 ? MageTestDriver.left() : MageTestDriver.right();
            for (int i = 0; i < group.spawned; i++) placeEnemy(i, 1250, 0);
            MonsterBrain target = placeEnemy(side > 0 ? 0 : 1, side * 160, 12);
            int emissions = MageTestDriver.emissions(mageController);
            step(opposite, 0, 0);
            step(facing, MageTestDriver.staff(), 10.5f / fps);
            check(mage.animation().frame() == 10 && !mage.animation().isLooping()
                && target.health == 3, "new horizontal key wins, no early hit");
            mageController.suspend();
            step(opposite, MageTestDriver.staff(), 0);
            check(mage.animation().frame() == 10, "suspension freezes the wind-up");
            step(opposite, MageTestDriver.staff(), .5f / fps);
            check(mage.animation().frame() == 11 && mage.sprite().flipX() == (side < 0),
                "reversing input cannot turn the impact");
            check(target.health == 2 && target.state == MonsterBrain.State.HURT, "one staff damage");
            check(mageGround().epsilonEquals(ground, .01f) && MageTestDriver.emissions(mageController) == emissions
                && !MageTestDriver.hasVortex(mageController), "stationary strike with no spell effects");
            camera.zoom = .65f;
            camera.position.add(side * 70, 65, 0);
            camera.update();
            ScreenUtils.clear(.035f, .065f, .055f, 1);
            engine.update(0); engine.render();
            snapshot(side > 0 ? "staff-right" : "staff-left");
            follow.zoom(terrain.zoomFor(camera.viewportWidth, camera.viewportHeight));
            float startX = target.x, staffTravel = 0;
            for (int i = 0; i < 6; i++) staffTravel += hurtStep(target, opposite, MageTestDriver.staff(), .84f / fps);
            check(mage.sprite().flipX() == (side > 0) && mage.animation().isPlaying()
                && mageController.staffImpactDirection() == 0, "walk immediately resumes with opposite flip");
            check((target.x - startX) * side > 0, "staff pushes away from the mage");
            staffTravel += hurtStep(target, opposite, MageTestDriver.staff(), .01f);
            check((mageGround().x - ground.x) * side < 0, "holding B allows walking after recovery");
            MageTestDriver.moveBy(mageController.transform(), ground.x - mageGround().x, 0);
            staffTravel += finishHurt(target, MageTestDriver.staff());
            check(Math.abs(staffTravel - 65) < .02f, "staff recoil is 65 px");
            check(target.health == 2 && mageController.staffImpactDirection() == 0, "held B never repeats");
            step(facing, 0, 0);
            for (int i = 0; i < 60 && target.health == 2; i++) step(0, MageTestDriver.spell(), 1f / 60);
            check(target.health == 1 && target.state == MonsterBrain.State.HURT, "lightning follows staff");
            float distance = finishHurt(target, 0);
            check(Math.abs(distance - 45) < .02f, "lightning restores 45 px recoil");
            System.out.println("HURT travel, side=" + side + ", staff=" + staffTravel + ", lightning=" + distance);
            step(0, 0, 1);
        }

        step(MageTestDriver.left(), 0, 0);
        step(MageTestDriver.up(), 0, 0);
        MonsterBrain monster = placeEnemy(0, -150, 0), spider = placeEnemy(1, -140, -16);
        MonsterBrain behind = placeEnemy(2, 45, 0), far = placeEnemy(3, -300, 0);
        MonsterBrain deep = placeEnemy(4, -120, -100), overlap = placeEnemy(5, 0, 0);
        step(MageTestDriver.left() | MageTestDriver.right(), MageTestDriver.staff(), 13f / fps);
        check(mage.sprite().flipX() && monster.health == 2 && spider.health == 2 && overlap.health == 2,
            "ambiguous input after vertical facing uses last horizontal and hits all targets on skipped frame");
        check(behind.health == 3 && far.health == 3 && deep.health == 3, "reject behind, distant and off-lane targets");
        step(0, MageTestDriver.staff(), 4f / fps);
        check(overlap.x < ground.x && mage.sprite().flipX(), "coincident recoil and idle follow strike direction");
        step(0, 0, 0);
        for (int i = 1; i < group.spawned; i++) placeEnemy(i, 1250, 0);
        placeEnemy(0, -130, 0);
        step(0, MageTestDriver.staff(), 10f / fps);
        check(mage.animation().frame() == 10, "wind-up reaches frame 10");
        check(mageController.receiveHit(1, 0), "hurt interrupts wind-up");
        step(0, MageTestDriver.staff(), 3f / fps);
        check(monster.health == 3 && mageController.staffImpactDirection() == 0, "interrupted strike cannot hit");
    }

    private float hurtStep(MonsterBrain target, int keys, int buttons, float dt) {
        check(target.state == MonsterBrain.State.HURT, "measure recoil before pursuit resumes");
        float x = target.x, y = target.y;
        step(keys, buttons, dt);
        return (float) Math.hypot(target.x - x, target.y - y);
    }

    private float finishHurt(MonsterBrain target, int buttons) {
        float distance = 0;
        for (int i = 0; i < 100 && target.state == MonsterBrain.State.HURT; i++)
            distance += hurtStep(target, 0, buttons, .02f);
        check(target.state != MonsterBrain.State.HURT, "hurt completes");
        return distance;
    }

    private MonsterBrain placeEnemy(int index, float dx, float dy) {
        MonsterBrain b = group.monsters[index].brain;
        b.state = MonsterBrain.State.IDLE; b.elapsed = 0; b.revision++;
        b.health = MonsterBrain.MAX_HEALTH; b.left = dx > 0;
        b.x = mageController.transform().groundX() + dx;
        b.y = mageController.transform().groundY() + dy;
        return b;
    }

    private void expect(MonsterController actor, String animation) {
        int actual = engine.getWorld().getMapper(AssetRefComponent.class).get(actor.visual().entityId()).assetId;
        check(actual == engine.api().animations().definition(animation).assetId(), "expected " + animation);
    }
    private Vector2 mageGround() {
        SpatialFootprintComponent f = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        float angle = MageTestDriver.rotation(mageController.transform());
        return new Vector2(mageController.transform().x() + f.localOffsetXPx * (float) Math.cos(angle) - f.localOffsetYPx * (float) Math.sin(angle),
            mageController.transform().y() + f.localOffsetXPx * (float) Math.sin(angle) + f.localOffsetYPx * (float) Math.cos(angle));
    }
    private void checkSpatialSizes() {
        for (MonsterKind kind : new MonsterKind[]{MonsterKind.MONSTER, MonsterKind.SPIDER}) {
            PreparedMonster prepared = group.monsters[kind == MonsterKind.MONSTER ? 0 : 1].prepared();
            GameObjectMemberInfo member = prepared.member;
            MemberPlacement prediction = new MemberPlacement();
            float baseRadius = 0, baseRange = 0;
            for (float size : new float[]{1f, .9f, 1.1f}) {
                member.copyPlacement(size, prediction);
                MonsterController actor = new MonsterController(engine, mageController, terrain, group, 0, size, 0, prepared);
                spawnRandom(actor).setSeed(64118);
                try {
                    check(actor.spawnNow(), "size probe spawns on the actor layer");
                    engine.update(0);
                    engine.render();
                    EntityRef owner = actor.visual().spatial().resolvedOwner();
                    checkPrediction(actor, owner, prediction, size);
                    Vector2 contact = owner.transform().localToWorld(0, 0, new Vector2());
                    contact.add(new Vector2(owner.spatial().footprintOffsetX(), owner.spatial().footprintOffsetY())
                        .rotateRad(owner.transform().rotationRad()));
                    check(contact.dst(actor.brain.x, actor.brain.y) < .02f, "gameplay and Spatial contact agree");
                    float radius = owner.spatial().footprintRadius();
                    float reach = actor.brain.attackRange - mageController.transform().footRadius() - MonsterBrain.ATTACK_GAP;
                    if (size == 1) {
                        baseRadius = radius;
                        baseRange = reach;
                    }
                    check(actor.visual().spatial().participatesInRenderOrder(), "Spatial sorting stays enabled");
                    check(Math.abs(radius - baseRadius * size) < .001f, "radius scaled once");
                    check(Math.abs(reach - baseRange * size) < .001f, "reach scaled once");
                    System.out.println(kind + " size=" + size + " ground=" + contact
                        + " radius=" + radius + " attackRange=" + actor.brain.attackRange);
                } finally {
                    actor.dispose();
                    engine.update(0);
                }
            }
        }
    }

    private void checkPrediction(MonsterController actor, EntityRef owner, MemberPlacement p, float size) {
        EntityRef visual = actor.visual(), root = actor.instance().root();
        check(p.footprint == MemberPlacement.Footprint.OWN && owner.entityId() == visual.entityId(),
            "exported visual owns its footprint");
        check(p.width == 384 && p.height == 512 && p.originX == 192 && p.originY == 256,
            "authored geometry is independent of root size");
        check(p.originX == visual.transform().originX() && p.originY == visual.transform().originY(),
            "spawned visual pivot matches the prediction");
        float x = root.transform().x(), y = root.transform().y();
        Vector2 world = visual.transform().localToWorld(0, 0, new Vector2());
        check(world.dst(x + p.ownerX, y + p.ownerY) < .002f, "Spatial owner position");
        check(Math.abs(owner.transform().rotationRad() - p.ownerRotationRad) < .00001f, "Spatial rotation");
        check(Math.abs(owner.spatial().footprintOffsetX() - p.footprintOffsetX * size) < .001f
            && Math.abs(owner.spatial().footprintOffsetY() - p.footprintOffsetY * size) < .001f
            && Math.abs(owner.spatial().footprintRadius() - p.footprintRadius * size) < .001f,
            "the factory applies the requested size once to authored Spatial lengths");
        // Placement uses the affine rotation. Live Spatial uses LibGDX's sine table.
        Vector2 feet = new Vector2();
        check(p.footprintCenter(size, feet) && feet.add(x, y).dst(actor.brain.x, actor.brain.y) < .002f,
            "prepared feet predict the gameplay contact");
        float dx = p.footprintOffsetX * size, dy = p.footprintOffsetY * size;
        float c = MathUtils.cos(p.ownerRotationRad), s = MathUtils.sin(p.ownerRotationRad);
        float centerX = world.x + dx * c - dy * s;
        float centerY = world.y + dx * s + dy * c;
        check(visual.spatial().center(world) && world.x == centerX && world.y == centerY,
            "published center uses the scaled offsets in the owner's frame");
        System.out.println(actor.kind + " size=" + size + " feet=" + feet + " spatial=" + world);
        for (int i = 0; i < 4; i++) {
            float u = ((i & 1) == 0 ? 0 : p.width) - p.originX;
            float v = ((i & 2) == 0 ? 0 : p.height) - p.originY;
            Vector2 expected = new Vector2(u, v);
            p.frame.applyTo(expected);
            visual.transform().localToWorld(u, v, world);
            check(world.dst(expected.add(x, y)) < .002f, "prepared corner matches spawned visual");
        }
    }

    private void stepMonsterClip(float seconds) { step(0, 0, seconds / AnimationSpeed.monsters()); }
    private void step(int keys, int buttons, float dt) {
        MageTestDriver.stepMage(mageController, dt, keys, buttons); follow.sync(); mageController.syncEffects(); group.update(dt);
        ScreenUtils.clear(.035f, .065f, .055f, 1); engine.update(dt); engine.render();
    }
    // Compare the public query with the independent ECS inventory after publication.
    private void checkRootQuery() {
        var world = engine.getWorld();
        var objects = world.getMapper(GameObjectComponent.class);
        int matches = 0;
        for (MonsterKind kind : MonsterKind.values()) {
            var seen = new java.util.HashSet<Integer>();
            for (EntityRef root : engine.api().gameObjects().findRoots(kind.prefix)) {
                check(root.exists() && seen.add(root.entityId()), "live, unique Game Object root");
                check(kind.asset.equals(objects.get(root.entityId()).sourceAssetId), "correct source asset");
                matches++;
            }
        }
        check(matches == count(), "public query covers every published monster and spider");
    }

    private int count() {
        IntBag ids = engine.getWorld().getAspectSubscriptionManager().get(Aspect.all(GameObjectComponent.class)).getEntities();
        int count = 0;
        for (int i = 0; i < ids.size(); i++) if (MonsterKind.owns(
                engine.getWorld().getMapper(GameObjectComponent.class).get(ids.get(i)).sourceAssetId)) count++;
        return count;
    }
    private void snapshot(String name) {
        Pixmap p = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(ValidationFiles.file(name + ".png"), p, -1, true); p.dispose();
    }
    private void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    @Override public void dispose() {
        if (group != null) group.dispose();
        if (mageController != null) mageController.dispose();
        if (engine != null) engine.dispose();
    }
}
