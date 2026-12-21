package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.animation.ForestAnimations;
import games.pixscape.enchantedforest.forest.monsters.MonsterBrain.State;
import games.pixscape.runtime.api.AnimationDefinition;
import games.pixscape.runtime.api.GameObjectFactory;
import games.pixscape.runtime.api.GameObjectMemberInfo;
import games.pixscape.runtime.engine.PixscapeEngine;

import static games.pixscape.enchantedforest.forest.monsters.MonsterBrain.State.*;

/** Authored resources shared by all actors of one kind for a single visit. */
final class PreparedMonster {
    final MonsterKind kind;
    final GameObjectFactory factory;
    final GameObjectMemberInfo member;

    private final AnimationDefinition[] clips = new AnimationDefinition[State.values().length];
    private final AnimationDefinition[] attacks;
    private final float[] durations = new float[clips.length];
    private final float[] attackDurations;

    PreparedMonster(PixscapeEngine engine, MonsterKind kind) {
        this.kind = kind;
        factory = engine.api().gameObjects().prepare(kind.asset);
        member = factory.requireMemberInfo(kind.member);

        resolve(engine, APPEARING, "_appears");
        resolve(engine, CHASE, "_walk");
        resolve(engine, IDLE, "_idle");
        resolve(engine, ANGER, "_anger");
        attacks = new AnimationDefinition[kind.attackCount];
        attackDurations = new float[kind.attackCount];
        for (int i = 0; i < attacks.length; i++) {
            attacks[i] = requireAnimation(engine, i == 0 ? "_attack" : "_attack" + (i + 1));
            attackDurations[i] = attacks[i].defaultClipInfo().duration();
        }
        resolve(engine, HURT, "_hurt");
        if (kind.hasDeath) resolve(engine, DEAD, "_dead");
        resolve(engine, DISAPPEARING, "_disappears");
    }

    private void resolve(PixscapeEngine engine, State state, String suffix) {
        AnimationDefinition clip = requireAnimation(engine, suffix);
        clips[state.ordinal()] = clip;
        durations[state.ordinal()] = clip.defaultClipInfo().duration();
    }

    private AnimationDefinition requireAnimation(PixscapeEngine engine, String suffix) {
        String name = kind.prefix + suffix;
        AnimationDefinition clip = ForestAnimations.require(engine, name);
        if (!member.hasAnimation(clip.assetId()))
            throw new IllegalStateException(kind.member + " does not own " + name);
        return clip;
    }

    MonsterBrain newBrain(float attackRange) {
        return new MonsterBrain(durations[APPEARING.ordinal()], attackDurations,
            durations[HURT.ordinal()], durations[DEAD.ordinal()], durations[DISAPPEARING.ordinal()],
            durations[IDLE.ordinal()], durations[ANGER.ordinal()], attackRange);
    }

    AnimationDefinition clip(State state, int variant) {
        return state == ATTACK ? attacks[variant] : clips[state.ordinal()];
    }

    float duration(State state, int variant) {
        return state == ATTACK ? attackDurations[variant] : durations[state.ordinal()];
    }
}
