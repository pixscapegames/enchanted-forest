package games.pixscape.enchantedforest.forest.mage;

import games.pixscape.runtime.api.ParticleSource;
import games.pixscape.runtime.api.ParticlesAPI;
import games.pixscape.runtime.particle.ParticleEffect;
import games.pixscape.runtime.particle.ParticleEmitter;
import games.pixscape.runtime.particle.ParticleEmitter.ScaledNumericValue;

/** One scene's authored shot directions and collision model, shared by the mage and its enemies. */
public final class SpellCalibration {
    final float speed, life, emission, endSpeed, halfLength;
    private final ScaledNumericValue[] angles;
    final ParticleSource.Initializer left = effect -> orient(effect, true);
    final ParticleSource.Initializer right = effect -> orient(effect, false);

    static SpellCalibration prepare(ParticlesAPI particles) {
        ParticleEffect copy = particles.copyPrepared(MageEffects.SPELL_EFFECT);
        try {
            return new SpellCalibration(copy);
        } finally {
            particles.releaseCopy(copy);
        }
    }

    private SpellCalibration(ParticleEffect copy) {
        angles = new ScaledNumericValue[copy.getEmitters().size];
        for (int i = 0; i < angles.length; i++) {
            angles[i] = new ScaledNumericValue();
            // load copies the timeline, scaling, ranges and relative flag.
            angles[i].load(copy.getEmitters().get(i).getAngle());
        }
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

    private void orient(ParticleEffect effect, boolean mirror) {
        // Restore every pooled acquisition, including a right shot following a left shot.
        for (int i = 0; i < angles.length; i++) {
            ScaledNumericValue source = angles[i];
            ScaledNumericValue angle = effect.getEmitters().get(i).getAngle();
            angle.set(source);
            if (mirror) {
                angle.setLow(180 - source.getLowMax(), 180 - source.getLowMin());
                float base = source.isRelative() ? 0 : 180;
                angle.setHigh(base - source.getHighMax(), base - source.getHighMin());
            }
        }
    }

    public float life() { return life; }
    public float emission() { return emission; }
    public float speed() { return speed; }
    public float endSpeed() { return endSpeed; }
    public float halfLength() { return halfLength; }
}
