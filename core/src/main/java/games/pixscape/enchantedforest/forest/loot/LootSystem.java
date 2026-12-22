package games.pixscape.enchantedforest.forest.loot;

import com.artemis.BaseSystem;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import games.pixscape.enchantedforest.forest.mage.MageController;
import games.pixscape.enchantedforest.forest.mage.MagePose;
import games.pixscape.enchantedforest.forest.terrain.RotationContact;
import games.pixscape.enchantedforest.forest.view.GameHud;
import games.pixscape.enchantedforest.scene.GameProgress;
import games.pixscape.runtime.api.CoordinatesAPI;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.LayersAPI;
import games.pixscape.runtime.api.ScreenBatch;
import games.pixscape.runtime.api.WorldBatch;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.MaterializedHud;
import games.pixscape.runtime.render.BlendMode;

/** Scene-owned loot: gameplay updates once, world submission once, HUD drawing once. */
public final class LootSystem extends BaseSystem {
    private static final float PICKUP_MARGIN = 50f; // Extra reach in world pixels around the pile.
    private final PixscapeEngine engine;
    final Array<LootController> piles = new Array<LootController>();
    private EntityRef mage;
    private CoordinatesAPI coordinates;
    private MagePose pose;
    private int groundLayer, airLayer;
    private final Vector2 target = new Vector2();
    private final Vector2 offset = new Vector2(), airOffset = new Vector2();
    private float oldX, oldY;
    private boolean cancelled;
    private GameProgress progress;
    private GameHud hud;
    private Disposable worldDraw, airDraw, hudDraw;

    public static void configureWorld(PixscapeEngine engine) {
        engine.setPreRenderSystemCustomizer(builder -> builder.with(new LootSystem(engine)));
    }

    private LootSystem(PixscapeEngine engine) {
        this.engine = engine;
    }

    public void bind(MageController controller, GameProgress progress, GameHud hud) {
        if (cancelled || mage != null) { throw new IllegalStateException("Loot already bound or retired"); }
        this.progress = progress;
        this.hud = hud;
        mage = controller.actor();
        coordinates = engine.api().coordinates();
        pose = controller.transform();
        groundLayer = controller.effects().groundLayer();
        airLayer = controller.effects().spellLayer();
        try {
            worldDraw = engine.api().render().world(groundLayer, batch -> drawWorld(batch, false));
            airDraw = engine.api().render().world(airLayer, batch -> drawWorld(batch, true));
            hudDraw = engine.api().render().afterHud(this::drawHud);
            oldX = pose.groundX();
            oldY = pose.groundY();
        } catch (RuntimeException | Error failure) {
            cancel();
            throw failure;
        }
    }

    private boolean boundToCurrentWorld() {
        return mage != null && world == engine.getWorld();
    }

    public void dropGold(float x, float y) {
        if (!boundToCurrentWorld()) return;
        piles.add(new LootController(engine.api(), x, y));
    }

    public boolean elfGiftGiven() { return progress != null && progress.elfGiftGiven(); }

    public void giveElfGift(Vector2 landing, Vector2 left, Vector2 right, float age) {
        if (!boundToCurrentWorld() || progress.elfGiftGiven() || !mage.exists()) return;
        piles.add(new LootController(engine.api(), landing, left, right, age));
        // Mark the gift on the throw. Leaving the scene cannot duplicate it.
        progress.markElfGiftGiven();
    }

    public void update(float dt) {
        if (mage == null) return;
        if (!boundToCurrentWorld() || !mage.exists()) {
            cancel();
            return;
        }
        float x = pose.groundX(), y = pose.groundY();
        if (dt > 0 && piles.size > 0) updatePiles(dt, x, y);
        // A paused placement resets the sweep without picking anything up.
        oldX = x;
        oldY = y;
    }

    private void updatePiles(float dt, float x, float y) {
        boolean available = coordinates.hudAvailable();
        for (int i = piles.size - 1; i >= 0; i--) {
            LootController pile = piles.get(i);
            if (!pile.isCollectionRequested() && crossed(pile, x, y)) pile.requestCollection(progress);
            pile.update(dt, available && hud.attachedCounter(pile.kind) != null);
            if (pile.isComplete()) piles.removeIndex(i);
        }
    }

    private boolean crossed(LootController pile, float x, float y) {
        // Scale the whole foot path into the pickup ellipse's unit circle.
        float rx = pile.radiusX + pose.footRadius() + PICKUP_MARGIN;
        float ry = pile.radiusY + pose.footRadius() + PICKUP_MARGIN;
        return RotationContact.touches((oldX - pile.worldX) / rx, (oldY - pile.worldY) / ry,
            (x - pile.worldX) / rx, (y - pile.worldY) / ry, 1);
    }

    private void drawWorld(WorldBatch batch, boolean air) {
        batch.setBlendMode(BlendMode.ALPHA);
        batch.setIgnoreAmbientLighting(true);
        for (LootController pile : piles) { pile.drawWorld(batch, air); }
    }

    void drawHud(ScreenBatch batch) {
        if (piles.size == 0 || !coordinates.hudAvailable()) return;
        MaterializedHud active = engine.getActiveHud();
        if (active.root() instanceof Layout layout) layout.validate();
        batch.setBlendMode(BlendMode.ALPHA);
        for (LootController pile : piles) {
            if (pile.getState() != LootController.State.COLLECTING) continue;
            Label label = hud.attachedCounter(pile.kind);
            if (label == null) continue;
            target.set(label.getWidth() * .5f, label.getHeight() * .5f);
            label.localToStageCoordinates(target);
            pile.drawHud(batch, pose.layer(), coordinates, target);
        }
    }

    /** Called only by Pixscape after core VFX sync and before draw-list construction. */
    @Override protected void processSystem() {
        if (piles.size == 0 || !boundToCurrentWorld()) return;
        LayersAPI layers = engine.api().layers();
        layers.offsetBetween(pose.layer(), groundLayer, offset);
        layers.offsetBetween(pose.layer(), airLayer, airOffset);
        for (LootController pile : piles) {
            pile.positionForLayer(offset.x, offset.y, airOffset.x, airOffset.y);
        }
    }

    public void cancel() {
        if (cancelled) { return; }
        cancelled = true;
        if (worldDraw != null) { worldDraw.dispose(); }
        if (airDraw != null) { airDraw.dispose(); }
        if (hudDraw != null) { hudDraw.dispose(); }
        for (LootController pile : piles) { pile.cancel(); }
        piles.clear();
        worldDraw = airDraw = hudDraw = null;
        mage = null;
        coordinates = null;
        pose = null;
        progress = null;
        hud = null;
    }
    @Override protected void dispose() { cancel(); }
}
