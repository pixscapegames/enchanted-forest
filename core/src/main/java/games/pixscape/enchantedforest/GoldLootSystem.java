package games.pixscape.enchantedforest;

import com.artemis.BaseSystem;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.ParticleRef;
import games.pixscape.runtime.component.spatial.SpatialFootprintComponent;
import games.pixscape.runtime.engine.PixscapeEngine;
import games.pixscape.runtime.hud.MaterializedHud;
import games.pixscape.runtime.render.BlendMode;
import games.pixscape.runtime.render.LayerStateSOA;
import games.pixscape.runtime.render.SortKey64;
import games.pixscape.runtime.render.VfxRenderState;
import games.pixscape.runtime.service.ShaderRegistry;
import games.pixscape.runtime.service.TextureRegistry;

/** Scene-owned loot: gameplay updates once, world submission once, HUD drawing once. */
final class GoldLootSystem extends BaseSystem {
    static final String EFFECT = "pieces_or_chute150.p";
    static final int COINS = 20;
    private static final float PICKUP_MARGIN = 50f; // Extra reach in world pixels around the pile.
    private final PixscapeEngine engine;
    final Array<GoldLootController> piles = new Array<GoldLootController>();
    private MageController mageController;
    private EntityRef mage;
    private SpatialFootprintComponent foot;
    private int actorLayer, groundLayer, shader;
    private MaterializedHud hud;
    private Label label;
    private final Vector2 ground = new Vector2(), target = new Vector2();
    private final Vector3 projected = new Vector3();
    private float oldX, oldY;
    private float renderOffsetX, renderOffsetY;
    private boolean cancelled;
    private SpriteBatch hudBatch;
    private final GoldLootController.WorldToHud mapper = new GoldLootController.WorldToHud() {
        @Override public void map(float x, float y, Vector2 out) {
            LayerStateSOA layers = engine.getLayerState();
            // Undo display parallax before projecting the actor-layer coordinates.
            projected.set(x + (1 - factor(layers.parallaxX, actorLayer)) * engine.getCamera().position.x,
                y + (1 - factor(layers.parallaxY, actorLayer)) * engine.getCamera().position.y, 0);
            engine.getCamera().project(projected, 0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            out.set(projected.x, Gdx.graphics.getHeight() - projected.y);
            label.getStage().screenToStageCoordinates(out);
        }
    };
    private final GoldLootController.OnPoints credit = new GoldLootController.OnPoints() {
        @Override public void arrived(int points) { mageController.collectGold(points); }
    };

    GoldLootSystem(PixscapeEngine engine) {
        this.engine = engine;
    }

    void bind(MageController controller) {
        mageController = controller;
        mage = engine.api().entities().requireName("mage");
        foot = world.getMapper(SpatialFootprintComponent.class).get(mage.entityId());
        actorLayer = mage.renderOrder().layerIndex();
        groundLayer = controller.effects().groundLayer();
        shader = ShaderRegistry.indexOf(engine.getDefaultShaderName());
        readGround(); oldX = ground.x; oldY = ground.y;
    }

    void drop(float x, float y) {
        if (cancelled || mage == null || world != engine.getWorld()) { return; }
        // Realize only to borrow the prepared definition/atlas, then copy its emitter.
        // The temporary Runtime entity never simulates or renders another pile.
        ParticleRef source = engine.api().particles().spawn(EFFECT, x, y);
        try {
            source.particles().pause();
            piles.add(new GoldLootController(source.particles().prepareEffect(), x, y));
        } finally { source.remove(); }
    }

    void updateLoot(float dt) {
        if (cancelled || mage == null) { return; }
        if (world != engine.getWorld() || !mage.exists()) { cancel(); return; }
        bindHud();
        readGround();
        if (dt <= 0) { oldX = ground.x; oldY = ground.y; return; }
        boolean hasTarget = label != null && label.getStage() != null;
        if (hasTarget) {
            if (hud.root() instanceof Layout) { ((Layout) hud.root()).validate(); }
            target.set(label.getWidth() * .5f, label.getHeight() * .5f);
            label.localToStageCoordinates(target);
        }
        for (int i = piles.size - 1; i >= 0; i--) {
            GoldLootController pile = piles.get(i);
            if (hasTarget) {
                Stage stage = label.getStage();
                pile.resizeHud(stage.getViewport().getWorldWidth(), stage.getViewport().getWorldHeight());
                pile.setHudTarget(target.x, target.y);
                // Expand the swept footprint so passing near the pile collects it,
                // including a frame that crosses the entire pickup area.
                float rx = pile.radiusX + foot.radiusPx + PICKUP_MARGIN;
                float ry = pile.radiusY + foot.radiusPx + PICKUP_MARGIN;
                if (RotationContact.touches((oldX - pile.worldX) / rx, (oldY - pile.worldY) / ry,
                        (ground.x - pile.worldX) / rx, (ground.y - pile.worldY) / ry, 1)) {
                    pile.collect(mapper, target.x, target.y, COINS, credit);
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

    // A single overlay pass after engine.render: scene textures are not in the HUD atlas.
    // This batch owns no textures, and no pile is submitted in both passes.
    void drawHud() {
        if (cancelled || label == null || label.getStage() == null || world != engine.getWorld()) { return; }
        boolean collecting = false;
        for (GoldLootController pile : piles) {
            if (pile.getState() == GoldLootController.State.COLLECTING) { collecting = true; break; }
        }
        if (!collecting) { return; }
        if (hudBatch == null) { hudBatch = new SpriteBatch(); }
        Stage stage = label.getStage();
        stage.getViewport().apply();
        hudBatch.setProjectionMatrix(stage.getCamera().combined);
        hudBatch.begin();
        for (GoldLootController pile : piles) { pile.drawHud(hudBatch); }
        hudBatch.end();
        HdpiUtils.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private void readGround() {
        float c = (float) Math.cos(mage.transform().rotationRad());
        float s = (float) Math.sin(mage.transform().rotationRad());
        ground.set(mage.transform().x() + foot.localOffsetXPx * c - foot.localOffsetYPx * s,
            mage.transform().y() + foot.localOffsetXPx * s + foot.localOffsetYPx * c);
    }

    /** Called only by Pixscape after core VFX sync and before draw-list construction. */
    @Override protected void processSystem() {
        if (cancelled || mage == null || world != engine.getWorld()) { return; }
        LayerStateSOA layers = engine.getLayerState();
        if (!layers.enabled[groundLayer]) { return; }
        renderOffsetX = (factor(layers.parallaxX, groundLayer) - factor(layers.parallaxX, actorLayer))
            * engine.getCamera().position.x;
        renderOffsetY = (factor(layers.parallaxY, groundLayer) - factor(layers.parallaxY, actorLayer))
            * engine.getCamera().position.y;
        for (GoldLootController pile : piles) { pile.submitWorld(this); }
    }

    void submit(Sprite sprite) {
        VfxRenderState state = engine.getVfxState();
        float[] v = sprite.getVertices();
        int texture = TextureRegistry.handleOf(sprite.getTexture());
        int blend = BlendMode.ALPHA.id;
        int tie = state.activeCount & ((1 << SortKey64.TIE_BITS) - 1);
        long key = SortKey64.packForBlend(shader, blend, texture, groundLayer, 0, tie);
        int slot = state.addParticleQuad(texture, shader, blend, groundLayer, 0, 0, 0, key,
            v[Batch.X1] + renderOffsetX, v[Batch.Y1] + renderOffsetY,
            v[Batch.X2] + renderOffsetX, v[Batch.Y2] + renderOffsetY,
            v[Batch.X3] + renderOffsetX, v[Batch.Y3] + renderOffsetY,
            v[Batch.X4] + renderOffsetX, v[Batch.Y4] + renderOffsetY,
            Math.min(sprite.getU(), sprite.getU2()), Math.min(sprite.getV(), sprite.getV2()),
            Math.max(sprite.getU(), sprite.getU2()), Math.max(sprite.getV(), sprite.getV2()),
            sprite.getColor().toFloatBits(), (byte) 0, -1);
        state.ignoreAmbientLighting[slot] = true;
    }

    private static float factor(float[] values, int index) {
        return values == null || index >= values.length || Float.isNaN(values[index]) ? 1 : values[index];
    }
    void cancel() {
        cancelled = true;
        for (GoldLootController pile : piles) { pile.cancel(); }
        piles.clear(); hud = null; label = null;
        if (hudBatch != null) { hudBatch.dispose(); hudBatch = null; }
    }
    @Override protected void dispose() { cancel(); }
}
