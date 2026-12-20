package games.pixscape.enchantedforest;

import com.artemis.Aspect;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.GameObjectMemberInfo;
import games.pixscape.runtime.api.MemberPlacement;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.GameObjectComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.loading.SceneLoadHandle;

import static games.pixscape.enchantedforest.MageActions.STAFF;
import static games.pixscape.enchantedforest.MageLocomotion.*;

/** Actual hierarchy scaling, eight-actor scheduling and shared combat wiring. */
public final class MonsterGroupSmokeTest extends ApplicationAdapter {
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private OrthographicCamera camera;
    private MageController mageController;
    private EntityRef mage;
    private ForestCamera follow;
    private MonsterGroup group;
    private GoldLootSystem loot;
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
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
        engine.loadProject(Gdx.files.internal("."));
        loading = engine.beginLoadScene(EnchantedForestGame.SCENE);
    }
    @Override public void render() {
        loading.update();
        if (loading.isFailed()) throw new IllegalStateException("Scene failed", loading.failure());
        if (!loading.isReady()) return;
        try {
            mageController = new MageController(engine);
            mage = engine.api().entities().requireName("mage");
            follow = new ForestCamera(engine, camera, mageController.transform());
            group = new MonsterGroup(engine, mageController, follow.bounds);
            loot = engine.getWorld().getSystem(GoldLootSystem.class);
            loot.bind(mageController); group.setLoot(loot);
            step(0, 0, 0);
            check(count() == 0, "previews removed once before group starts");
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
                check(follow.bounds.contains(box.minX, box.minY) && follow.bounds.contains(box.maxX, box.maxY)
                    && follow.bounds.contains(box.minX, box.maxY) && follow.bounds.contains(box.maxX, box.minY),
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
            snapshot("eight-enemies");
            step(0, 0, 20);
            check(group.spawned == 8 && count() == 8, "eight total enemies, no endless spawning");
            checkStaff();

            mageController.cancelAction(); step(0, 0, 0);
            Vector2 chantGround = mageGround();
            for (int i = 0; i < group.spawned; i++) {
                MonsterBrain b = group.monsters[i].brain;
                b.state = MonsterBrain.State.CHASE; b.elapsed = 0; b.revision++;
                b.x = chantGround.x + (i % 2 == 0 ? 90 : -90); b.y = chantGround.y;
            }
            int healthBeforeChant = mageController.health();
            step(0, MageActions.INCANTATION, .01f);
            for (MonsterController actor : group.monsters) check(actor.brain.state == MonsterBrain.State.IDLE,
                "Backspace holds every monster and spider in idle even at attack range");
            step(0, MageActions.INCANTATION, 2.7f);
            for (MonsterController actor : group.monsters) check(actor.brain.state == MonsterBrain.State.ANGER,
                "both species animate anger while immobilized");
            step(0, MageActions.INCANTATION, 2.28f);
            check(mageController.health() == healthBeforeChant, "immobilized enemies cannot damage mage");
            step(0, MageActions.INCANTATION, .02f);
            for (MonsterController actor : group.monsters) check(actor.brain.state == MonsterBrain.State.CHASE,
                "all enemies resume when five-second incantation expires");
            mageController.cancelAction(); step(0, 0, 0);

            // Retiring one actor must not detach the shared spell listener for the others.
            group.monsters[0].dispose();
            step(0, 0, 0);
            mageController.effects().emit(false, 0);
            check(group.monsters[0].activeShots() == 0, "retired actor receives no projectiles");
            for (int i = 1; i < MonsterGroup.COUNT; i++) check(group.monsters[i].activeShots() == 1, "spell delivered to every surviving actor");
            // Expire the test projectile, then exercise independent rotation-hit cooldowns.
            step(0, 0, .01f); // First update consumes the emission frame's initial age (zero here).
            step(0, 0, 1);
            mageController.cancelAction(); step(0, 0, 0);
            Vector2 ground = mageGround();
            for (int i = 1; i < MonsterGroup.COUNT; i++) {
                MonsterBrain b = group.monsters[i].brain;
                b.health = MonsterBrain.MAX_HEALTH; b.state = MonsterBrain.State.CHASE; b.elapsed = 0; b.revision++;
                b.x = ground.x + (i == 1 ? -90 : i == 2 ? 90 : 900); b.y = ground.y;
            }
            int scoreBeforeSpin = mageController.score();
            step(0, MageActions.ROTATION, .01f);
            check(mageController.score() == scoreBeforeSpin, "two enemies hit award no points before collection");
            check(group.monsters[1].rotationHits == 1 && group.monsters[2].rotationHits == 1,
                "same rotation can hurt two separate monsters");
            step(0, MageActions.ROTATION, 1.01f);
            ground = mageGround();
            group.monsters[1].brain.x = ground.x - 90; group.monsters[2].brain.x = ground.x + 90;
            step(0, MageActions.ROTATION, .01f);
            check(group.monsters[1].rotationHits == 2 && group.monsters[2].rotationHits == 2,
                "each monster independently allows repeated rotation impacts");
            check(group.monsters[1].brain.health == 1 && group.monsters[2].brain.health == 1,
                "both species survive two impacts with one health unit");
            step(0, MageActions.ROTATION, 1.01f);
            ground = mageGround();
            group.monsters[1].brain.x = ground.x - 90; group.monsters[2].brain.x = ground.x + 90;
            step(0, MageActions.ROTATION, .01f);
            check(group.monsters[1].rotationHits == 3 && group.monsters[2].rotationHits == 3
                && group.monsters[1].brain.health == 0 && group.monsters[2].brain.health == 0,
                "third impact during same rotation kills both species");
            check(mageController.score() == scoreBeforeSpin, "even lethal hits await loot collection");
            step(0, MageActions.ROTATION, 1.01f);
            expect(group.monsters[1], "spider_dead");
            expect(group.monsters[2], "monster_disappears");
            float deathTime = group.monsters[1].brain.elapsed;
            step(0, 0, 0);
            check(group.monsters[1].brain.elapsed == deathTime, "pause freezes spider death");
            stepMonsterClip(.66f); snapshot("spider-dead");
            expect(group.monsters[1], "spider_dead");
            stepMonsterClip(.66f); expect(group.monsters[1], "spider_dead");
            stepMonsterClip(.02f); expect(group.monsters[1], "spider_disappears");
            stepMonsterClip(.33f); snapshot("spider-disappears");
            check(roots[1].exists(), "spider remains for full disappearance");
            stepMonsterClip(.34f);
            check(!roots[1].exists() && !roots[2].exists(), "both hierarchies removed after their death sequences");
            check(loot.piles.size == 2, "monster and spider each leave one pile at disappearance, never at the lethal hit");
            check(loot.piles.first().kind == LootKind.GOLD && loot.piles.peek().kind == LootKind.GOLD,
                "monster and spider drop only gold");
            check(Math.abs(loot.piles.get(1).worldX - group.monsters[1].brain.x) < .01f,
                "spider loot is anchored at its final ground position");
            group.dispose(); step(0, 0, 10);
            check(loot.piles.size == 2, "disposal creates no loot and finished enemies cannot duplicate it");
            for (GoldLootController pile : loot.piles) {
                MagePose pose = mageController.transform();
                pose.moveBy(pile.worldX - pose.groundX(), pile.worldY - pose.groundY());
                loot.updateLoot(.01f);
            }
            loot.updateLoot(.86f);
            loot.updateLoot(2);
            check(loot.piles.size == 0 && mageController.score() == scoreBeforeSpin + 40 && mageController.diamonds() == 0,
                "collecting two defeated enemies awards forty gold and no diamonds");
            check(count() == 0, "group disposal removes every remaining hierarchy");
            group = new MonsterGroup(engine, mageController, follow.bounds);
            group.dispose(); step(0, 0, 30);
            check(group.spawned == 0 && count() == 0, "disposed schedule cannot spawn later");
            group = new MonsterGroup(engine, mageController, follow.bounds);
            step(0, 0, 5);
            check(group.spawned == 1, "one live monster before target removal");
            mage.remove();
            engine.update(0); engine.render();
            check(!mage.exists(), "target removal published before group update");
            group.update(5);
            engine.update(0); engine.render();
            check(group.spawned == 1 && count() == 0, "missing mage retires the group without another spawn");
            System.out.println("MonsterGroupSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }
    private void checkStaff() {
        mageController.cancelAction();
        step(0, 0, 0);
        check(mage.animation().hasAnimation("mage_baton", null), "Murmures mage owns the prepared staff animation");
        float fps = engine.api().animations().definition("mage_baton").fps() * AnimationSpeed.MAGE;
        Vector2 ground = mageGround();
        for (int side : new int[]{1, -1}) {
            int facing = side > 0 ? RIGHT : LEFT, opposite = side > 0 ? LEFT : RIGHT;
            for (int i = 0; i < group.spawned; i++) placeEnemy(i, 1250, 0);
            MonsterBrain target = placeEnemy(side > 0 ? 0 : 1, side * 160, 12);
            int emissions = mageController.effects().totalEmissions;
            step(opposite, 0, 0);
            step(facing, STAFF, 10.5f / fps);
            check(mage.animation().frame() == 10 && !mage.animation().isLooping()
                && target.health == 3, "new horizontal key wins, no early hit");
            mageController.suspend();
            step(opposite, STAFF, 0);
            check(mage.animation().frame() == 10, "suspension freezes the wind-up");
            step(opposite, STAFF, .5f / fps);
            check(mage.animation().frame() == 11 && mage.sprite().flipX() == (side < 0),
                "reversing input cannot turn the impact");
            check(target.health == 2 && target.state == MonsterBrain.State.HURT, "one staff damage");
            check(mageGround().epsilonEquals(ground, .01f) && mageController.effects().totalEmissions == emissions
                && !mageController.effects().hasVortex(), "stationary strike with no spell effects");
            camera.zoom = .65f;
            camera.position.add(side * 70, 65, 0);
            camera.update();
            ScreenUtils.clear(.035f, .065f, .055f, 1);
            engine.update(0); engine.render();
            snapshot(side > 0 ? "staff-right" : "staff-left");
            follow.resize();
            float startX = target.x, staffTravel = 0;
            for (int i = 0; i < 6; i++) staffTravel += hurtStep(target, opposite, STAFF, .84f / fps);
            check(mage.sprite().flipX() == (side > 0) && mage.animation().isPlaying()
                && mageController.staffImpactDirection() == 0, "walk immediately resumes with opposite flip");
            check((target.x - startX) * side > 0, "staff pushes away from the mage");
            staffTravel += hurtStep(target, opposite, STAFF, .01f);
            check((mageGround().x - ground.x) * side < 0, "holding B allows walking after recovery");
            mageController.transform().moveBy(ground.x - mageGround().x, 0);
            staffTravel += finishHurt(target, STAFF);
            check(Math.abs(staffTravel - 65) < .02f, "staff recoil is 65 px");
            check(target.health == 2 && mageController.staffImpactDirection() == 0, "held B never repeats");
            step(facing, 0, 0);
            for (int i = 0; i < 60 && target.health == 2; i++) step(0, MageActions.SPELL, 1f / 60);
            check(target.health == 1 && target.state == MonsterBrain.State.HURT, "lightning follows staff");
            float distance = finishHurt(target, 0);
            check(Math.abs(distance - 45) < .02f, "lightning restores 45 px recoil");
            System.out.println("HURT travel, side=" + side + ", staff=" + staffTravel + ", lightning=" + distance);
            step(0, 0, 1);
        }

        step(LEFT, 0, 0);
        step(UP, 0, 0);
        MonsterBrain monster = placeEnemy(0, -150, 0), spider = placeEnemy(1, -140, -16);
        MonsterBrain behind = placeEnemy(2, 45, 0), far = placeEnemy(3, -300, 0);
        MonsterBrain deep = placeEnemy(4, -120, -100), overlap = placeEnemy(5, 0, 0);
        step(LEFT | RIGHT, STAFF, 13f / fps);
        check(mage.sprite().flipX() && monster.health == 2 && spider.health == 2 && overlap.health == 2,
            "ambiguous input after vertical facing uses last horizontal and hits all targets on skipped frame");
        check(behind.health == 3 && far.health == 3 && deep.health == 3, "reject behind, distant and off-lane targets");
        step(0, STAFF, 4f / fps);
        check(overlap.x < ground.x && mage.sprite().flipX(), "coincident recoil and idle follow strike direction");
        step(0, 0, 0);
        for (int i = 1; i < group.spawned; i++) placeEnemy(i, 1250, 0);
        placeEnemy(0, -130, 0);
        step(0, STAFF, 10f / fps);
        check(mage.animation().frame() == 10, "wind-up reaches frame 10");
        check(mageController.receiveHit(1, 0), "hurt interrupts wind-up");
        step(0, STAFF, 3f / fps);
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
        float angle = mageController.transform().rotationRad();
        return new Vector2(mageController.transform().x() + f.localOffsetXPx * (float) Math.cos(angle) - f.localOffsetYPx * (float) Math.sin(angle),
            mageController.transform().y() + f.localOffsetXPx * (float) Math.sin(angle) + f.localOffsetYPx * (float) Math.cos(angle));
    }
    private void checkSpatialSizes() {
        for (MonsterKind kind : new MonsterKind[]{MonsterKind.MONSTER, MonsterKind.SPIDER}) {
            GameObjectMemberInfo member = engine.api().gameObjects().prepare(kind.asset).requireMemberInfo(kind.member);
            MemberPlacement prediction = new MemberPlacement();
            float baseRadius = 0, baseRange = 0;
            for (float size : new float[]{1f, .9f, 1.1f}) {
                member.copyPlacement(size, prediction);
                MonsterController actor = new MonsterController(engine, mageController, follow.bounds, group, size, 0, kind);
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
                    float reach = actor.brain.attackRange - mageController.transform().footRadius - MonsterBrain.ATTACK_GAP;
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
            "the game applies the requested size once to authored Spatial lengths");
        for (int i = 0; i < 4; i++) {
            float u = ((i & 1) == 0 ? 0 : p.width) - p.originX;
            float v = ((i & 2) == 0 ? 0 : p.height) - p.originY;
            Vector2 expected = new Vector2(u, v);
            p.frame.applyTo(expected);
            visual.transform().localToWorld(u, v, world);
            check(world.dst(expected.add(x, y)) < .002f, "prepared corner matches spawned visual");
        }
    }

    private void stepMonsterClip(float seconds) { step(0, 0, seconds / AnimationSpeed.MONSTERS); }
    private void step(int keys, int buttons, float dt) {
        mageController.update(dt, keys, buttons); follow.follow(); mageController.syncEffects(); group.update(dt);
        ScreenUtils.clear(.035f, .065f, .055f, 1); engine.update(dt); engine.render();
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
        PixmapIO.writePNG(Gdx.files.local("../validation/local/" + name + ".png"), p, -1, true); p.dispose();
    }
    private void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    @Override public void dispose() {
        if (group != null) group.dispose();
        if (mageController != null) mageController.dispose();
        if (engine != null) engine.dispose();
    }
}
