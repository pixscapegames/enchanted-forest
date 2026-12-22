package games.pixscape.enchantedforest.forest.monsters;

import com.artemis.Aspect;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import com.badlogic.gdx.utils.ScreenUtils;
import games.pixscape.enchantedforest.ValidationFiles;
import games.pixscape.enchantedforest.forest.ForestTestSupport;
import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MageTestDriver;
import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.runtime.api.CameraAPI;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.component.AABBComponent;
import games.pixscape.runtime.component.AssetRefComponent;
import games.pixscape.runtime.component.GameObjectComponent;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.gameobject.GameObjectAsset;
import games.pixscape.runtime.gameobject.GameObjectAssetLoader;
import games.pixscape.runtime.loading.SceneLoadHandle;

/** Loads the actual export, exercises the full loop and captures rendered validation frames. */
public final class MonsterSmokeTest extends ApplicationAdapter {
    private final GameProgress progress = new GameProgress();
    private ForestBounds terrain;
    private PixscapeEngine engine;
    private SceneLoadHandle loading;
    private OrthographicCamera camera;
    private MageController mageController;
    private EntityRef mage;
    private CameraAPI follow;
    private MonsterController monster;
    private int assertions;
    private GameHud hud;

    public static void main(String[] args) {
        Lwjgl3ApplicationConfiguration c = new Lwjgl3ApplicationConfiguration();
        c.setTitle("Enchanted Forest - monster integration check");
        c.setWindowedMode(1280, 720);
        c.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.GL30, 3, 2);
        new Lwjgl3Application(new MonsterSmokeTest(), c);
    }
    @Override public void create() {
        camera = new OrthographicCamera(1280, 720);
        camera.update();
        engine = new PixscapeEngine().setWorldCamera(camera);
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
            check(engine.getActiveHud() != null, "exported HUD activates with scene");
            ProgressBar.ProgressBarStyle originalStyle = engine.getActiveHud().progressBar("progress-bar-1").getStyle();
            Color originalFill = new Color(((SpriteDrawable) originalStyle.knobBefore).getSprite().getColor());
            hud = new GameHud(engine, mageController, progress);
            expectHud(0, 100);
            Color fill = ((SpriteDrawable) engine.getActiveHud().progressBar("progress-bar-1").getStyle().knobBefore).getSprite().getColor();
            check(fill.r > .8f && fill.g < .2f && fill.b < .2f, "health fill is red");
            check(originalFill.equals(((SpriteDrawable) originalStyle.knobBefore).getSprite().getColor()),
                "HUD tint leaves shared drawable unchanged");
            follow = ForestTestSupport.follow(engine, terrain, mageController.transform());
            monster = new MonsterController(engine, mageController, terrain);
            step(0, 0, 0);
            check(countMonsters() == 0, "authored preview roots removed before first rendered frame");
            step(0, 0, 3.99f);
            check(monster.instance() == null, "no instance before 4 active seconds");
            step(0, 0, 0);
            check(monster.instance() == null, "paused time does not spawn");
            step(0, 0, .02f);
            for (int i = 0; i < 10 && monster.instance() == null; i++) step(0, 0, 1);
            check(monster.instance() != null && monster.spawnCount == 1, "exactly one delayed spawn");
            EntityRef visual = monster.visual();
            EntityRef root = monster.instance().root();
            check(root.renderOrder().layerIndex() == mage.renderOrder().layerIndex(), "spawn on mage's Spatial actor layer");
            check(visual.spatial().resolvedOwner() != null, "authored or fallback ground owner resolved");
            GameObjectAsset authored = new GameObjectAssetLoader().load(
                Gdx.files.internal(PixscapeEngine.RUNTIME_DIR_NAME + "/" + MonsterKind.MONSTER.asset));
            for (GameObjectAsset.GameObjectEntityData node : authored.entities) {
                if (node.spatialFootprint == null) continue;
                EntityRef owner = node.sourceEntityId == authored.rootSourceEntityId ? root : visual;
                check(owner.spatial().footprintOffsetX() == node.spatialFootprint.localOffsetXPx
                    && owner.spatial().footprintOffsetY() == node.spatialFootprint.localOffsetYPx
                    && owner.spatial().footprintRadius() == node.spatialFootprint.radiusPx,
                    "authored Spatial footprint remains unchanged");
            }
            AABBComponent box = engine.getWorld().getMapper(AABBComponent.class).get(visual.entityId());
            float hw = camera.viewportWidth * camera.zoom / 2, hh = camera.viewportHeight * camera.zoom / 2;
            check(box.minX >= camera.position.x - hw && box.maxX <= camera.position.x + hw
                && box.minY >= camera.position.y - hh && box.maxY <= camera.position.y + hh, "entire sprite inside current viewport");
            check(Math.hypot(monster.brain.x - mageGroundX(), monster.brain.y - mageGroundY()) >= .3f * hw * 2,
                "spawn at least 30 percent of visible width away");
            float scale = visual.transform().scaleX(), origin = visual.transform().originY();
            float x = root.transform().x(), y = root.transform().y();
            step(0, 0, .35f);
            snapshot("monster-appears"); expect("monster_appears");
            check(root.transform().x() == x && root.transform().y() == y, "appearance remains immobile");
            placeMage(monster.brain.x + 550, monster.brain.y);
            step(0, 0, .4f); expect("monster_walk");
            int rev = monster.brain.revision;
            for (int i = 0; i < 30; i++) step(0, 0, 1f / 60);
            check(monster.brain.revision == rev && visual.animation().stateTime() > .4f, "walk progresses without restarting clip");
            check(visual.sprite().flipX() == !monster.brain.left, "flip matches left-facing source images");
            snapshot("monster-walk");

            // Keep the distance fixture inside the camera's travel area.
            float centerX = (terrain.minX() + terrain.maxX()) / 2;
            float centerY = (terrain.minY() + terrain.maxY()) / 2;
            monster.brain.x = centerX - 650; monster.brain.y = centerY;
            placeMage(centerX, centerY);
            step(0, 0, .01f); expect("monster_idle");
            float restingX = monster.brain.x, restingY = monster.brain.y;
            for (int i = 0; i < 19; i++) stepMonsterClip(.1f);
            expect("monster_idle"); snapshot("monster-idle");
            check(visual.animation().stateTime() > 1.8f, "idle animation loops through two authored cycles");
            stepMonsterClip(.11f); expect("monster_anger");
            stepMonsterClip(.5f); snapshot("monster-anger");
            stepMonsterClip(.51f); expect("monster_idle");
            check(monster.brain.x == restingX && monster.brain.y == restingY, "distant monster remains stationary");
            placeMage(monster.brain.x + 550, monster.brain.y);
            step(0, 0, .01f); expect("monster_walk");

            EntityRef decor = engine.api().entities().requireName("chene_473");
            SpatialFootprintComponent decorFoot = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(decor.entityId());
            float decorAngle = decor.transform().rotationRad();
            Vector2 decorPosition = decor.transform().localToWorld(0, 0, new Vector2());
            float decorX = decorPosition.x + decorFoot.localOffsetXPx * (float) Math.cos(decorAngle)
                - decorFoot.localOffsetYPx * (float) Math.sin(decorAngle);
            float decorY = decorPosition.y + decorFoot.localOffsetXPx * (float) Math.sin(decorAngle)
                + decorFoot.localOffsetYPx * (float) Math.cos(decorAngle);
            monster.brain.x = decorX - 220; monster.brain.y = decorY;
            placeMage(decorX + 300, decorY);
            step(0, 0, 2);
            check(monster.brain.x > decorX + 50, "Spatial decor footprint does not block movement through it");

            placeMage(monster.brain.x, monster.brain.y + 500);
            for (int i = 0; i < 30; i++) step(0, 0, 1f / 60);
            check(Math.abs(monster.tiltDegrees()) > 7 && Math.abs(monster.tiltDegrees()) <= 10.001f,
                "diagonal walk uses one-third visual inclination within 10 degrees");
            check(visual.quadDeform().isDeformed() && visual.transform().originY() == origin,
                "visual inclination preserves authored pivot");
            // Frame both actors for this diagnostic image; restore the real following camera afterward.
            float followingY = camera.position.y;
            camera.position.y -= 300; camera.update();
            ScreenUtils.clear(.035f, .065f, .055f, 1); engine.update(0); engine.render();
            snapshot("monster-diagonal");
            camera.position.y = followingY; camera.update();

            placeMage(monster.brain.x - 100, monster.brain.y);
            float spinMonsterX = monster.brain.x;
            step(0, MageTestDriver.spin(), .01f); expect("monster_hurt");
            check(monster.rotationHits == 1 && !MageTestDriver.hurt(mageController), "spinning contact hurts monster before its strike");
            step(MageTestDriver.left(), MageTestDriver.spin(), .2f);
            check(monster.brain.x > spinMonsterX + 40, "spinning impact pushes monster away");
            snapshot("mage-rotation-contact");
            expectHud(0, 100);
            placeMage(monster.brain.x - 90, monster.brain.y);
            float hurtTime = monster.brain.elapsed;
            step(0, MageTestDriver.spin(), 0);
            check(monster.rotationHits == 1 && monster.brain.elapsed == hurtTime, "pause freezes contact and recovery");
            step(0, MageTestDriver.spin(), .1f);
            check(monster.rotationHits == 1, "continued contact cannot restart hurt before cooldown");
            step(MageTestDriver.left(), MageTestDriver.spin(), .51f); expect("monster_walk");
            check(root.exists() && visual.exists(), "monster survives first rotation impact with two health units");
            placeMage(monster.brain.x - 90, monster.brain.y);
            step(0, MageTestDriver.spin(), .01f); expect("monster_hurt");
            check(monster.rotationHits == 2 && monster.brain.health == 1, "same rotation removes a second health unit after recovery");
            step(0, MageTestDriver.spin(), .4f);
            check(monster.rotationHits == 2, "second impact has its own cooldown");
            expectHud(0, 100);
            placeMage(monster.brain.x - 450, monster.brain.y);
            step(0, MageTestDriver.spin(), .41f); expect("monster_walk");
            MageTestDriver.cancel(mageController); step(0, 0, 0);

            placeMage(monster.brain.x - monster.brain.attackRange + 2, monster.brain.y);
            monster.brain.attackRandom.setSeed(4096); // Repeatable fixture: draws attack 1 then attack 2.
            step(0, 0, .01f); expect("monster_attack");
            stepMonsterClip(.30f);
            check(!MageTestDriver.hurt(mageController), "no mage hit before strike marker");
            stepMonsterClip(.04f); snapshot("monster-attack");
            check(MageTestDriver.hurt(mageController), "actual monster attack triggers mage hurt");
            expectHud(0, 90);
            snapshot("hud-health-90");
            int mageClip = engine.getWorld().getMapper(AssetRefComponent.class).get(mage.entityId()).assetId;
            check(mageClip == engine.api().animations().definition("mage_hurt").assetId(), "authored mage_hurt clip selected");
            float beforeRecoil = mageGroundX();
            step(0, 0, .11f); snapshot("mage-hit-by-monster");
            check(mageGroundX() < beforeRecoil - 50, "mage recoils away from the real strike");
            check(visual.transform().scaleX() == scale && visual.transform().originY() == origin,
                "clips retain authored scale and pivot");
            placeMage(monster.brain.x - 450, monster.brain.y);
            step(0, 0, 1.6f); expect("monster_walk");
            check(!MageTestDriver.hurt(mageController), "mage recovers after complete hurt animation");
            placeMage(monster.brain.x - monster.brain.attackRange + 2, monster.brain.y);
            step(0, 0, .01f); expect("monster_attack2");
            stepMonsterClip(.30f);
            check(!MageTestDriver.hurt(mageController), "second attack also waits for its strike marker");
            stepMonsterClip(.04f); expect("monster_attack2"); snapshot("monster-attack2");
            check(MageTestDriver.hurt(mageController), "second attack triggers mage hurt too");
            expectHud(0, 80);
            check(visual.transform().scaleX() == scale && visual.transform().originY() == origin,
                "second attack retains authored scale and pivot");
            placeMage(monster.brain.x - 450, monster.brain.y);
            step(0, 0, 1.6f); expect("monster_walk");
            check(!MageTestDriver.hurt(mageController), "mage recovers from second attack");
            castAndDisappear(false);
            step(0, 0, 10);
            check(monster.spawnCount == 1 && countMonsters() == 0, "no automatic respawn");

            monster.dispose();
            // Independent second fixture, exercising the mirrored base effect and left input path.
            placeMage(centerX, centerY);
            monster = new MonsterController(engine, mageController, terrain);
            step(0, 0, 5);
            for (int i = 0; i < 10 && monster.instance() == null; i++) step(0, 0, 1);
            check(monster.instance() != null, "second fixture spawned");
            step(0, 0, .7f);
            placeMage(monster.brain.x + 450, monster.brain.y);
            castAndDisappear(true);

            monster.dispose();
            monster = new MonsterController(engine, mageController, terrain);
            checkFlightReuse();
            monster.emitted(0, 0, false, 0);
            monster.dispose();
            monster.dispose();
            step(0, 0, 10);
            check(monster.spawnCount == 0 && monster.activeShots() == 0, "disposal cancels pending spawn and projectiles");
            expectHud(0, 80); // Combat alone never awards points.
            for (int i = 0; i < 10; i++) {
                MageTestDriver.cancel(mageController);
                int health = mageController.health();
                check(mageController.receiveHit(1, 0), "new strike accepted after recovery");
                check(!mageController.receiveHit(1, 0), "same hurt window rejects repeated strike");
                hud.update();
                expectHud(0, Math.max(0, health - 1) * 10);
                step(0, 0, .7f);
            }
            check(mageController.health() == 0, "mage health never drops below zero");
            snapshot("hud-health-zero");
            mageController.dispose();
            mageController = new MageController(engine, ForestBounds.fromGround(engine));
            hud = new GameHud(engine, mageController, progress);
            expectHud(0, 100);
            System.out.println("MonsterSmokeTest: " + assertions + " assertions passed");
        } finally { Gdx.app.exit(); }
    }
    private void castAndDisappear(boolean left) {
        EntityRef root = monster.instance().root();
        EntityRef visual = monster.visual();
        EntityRef[] members = monster.instance().members();
        while (monster.brain.health > 0) {
            placeMage(monster.brain.x + (left ? 450 : -450), monster.brain.y);
            step(left ? MageTestDriver.left() : MageTestDriver.right(), 0, 0);
            step(0, MageTestDriver.spell(), 0);
            int emitted = MageTestDriver.emissions(mageController), hits = monster.acceptedHits;
            int health = monster.brain.health, previousScore = progress.gold();
            float release = MageTestDriver.releaseFrame()
                / (engine.api().animations().definition("mage_spell").fps() * AnimationSpeed.mage());
            for (int i = 0; i < (int) Math.ceil(release * 60) - 1; i++) step(0, MageTestDriver.spell(), 1f / 60);
            check(monster.acceptedHits == hits && MageTestDriver.emissions(mageController) == emitted,
                "Space alone cannot hit before hand-release marker");
            for (int i = 0; i < 60 && monster.acceptedHits == hits; i++) step(0, MageTestDriver.spell(), 1f / 60);
            check(monster.acceptedHits == hits + 1 && monster.brain.health == health - 1,
                "real jet removes one health unit " + (left ? "left" : "right"));
            check(progress.gold() == previousScore, "electric impact never credits points before collecting loot");
            expect("monster_hurt");
            float x = root.transform().x(), y = root.transform().y();
            snapshot(left ? "monster-hit-left" : "monster-hit-right");
            stepMonsterClip(.3f); expect("monster_hurt");
            check(Math.hypot(root.transform().x() - x, root.transform().y() - y) > 40
                && Math.hypot(root.transform().x() - x, root.transform().y() - y) <= 45.01f,
                "electric hit gives monster a short bounded recoil");
            check(!monster.brain.hit() && monster.brain.health == health - 1, "hurt ignores extra damage");
            stepMonsterClip(.51f);
            expect(monster.brain.health == 0 ? "monster_disappears" : "monster_walk");
        }
        stepMonsterClip(.4f); snapshot("monster-disappears");
        check(visual.exists() && root.exists(), "disappearance still alive before full duration");
        stepMonsterClip(.61f);
        check(monster.brain.state == MonsterBrain.State.DONE && !root.exists(), "instance removed after disappearance");
        for (EntityRef member : members) check(!member.exists(), "all GameObject members removed");
    }
    private void expectHud(int score, int percent) {
        check(progress.gold() == score, "expected score " + score);
        check(engine.getActiveHud().label("label-1").getText().toString().equals(Integer.toString(score)), "HUD displays score");
        check(engine.getActiveHud().progressBar("progress-bar-1").getValue() == percent, "HUD displays health " + percent);
    }
    private float mageGroundX() {
        SpatialFootprintComponent f = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        double r = MageTestDriver.rotation(mageController.transform());
        return mageController.transform().x() + f.localOffsetXPx * (float) Math.cos(r) - f.localOffsetYPx * (float) Math.sin(r);
    }
    private float mageGroundY() {
        SpatialFootprintComponent f = engine.getWorld().getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        double r = MageTestDriver.rotation(mageController.transform());
        return mageController.transform().y() + f.localOffsetXPx * (float) Math.sin(r) + f.localOffsetYPx * (float) Math.cos(r);
    }
    private void placeMage(float x, float y) { MageTestDriver.moveBy(mageController.transform(), x - mageGroundX(), y - mageGroundY()); }
    private void stepMonsterClip(float seconds) { step(0, 0, seconds / AnimationSpeed.monsters()); }
    private void step(int keys, int buttons, float dt) {
        MageTestDriver.stepMage(mageController, dt, keys, buttons); follow.sync(); mageController.syncEffects(); monster.update(dt); hud.update();
        ScreenUtils.clear(.035f, .065f, .055f, 1); engine.update(dt); engine.render();
    }
    private void expect(String name) {
        int actual = engine.getWorld().getMapper(AssetRefComponent.class).get(monster.visual().entityId()).assetId;
        check(actual == engine.api().animations().definition(name).assetId(), "expected " + name);
    }
    private int countMonsters() {
        IntBag ids = engine.getWorld().getAspectSubscriptionManager().get(Aspect.all(GameObjectComponent.class)).getEntities();
        int count = 0;
        for (int i = 0; i < ids.size(); i++) if (MonsterKind.MONSTER.asset.equals(
                engine.getWorld().getMapper(GameObjectComponent.class).get(ids.get(i)).sourceAssetId)) count++;
        return count;
    }
    private void snapshot(String name) {
        Pixmap p = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        PixmapIO.writePNG(ValidationFiles.file(name + ".png"), p, -1, true); p.dispose();
    }
    private void checkFlightReuse() {
        try {
            java.lang.reflect.Field field = MonsterController.class.getDeclaredField("shots");
            field.setAccessible(true);
            com.badlogic.gdx.utils.Array<?> active = (com.badlogic.gdx.utils.Array<?>) field.get(monster);
            java.util.Set<Object> original = new java.util.HashSet<>();
            Object storage = null;
            long previous = 0;
            for (int burst = 0; burst < 2; burst++) {
                for (int i = 0; i < 12; i++) {
                    monster.emitted(i, -5000, (i & 1) != 0, .03f);
                }
                check(active.size == 12, "independent flights beyond reserve");
                if (burst == 0) {
                    storage = active.items;
                } else {
                    check(storage == active.items, "second burst retains active storage");
                }
                monster.update(.01f);
                for (int i = 0; i < active.size; i++) {
                    Object flight = active.get(i);
                    check(burst == 0 ? original.add(flight) : original.remove(flight), "unique loan per flight");
                    java.lang.reflect.Field member = flight.getClass().getDeclaredField("jet");
                    member.setAccessible(true);
                    SpellJet jet = (SpellJet) member.get(flight);
                    check(jet.id == ++previous && jet.x == i && jet.age == .03f && jet.previousAge == 0,
                        "shot order and initial advance");
                }
                monster.update(1f);
                check(active.size == 0, "whole burst expires without impact");
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    @Override public void dispose() {
        if (monster != null) monster.dispose();
        if (mageController != null) mageController.dispose();
        if (engine != null) engine.dispose();
    }
}
