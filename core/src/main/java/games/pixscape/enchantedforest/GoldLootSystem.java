package games.pixscape.enchantedforest;

import com.artemis.BaseSystem;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.LayersAPI;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.api.WorldBatch;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.MaterializedHud;
import games.pixscape.runtime.render.BlendMode;

/** Scene-owned loot: gameplay updates once, world submission once, HUD drawing once. */
public final class GoldLootSystem extends BaseSystem {
    static final String EFFECT = "pieces_or_chute150.p";
    static final int COINS = 20;
    private static final float PICKUP_MARGIN = 50f; // Extra reach in world pixels around the pile.
    private final PixscapeEngine engine;
    final Array<GoldLootController> piles = new Array<GoldLootController>();
    private MageController mageController;
    private EntityRef mage;
    private MagePose pose;
    private int actorLayer, groundLayer;
    private MaterializedHud hud;
    private Label label;
    private final Vector2 ground = new Vector2(), target = new Vector2();
    private final Vector2 offset = new Vector2();
    private float oldX, oldY;
    private boolean cancelled;
    private Disposable worldDraw, hudDraw;
    private final GoldLootController.OnPoints credit = new GoldLootController.OnPoints() {
        @Override public void arrived(int points) { mageController.collectGold(points); }
    };

    GoldLootSystem(PixscapeEngine engine) {
        this.engine = engine;
    }

    void bind(MageController controller) {
        if (cancelled || mageController != null) { throw new IllegalStateException("Loot already bound or retired"); }
        mageController = controller;
        mage = controller.actor();
        pose = controller.transform();
        actorLayer = mage.renderOrder().layerIndex();
        groundLayer = controller.effects().groundLayer();
        worldDraw = engine.api().render().world(groundLayer, this::drawWorld);
        try {
            hudDraw = engine.api().render().afterHud(this::drawHud);
        } catch (RuntimeException | Error failure) {
            worldDraw.dispose();
            throw failure;
        }
        readGround(); oldX = ground.x; oldY = ground.y;
    }

    void drop(float x, float y) {
        if (cancelled || mage == null || world != engine.getWorld()) { return; }
        piles.add(new GoldLootController(engine.api(), x, y));
    }

    void updateLoot(float dt) {
        if (cancelled || mage == null) { return; }
        if (world != engine.getWorld() || !mage.exists()) { cancel(); return; }
        bindHud();
        readGround();
        if (dt <= 0) { oldX = ground.x; oldY = ground.y; return; }
        boolean hasTarget = label != null && label.getStage() != null;
        for (int i = piles.size - 1; i >= 0; i--) {
            GoldLootController pile = piles.get(i);
            if (hasTarget) {
                // Expand the swept footprint so passing near the pile collects it,
                // including a frame that crosses the entire pickup area.
                float rx = pile.radiusX + pose.footRadius + PICKUP_MARGIN;
                float ry = pile.radiusY + pose.footRadius + PICKUP_MARGIN;
                if (RotationContact.touches((oldX - pile.worldX) / rx, (oldY - pile.worldY) / ry,
                        (ground.x - pile.worldX) / rx, (ground.y - pile.worldY) / ry, 1)) {
                    pile.collect(credit);
                }
            }
            pile.update(dt);
            if (pile.isComplete()) { piles.removeIndex(i); }
        }
        oldX = ground.x; oldY = ground.y;
    }

    private void bindHud() {
        MaterializedHud active = engine.getActiveHud();
        if (active == hud) { return; }
        // Flights belong to their HUD activation; replacement cancels uncredited arrivals.
        for (GoldLootController pile : piles) {
            if (pile.isCollectionRequested()) { pile.cancel(); }
        }
        hud = active; label = null;
        if (hud != null) {
            Actor actor = hud.actor("label-1");
            if (actor instanceof Label && actor.getStage() != null) {
                label = (Label) actor;
            }
        }
    }

    private void drawWorld(WorldBatch batch) {
        batch.setBlendMode(BlendMode.ALPHA);
        batch.setIgnoreAmbientLighting(true);
        for (GoldLootController pile : piles) { pile.drawWorld(batch); }
    }

    private void drawHud(ScreenBatch batch) {
        if (piles.size == 0 || label == null || hud != engine.getActiveHud()) { return; }
        Stage stage = label.getStage();
        if (stage == null) { return; }
        if (hud.root() instanceof Layout) { ((Layout) hud.root()).validate(); }
        target.set(label.getWidth() * .5f, label.getHeight() * .5f);
        label.localToStageCoordinates(target);
        batch.setBlendMode(BlendMode.ALPHA);
        for (GoldLootController pile : piles) {
            pile.drawHud(batch, actorLayer, stage.getViewport(), target);
        }
    }

    private void readGround() {
        ground.set(pose.groundX(), pose.groundY());
    }

    /** Called only by Pixscape after core VFX sync and before draw-list construction. */
    @Override protected void processSystem() {
        if (cancelled || mage == null || world != engine.getWorld()) { return; }
        LayersAPI layers = engine.api().layers();
        if (!layers.isVisible(groundLayer)) { return; }
        layers.offsetBetween(actorLayer, groundLayer, offset);
        for (GoldLootController pile : piles) {
            pile.positionForLayer(offset.x, offset.y);
        }
    }

    void cancel() {
        if (cancelled) { return; }
        cancelled = true;
        if (worldDraw != null) { worldDraw.dispose(); }
        if (hudDraw != null) { hudDraw.dispose(); }
        for (GoldLootController pile : piles) { pile.cancel(); }
        piles.clear(); hud = null; label = null;
    }
    @Override protected void dispose() { cancel(); }
}
