package games.pixscape.enchantedforest.forest.mage;

import games.pixscape.enchantedforest.forest.animation.AnimationSpeed;
import games.pixscape.enchantedforest.forest.animation.ForestAnimations;
import games.pixscape.enchantedforest.forest.mage.MageActions.Action;
import games.pixscape.enchantedforest.forest.mage.MageLocomotion.Clip;
import games.pixscape.runtime.api.AnimationClipInfo;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.AnimationFacade;
import games.pixscape.runtime.api.EntityRef;
import games.pixscape.runtime.api.SpriteFacade;
import games.pixscape.runtime.engine.PixscapeEngine;

/** Binds the authored clips once and translates gameplay clocks into sprite poses. */
final class MageAnimations {
    private final AnimationFacade animation;
    private final SpriteFacade sprite;
    private final AnimationDefinition[] locomotion;
    private final AnimationDefinition spell, rotation, incantation, staff, hurt;
    private int appliedRevision = -1;

    MageAnimations(PixscapeEngine engine, EntityRef mage) {
        animation = mage.animation();
        sprite = mage.sprite();
        if (!animation.exists() || !sprite.exists()) {
            throw new IllegalStateException("Entity 'mage' must be an animated sprite");
        }
        Clip[] clips = Clip.values();
        locomotion = new AnimationDefinition[clips.length];
        for (Clip clip : clips) locomotion[clip.ordinal()] = requireClip(engine, clip.assetName);
        spell = requireClip(engine, "mage_spell");
        rotation = requireClip(engine, "mage_rotation");
        incantation = requireClip(engine, "mage_incantations");
        staff = requireClip(engine, "mage_baton");
        hurt = requireClip(engine, "mage_hurt");
    }

    private AnimationDefinition requireClip(PixscapeEngine engine, String name) {
        AnimationDefinition def = ForestAnimations.require(engine, name);
        if (!animation.hasAnimation(def.assetId(), def.currentClip())) {
            throw new IllegalStateException("Mage animation unavailable: " + name + "/" + def.currentClip());
        }
        return def;
    }

    float duration(Clip clip) { return locomotion[clip.ordinal()].defaultClipInfo().duration(); }
    float hurtDuration() { return hurt.defaultClipInfo().duration(); }
    float incantationFps() { return incantation.fps(); }
    float stateTime() { return animation.stateTime(); }

    MageActions createActions() {
        AnimationClipInfo staffClip = staff.defaultClipInfo();
        if (staffClip.start() != 0 || staffClip.end() != 15) {
            throw new IllegalStateException("Reinspect mage_baton contact marker for the changed clip");
        }
        AnimationClipInfo spellClip = spell.defaultClipInfo();
        if (spellClip.start() != 0 || spellClip.end() < MageEffects.RELEASE_FRAME) {
            throw new IllegalStateException("Reinspect mage_spell release marker for the changed clip");
        }
        // Durations, markers and projectile age are all in world seconds.
        float spellFps = spell.fps() * AnimationSpeed.mage();
        float staffFps = staff.fps() * AnimationSpeed.mage();
        return new MageActions(spellClip.frameCount() / spellFps, MageEffects.RELEASE_FRAME / spellFps,
            staffClip.frameCount() / staffFps, MageActions.STAFF_CONTACT_FRAME / staffFps);
    }

    void showLocomotion(MageLocomotion motion) {
        AnimationDefinition def = locomotion[motion.clip.ordinal()];
        boolean pivot = motion.state == MageLocomotion.State.PIVOT;
        if (appliedRevision != motion.revision) {
            animation.play(def.assetId(), def.currentClip()).setLoop(!pivot);
            if (pivot) animation.pause();
            else animation.setFps(def.fps() * AnimationSpeed.mage());
            appliedRevision = motion.revision;
        }
        sprite.setFlip(motion.flip, false);
        if (pivot) {
            int last = def.defaultClipInfo().frameCount() - 1;
            int frame = Math.min((int) (motion.pivotTime * def.fps()), last);
            showFrame(motion.reverse ? last - frame : frame, def.fps());
        }
    }

    void restartLocomotion(MageLocomotion motion) {
        appliedRevision = -1;
        showLocomotion(motion);
    }

    void startAction(Action action, boolean left) {
        AnimationDefinition def = clipFor(action);
        boolean loop = action == Action.ROTATION || action == Action.INCANTATION;
        animation.play(def.assetId(), def.currentClip()).setLoop(loop).pause();
        // The staff faces right in source pixels. Runtime also applies the clip's mirror.
        sprite.setFlip(left ^ (action == Action.STAFF && def.defaultClipInfo().flipX()), false);
        appliedRevision = -1;
    }

    private AnimationDefinition clipFor(Action action) {
        switch (action) {
            case SPELL: return spell;
            case ROTATION: return rotation;
            case INCANTATION: return incantation;
            case STAFF: return staff;
            default: throw new IllegalArgumentException("Expected an active mage action");
        }
    }

    void showAction(Action action, float worldSeconds) {
        float time = action == Action.ROTATION ? MageActions.rotationTime(worldSeconds) : worldSeconds;
        float clipSeconds = time * AnimationSpeed.mage();
        if (action == Action.STAFF) showFrame((int) (clipSeconds * staff.fps()), staff.fps());
        else animation.setStateTime(clipSeconds);
    }

    private void showFrame(int frame, float fps) {
        // Sample inside the frame. A rounded 1/fps can select the previous frame at its boundary.
        animation.setStateTime((frame + .25f) / fps);
    }

    void startHurt(boolean left) {
        animation.play(hurt.assetId(), hurt.currentClip()).setLoop(false).pause().setStateTime(0);
        sprite.setFlip(left, false);
        appliedRevision = -1;
    }

    void showHurt(float clipSeconds) {
        animation.setStateTime(clipSeconds);
    }
}
