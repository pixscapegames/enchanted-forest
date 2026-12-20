package games.pixscape.enchantedforest;

import com.artemis.BaseSystem;
import com.badlogic.gdx.math.Vector2;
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
    static final int COINS = 20;
    private static final float PICKUP_MARGIN = 50f; // Extra reach in world pixels around the pile.
    private final PixscapeEngine engine;
    final Array<GoldLootController> piles = new Array<GoldLootController>();
    private EntityRef mage;
    private MagePose pose;
    private int groundLayer, airLayer;
    private final Vector2 ground = new Vector2(), target = new Vector2();
    private final Vector2 offset = new Vector2(), airOffset = new Vector2();
    private float oldX, oldY;
    private boolean cancelled;
    private GameProgress progress;
    private Disposable worldDraw, airDraw, hudDraw;
    private GoldLootController.OnPoints creditGold, creditDiamonds;

    static void configureWorld(PixscapeEngine engine) {
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new GoldLootSystem(engine)));
    }

    private GoldLootSystem(PixscapeEngine engine) {
        this.engine = engine;
    }

    void bind(MageController controller) {
        if (cancelled || mage != null) { throw new IllegalStateException("Loot already bound or retired"); }
        progress = controller.progress;
        creditGold = progress::collectGold;
        creditDiamonds = progress::collectDiamonds;
        mage = controller.actor();
        pose = controller.transform();
        groundLayer = controller.effects().groundLayer();
        airLayer = controller.effects().spellLayer();
        try {
            worldDraw = engine.api().render().world(groundLayer, batch -> drawWorld(batch, false));
            airDraw = engine.api().render().world(airLayer, batch -> drawWorld(batch, true));
            hudDraw = engine.api().render().afterHud(this::drawHud);
            readGround();
            oldX = ground.x;
            oldY = ground.y;
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        }
    }

    void drop(float x, float y) {
        if (cancelled || mage == null || world != engine.getWorld()) { return; }
        piles.add(new GoldLootController(engine.api(), x, y));
    }

    boolean elfGiftGiven() { return progress != null && progress.elfGiftGiven; }

    void giveElfGift(LootKind kind, Vector2 landing, Vector2 left, Vector2 right, float age) {
        if (cancelled || mage == null || progress.elfGiftGiven || !mage.exists() || world != engine.getWorld()) return;
        piles.add(new GoldLootController(engine.api(), kind, landing.x, landing.y, left, right, age));
        // Mark the gift on the throw. Leaving the scene cannot duplicate it.
        progress.elfGiftGiven = true;
    }

    void updateLoot(float dt) {
        if (cancelled || mage == null) { return; }
        if (world != engine.getWorld() || !mage.exists()) { cancel(); return; }
        readGround();
        if (dt <= 0) { oldX = ground.x; oldY = ground.y; return; }
        MaterializedHud hud = engine.getActiveHud();
        for (int i = piles.size - 1; i >= 0; i--) {
            GoldLootController pile = piles.get(i);
            if (!pile.isCollectionRequested()) {
                // Expand the swept footprint so passing near the pile collects it,
                // including a frame that crosses the entire pickup area.
                float rx = pile.radiusX + pose.footRadius + PICKUP_MARGIN;
                float ry = pile.radiusY + pose.footRadius + PICKUP_MARGIN;
                if (RotationContact.touches((oldX - pile.worldX) / rx, (oldY - pile.worldY) / ry,
                        (ground.x - pile.worldX) / rx, (ground.y - pile.worldY) / ry, 1)) {
                    pile.collect(pile.kind == LootKind.DIAMOND ? creditDiamonds : creditGold);
                }
            }
            Label label = pile.kind.label(hud);
            pile.update(dt, label != null && label.getStage() != null);
            if (pile.isComplete()) { piles.removeIndex(i); }
        }
        oldX = ground.x; oldY = ground.y;
    }

    private void drawWorld(WorldBatch batch, boolean air) {
        batch.setBlendMode(BlendMode.ALPHA);
        batch.setIgnoreAmbientLighting(true);
        for (GoldLootController pile : piles) { pile.drawWorld(batch, air); }
    }

    void drawHud(ScreenBatch batch) {
        MaterializedHud hud = engine.getActiveHud();
        if (piles.size == 0 || hud == null) return;
        if (hud.root() instanceof Layout) { ((Layout) hud.root()).validate(); }
        batch.setBlendMode(BlendMode.ALPHA);
        for (GoldLootController pile : piles) {
            if (pile.getState() != GoldLootController.State.COLLECTING) continue;
            Label label = pile.kind.label(hud);
            Stage stage = label == null ? null : label.getStage();
            if (stage == null) continue;
            target.set(label.getWidth() * .5f, label.getHeight() * .5f);
            label.localToStageCoordinates(target);
            pile.drawHud(batch, pose.layer, stage.getViewport(), target);
        }
    }

    private void readGround() {
        ground.set(pose.groundX(), pose.groundY());
    }

    /** Called only by Pixscape after core VFX sync and before draw-list construction. */
    @Override protected void processSystem() {
        if (cancelled || mage == null || piles.size == 0 || world != engine.getWorld()) { return; }
        LayersAPI layers = engine.api().layers();
        layers.offsetBetween(pose.layer, groundLayer, offset);
        layers.offsetBetween(pose.layer, airLayer, airOffset);
        for (GoldLootController pile : piles) {
            pile.positionForLayer(offset.x, offset.y, airOffset.x, airOffset.y);
        }
    }

    void cancel() {
        if (cancelled) { return; }
        cancelled = true;
        if (worldDraw != null) { worldDraw.dispose(); }
        if (airDraw != null) { airDraw.dispose(); }
        if (hudDraw != null) { hudDraw.dispose(); }
        for (GoldLootController pile : piles) { pile.cancel(); }
        piles.clear();
    }
    @Override protected void dispose() { cancel(); }
}
