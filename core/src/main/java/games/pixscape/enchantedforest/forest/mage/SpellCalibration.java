package games.pixscape.enchantedforest.forest.mage;

import games.pixscape.runtime.api.ParticlesAPI;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;

/** One scene's authored shot collision model, shared by the mage and its enemies. */
public final class SpellCalibration {
    final float speed, life, emission, endSpeed, halfLength;

    static SpellCalibration prepare(ParticlesAPI particles) {
        ParticleEffect copy = particles.copyPrepared(MageEffects.SPELL_EFFECT);
        try {
            return new SpellCalibration(copy);
        } finally {
            particles.releaseCopy(copy);
        }
    }

    private SpellCalibration(ParticleEffect copy) {
        ParticleEmitter e = copy.findEmitter("Eclairs_cyan");
        if (e == null || e.getVelocity().getScaling().length != 2 || e.getVelocity().getTimeline().length != 2
                || e.getVelocity().getTimeline()[0] != 0 || e.getVelocity().getTimeline()[1] != 1)
            throw new IllegalStateException("Recalibrate spell collision for the changed cyan emitter curve");
        speed = (e.getVelocity().getHighMin() + e.getVelocity().getHighMax()) * .5f;
        endSpeed = e.getVelocity().getScaling()[1];
        // Average the authored ranges and convert milliseconds to seconds.
        life = (e.getLife().getHighMin() + e.getLife().getHighMax()) * .0005f;
        emission = (e.getDuration().getLowMin() + e.getDuration().getLowMax()) * .0005f;
        halfLength = (e.getXScale().getHighMin() + e.getXScale().getHighMax()) * .25f;
    }

    public float life() { return life; }
    public float emission() { return emission; }
    public float speed() { return speed; }
    public float endSpeed() { return endSpeed; }
    public float halfLength() { return halfLength; }
}
