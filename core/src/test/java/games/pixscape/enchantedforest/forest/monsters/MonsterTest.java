package games.pixscape.enchantedforest.forest.monsters;

import games.pixscape.enchantedforest.forest.terrain.ForestBounds;
import games.pixscape.enchantedforest.forest.terrain.RotationContact;

public final class MonsterTest {
    private static int assertions;
    private static final ForestBounds FIELD = new ForestBounds(-2000, -2000, 2000, 2000);
    private static MonsterBrain brain() { return new MonsterBrain(8f / 12, 8f / 12, 8f / 12, .8f, 1, 1, 1, 154); }
    private static MonsterBrain walking(float x, float y, float tx) {
        MonsterBrain b = brain(); b.spawn(x, y, tx); b.update(.7f, x + Math.signum(tx - x) * 500, y, FIELD); return b;
    }
    public static void main(String[] args) {
        checkPursuitGeometry();
        checkAttackMarkers();
        MonsterBrain b = brain();
        b.update(3.99f, 0, 0, FIELD);
        check(!b.spawnDue(), "no spawn before four active seconds");
        b.update(0, 0, 0, FIELD);
        check(!b.spawnDue(), "pause cannot advance spawn");
        b.update(.02f, 0, 0, FIELD);
        check(b.spawnDue(), "spawn due after four active seconds");
        b.deferSpawn(); b.update(.5f, 0, 0, FIELD);
        check(!b.spawnDue(), "failed placement retries at limited frequency");
        b.update(.5f, 0, 0, FIELD); check(b.spawnDue(), "placement retry after one second");
        b.spawn(500, 0, 0); b.spawn(-500, 0, 0);
        check(b.x == 500 && !b.spawnDue() && !b.hit(), "one spawn, appearance invulnerable");
        b.update(.6f, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.APPEARING && b.x == 500, "appearance immobilizes monster");
        b.update(.1f, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "chase only after appearance");
        int revision = b.revision;
        b.update(.1f, 0, 0, FIELD);
        check(b.revision == revision && b.left, "walk not restarted per frame");
        near(Math.abs(b.movedX), 15, "constant horizontal speed");
        b = walking(0, 0, 500);
        b.update(.1f, 500, 250, FIELD);
        near((float) Math.hypot(b.movedX, b.movedY), 15, "normalized diagonal speed");

        for (int direction : new int[]{-1, 1}) for (float dt : new float[]{1f / 144, 1f / 30, .5f}) {
            b = walking(0, 0, 0);
            int turns = 0, frames = 0, lastTurn = -100;
            boolean previous = b.left;
            while (frames++ < 5000 && b.state == MonsterBrain.State.CHASE) {
                b.update(dt, 0, direction * 500, FIELD);
                check(Math.abs(b.movedY) <= MonsterBrain.MAX_SLOPE * Math.abs(b.movedX) + .001f,
                    "every applied displacement stays within 30 degrees");
                check(Math.hypot(b.movedX, b.movedY) <= MonsterBrain.SPEED * dt + .001f, "speed never increases on slopes");
                if (b.state == MonsterBrain.State.CHASE && Math.hypot(b.x, direction * 500 - b.y) > b.attackRange + .1f)
                    near((float) Math.hypot(b.movedX, b.movedY), MonsterBrain.SPEED * dt, "zigzag keeps constant speed across corridor turns");
                if (b.left != previous) {
                    if (b.state == MonsterBrain.State.CHASE) check(frames - lastTurn > 1, "no consecutive-frame flip oscillation");
                    turns++; lastTurn = frames;
                }
                previous = b.left;
            }
            check(b.y * direction > 300 && b.state == MonsterBrain.State.ATTACK, "zigzag reaches vertical target");
            check(turns < frames / 2, "hysteresis prevents per-frame flips, including final attack orientation");
        }
        b = walking(-10, 0, 0);
        b.update(.1f, 0, 500, FIELD);
        check(b.x > 0 && !b.left, "zigzag crosses target X without flipping");
        b.update(.1f, 0, 500, FIELD);
        check(!b.left, "horizontal sense persists past the target until corridor threshold");
        b = walking(1999, 0, 2000);
        b.update(1, 2000, 500, FIELD);
        check(Math.abs(b.movedY) <= MonsterBrain.MAX_SLOPE * Math.abs(b.movedX) + .001f && b.x <= 2000,
            "boundary cannot turn a diagonal into vertical sliding");
        b = walking(0, 0, 100); b.update(.1f, 100, 0, FIELD);
        check(b.state == MonsterBrain.State.ATTACK && b.x == 0, "attack before bodies overlap");
        b.update(1.6f, 500, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "completed attack resumes chase when target leaves");
        b.update(.1f, 100, 0, FIELD); revision = b.revision;
        b.update(.7f, 100, 0, FIELD);
        check(b.revision == revision, "recovery holds final attack pose");
        b.update(b.attackDelay, 100, 0, FIELD);
        check(b.revision == revision + 1, "repeat attack starts once after cooldown");
        b.health = 1; // Isolate fatal animation timing.
        check(b.hit(), "impact interrupts attack");
        check(!b.hit(), "later impacts cannot restart hurt");
        b.update(10, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.DISAPPEARING && b.elapsed == 0, "large delta cannot skip disappearance");
        b.update(.99f, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.DISAPPEARING, "full disappearance duration");
        b.update(.02f, 0, 0, FIELD); b.update(10, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.DONE && !b.spawnDue() && !b.hit(), "done cannot respawn or take hits");
        b = brain(); b.cancel(); b.update(100, 0, 0, FIELD);
        check(!b.spawnDue(), "retired scene cannot spawn later");

        b = walking(0, 0, 500);
        b.update(.1f, 601, 0, FIELD);
        check(b.state == MonsterBrain.State.IDLE && b.x == 0, "stops immediately beyond 600 world pixels");
        revision = b.revision;
        b.update(0, 601, 0, FIELD);
        near(b.elapsed, 0, "pause freezes idle cycle");
        b.update(1.99f, 601, 0, FIELD);
        check(b.state == MonsterBrain.State.IDLE && b.revision == revision && b.x == 0,
            "two idle repetitions without restarting or moving");
        b.update(.02f, 601, 0, FIELD);
        check(b.state == MonsterBrain.State.ANGER, "anger after exactly two idle cycles");
        b.update(.99f, 601, 0, FIELD);
        check(b.state == MonsterBrain.State.ANGER, "anger plays once in full");
        b.update(.02f, 601, 0, FIELD);
        check(b.state == MonsterBrain.State.IDLE && b.elapsed == 0, "repeat idle and anger indefinitely");
        b.update(.1f, 600, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "resumes at inclusive 600 pixel boundary");
        b.update(.1f, 600, 0, FIELD);
        near(b.x, 15, "resumed chase actually moves");
        b.update(.1f, b.x + 450, 450, FIELD);
        check(b.state == MonsterBrain.State.IDLE, "range uses Euclidean ground distance");
        b.health = 1;
        check(b.hit(), "idle remains vulnerable");
        b.update(.81f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DISAPPEARING, "distance cannot interrupt hurt");
        b = brain(); b.spawn(0, 0, 1000); b.update(.7f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.IDLE, "far spawn enters idle after appearance");
        b.update(2.01f, 1000, 0, FIELD);
        b.update(.1f, 500, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "nearby mage interrupts anger immediately");
        b.update(.1f, 1000, 0, FIELD); b.update(2.01f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.ANGER && b.hit(), "anger remains vulnerable");

        b = walking(0, 0, 100); b.update(.01f, 100, 0, FIELD);
        b.update(.32f, 100, 0, FIELD);
        check(!b.attackImpact, "attack does not hit before its middle frame");
        b.update(.02f, 100, 0, FIELD);
        check(b.attackImpact, "attack hits at strike frame");
        b.update(.1f, 100, 0, FIELD);
        check(!b.attackImpact, "one hit per swing");
        b = walking(0, 0, 100); b.update(.01f, 100, 0, FIELD);
        b.update(.4f, 400, 0, FIELD);
        check(!b.attackImpact, "mage can dodge by leaving reach before strike");
        b = walking(0, 0, 100); b.update(.01f, 100, 0, FIELD);
        b.update(.4f, -100, 0, FIELD);
        check(!b.attackImpact, "swing cannot hit behind the monster");

        b = new MonsterBrain(.5f, .6f, 1.2f, .8f, 1, 1, 1, 154);
        b.attackRandom.setSeed(4096);
        b.spawn(0, 0, 100); b.update(.5f, 100, 0, FIELD); b.update(.01f, 100, 0, FIELD);
        boolean[] seen = new boolean[2];
        boolean repeated = false, variedDelay = false;
        int previousVariant = -1;
        float previousDelay = -1;
        for (int swing = 0; swing < 30; swing++) {
            int variant = b.attackVariant;
            float delay = b.attackDelay;
            seen[variant] = true;
            repeated |= variant == previousVariant;
            variedDelay |= previousDelay >= 0 && delay != previousDelay;
            check(delay >= MonsterBrain.MIN_ATTACK_DELAY && delay <= MonsterBrain.MAX_ATTACK_DELAY,
                "random recovery stays within configured bounds");
            float duration = variant == 0 ? .6f : 1.2f;
            revision = b.revision;
            b.update(duration * .5f - .01f, 100, 0, FIELD);
            check(!b.attackImpact && b.revision == revision && b.attackVariant == variant && b.attackDelay == delay,
                "random variant and recovery stay stable during a swing");
            b.update(.02f, 100, 0, FIELD);
            check(b.attackImpact, "each variant uses its own duration for impact");
            b.update(duration * .5f, 100, 0, FIELD);
            check(!b.attackImpact && b.revision == revision, "no second hit or early restart during recovery");
            b.update(delay - .02f, 100, 0, FIELD);
            check(b.revision == revision, "each randomly drawn recovery lasts in full");
            b.update(.02f, 100, 0, FIELD);
            check(b.revision == revision + 1, "new draw only when next swing starts");
            previousVariant = variant; previousDelay = delay;
        }
        check(seen[0] && seen[1] && repeated && variedDelay,
            "seeded sequence uses both attacks, allows repeats and varies timing");
        float duration = b.attackVariant == 0 ? .6f : 1.2f;
        b.update(duration + .01f, 400, 0, FIELD);
        check(b.state == MonsterBrain.State.ATTACK, "recovery still applies when mage is knocked out of reach");
        b.update(b.attackDelay, 400, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "pursuit resumes after recovery");

        b = walking(0, 0, 100);
        check(b.health == 3, "every monster starts with three health units");
        check(b.hit(1, 0) && b.health == 2, "first impact removes exactly one health unit");
        b.update(0, 100, 0, FIELD);
        near(b.x, 0, "pause freezes monster recoil");
        b.update(.1f, 100, 0, FIELD);
        check(b.x > 0 && b.x < MonsterBrain.HIT_RECOIL, "monster recoil progresses smoothly");
        check(!b.hit(1, 0) && b.health == 2, "hurt rejects damage without losing more health");
        b.update(.1f, 100, 0, FIELD);
        near(b.x, 45, "monster recoil completes at 45 pixels");
        b.update(.61f, 100, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "nonfatal hurt resumes pursuit without disappearance");
        check(b.hit(-1, 0) && b.health == 1, "second impact leaves one health unit");
        b.update(.81f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.IDLE, "nonfatal recovery respects 600 pixel pursuit range");
        check(b.hit(-1, 0) && b.health == 0, "third impact is lethal");
        check(!b.hit() && b.health == 0, "health cannot drop below zero during lethal hurt");
        b.update(.81f, 100, 0, FIELD);
        near(b.x, -45, "lethal hit also recoils");
        check(b.state == MonsterBrain.State.DISAPPEARING, "zero health starts disappearance after full hurt");
        b = walking(1990, 1990, 1500);
        b.hit(1, 1); b.update(.2f, 1500, 1500, FIELD);
        near(b.x, 2000, "knockback remains inside background X");
        near(b.y, 2000, "knockback remains inside background Y");
        check(RotationContact.touches(-400, 0, 400, 0, 130), "fast rotation crossing cannot tunnel through monster");
        check(!RotationContact.touches(-400, 200, 400, 200, 130), "nearby parallel pass misses");
        check(RotationContact.touches(0, 100, 0, 100, 130), "stationary overlapping spin touches");

        b = new MonsterBrain(1, new float[]{1}, 1, 8f / 6, 8f / 12, 8f / 6, 1, 160);
        b.spawn(0, 0, 100); b.update(1, 100, 0, FIELD); b.update(.01f, 100, 0, FIELD);
        for (int i = 0; i < 5; i++) {
            check(b.attackVariant == 0, "spider always selects its single attack");
            b.update(1 + b.attackDelay + .01f, 100, 0, FIELD);
        }
        check(b.hit(1, 0), "spider can receive nonfatal rotation impact");
        b.update(1.01f, 100, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "nonfatal spider hurt skips death and disappearance");
        check(b.hit(-1, 0) && b.health == 1, "spider survives second hit");
        b.update(1.01f, 100, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "spider recovers while health remains");
        check(b.hit(-1, 0) && b.health == 0, "third hit starts spider death sequence");
        b.update(10, 0, 0, FIELD);
        check(b.state == MonsterBrain.State.DEAD && b.elapsed == 0, "large delta cannot skip spider_dead");
        check(!b.hit() && !b.touchable(), "dying spider cannot be hit again");
        b.update(0, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DEAD && b.elapsed == 0, "pause freezes spider_dead");
        b.update(1.32f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DEAD, "full authored death duration before disappearance");
        b.update(.02f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DISAPPEARING && b.elapsed == 0, "death then full disappearance");
        b.update(.65f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DISAPPEARING, "disappearance is not cut short");
        b.update(.02f, 1000, 0, FIELD);
        check(b.state == MonsterBrain.State.DONE, "spider removed only after death and disappearance");

        b = walking(0, 0, 100); b.update(.01f, 100, 0, FIELD);
        b.update(.4f, 100, 0, FIELD, true);
        check(b.state == MonsterBrain.State.IDLE && !b.attackImpact && b.x == 0, "incantation interrupts pending strike");
        b.update(2.01f, 100, 0, FIELD, true);
        check(b.state == MonsterBrain.State.ANGER && b.x == 0, "held nearby enemy plays anger after two idle loops");
        b.update(1.01f, 100, 0, FIELD, true);
        check(b.state == MonsterBrain.State.IDLE && !b.attackImpact, "held enemy repeats idle instead of attacking");
        b.update(.01f, 100, 0, FIELD);
        check(b.state == MonsterBrain.State.CHASE, "enemy resumes after magic ends");
        b = brain(); b.spawn(0, 0, 100); b.update(.7f, 100, 0, FIELD, true);
        check(b.state == MonsterBrain.State.IDLE, "new appearance ends in idle during incantation");
        b.health = 1; b.hit(); b.update(.81f, 100, 0, FIELD, true);
        check(b.state == MonsterBrain.State.DISAPPEARING, "incantation never replaces a death sequence");

        b = walking(0, 0, 100);
        check(b.hit(3, 4, MonsterBrain.STAFF_RECOIL) && !b.hit(-1, 0), "rejected hit cannot replace staff recoil");
        near(measureHurt(b), 65, "full diagonal staff recoil");
        near(b.x, 39, "staff follows away direction X");
        near(b.y, 52, "staff follows away direction Y");
        check(b.hit(-1, 0) && !b.hit(1, 0, MonsterBrain.STAFF_RECOIL), "normal hit restores its own recoil");
        near(measureHurt(b), 45, "normal recoil following staff");
        b = walking(1990, 0, 1500);
        check(b.hit(1, 0, MonsterBrain.STAFF_RECOIL), "staff near boundary");
        near(measureHurt(b), 10, "staff stops at the field edge");
        near(b.x, FIELD.maxX(), "staff stays inside terrain");

        MonsterSpawn spawn = new MonsterSpawn();
        ForestBounds visible = new ForestBounds(-600, -100, 600, 100);
        for (int i = 0; i < 100; i++) {
            check(spawn.find(visible, 0, 0, 400), "valid spawn found");
            check(spawn.x >= -600 && spawn.x <= 600 && Math.abs(spawn.y) <= 100
                && Math.hypot(spawn.x, spawn.y) >= 400, "spawn respects visibility and distance");
        }
        check(!spawn.find(visible, 0, 0, 1000), "impossible viewport defers spawn");
        for (int side = 0; side < 4; side++) {
            check(spawn.find(FIELD, 0, 0, 300, side, null), "all four preferred spawn directions are supported");
            check(MonsterSpawn.sector(spawn.x, spawn.y) == side, "preferred side is used when space permits");
        }
        check(!spawn.find(FIELD, 0, 0, 300, 0, new MonsterSpawn.SiteFilter() {
            public boolean accepts(float x, float y) { return false; }
        }), "occupied spawn region defers instead of ignoring separation");

        for (boolean left : new boolean[]{false, true}) {
            SpellJet shot = jet(left); float target = left ? -600 : 600;
            shot.advance(.02f);
            check(!shot.hit(target - 20, 90, target + 20, 110), "no full-range hit at release");
            shot.advance(.5f);
            check(shot.hit(target - 20, 90, target + 20, 110), "fast beam sweep hits in both directions");
            check(!shot.hit(target - 20, 90, target + 20, 110), "one hit per cast identity");
            SpellJet miss = jet(left); miss.advance(2);
            check(!miss.hit(target - 20, 400, target + 20, 500), "vertical body miss");
            check(miss.expired(), "expired jet retired");
        }
        SpellJet reused = jet(false);
        reused.advance(.5f);
        reused.advance(.1f);
        check(reused.hit(-100, 50, 2000, 110), "first incarnation consumed");
        reused.reset(2, 50, 60, true, 250, .4f, .1f, .25f, 10);
        check(reused.id == 2 && reused.x == 50 && reused.y == 60 && reused.sign == -1
            && reused.speed == 250 && reused.life == .4f && reused.emissionSeconds == .1f
            && reused.endSpeed == .25f && reused.halfLength == 10 && !reused.consumed
            && reused.previousAge == 0 && reused.age == 0, "fresh swept envelope after reuse");
        reused.advance(2);
        check(reused.hit(-10, 55, 0, 65), "last sweep still hits after a large delta");
        SpellJet slow = jet(false), fast = jet(false);
        for (int i = 0; i < 30; i++) slow.advance(.01f);
        fast.advance(.3f);
        near(slow.distance(slow.age), fast.distance(fast.age), "integrated slowdown independent of frame rate");
        check(slow.distance(.4f) - slow.distance(.3f) < slow.distance(.1f), "jet slows with age");
        for (int sx : new int[]{-1, 1}) for (int sy : new int[]{-1, 1}) {
            MonsterTilt tilt = new MonsterTilt(384, 512, 192, 92, 1, 1, new float[8]);
            tilt.update(sx, sy * MonsterBrain.MAX_SLOPE, .3f, false);
            near(tilt.degrees, sx * sy * 10, "visual angle is one third of the actual diagonal, respecting flip");
            // Rigid rotation preserves distance to ground pivot at every image corner.
            near((float) Math.hypot(tilt.offsets[0] - 192, tilt.offsets[1] - 92),
                (float) Math.hypot(192, 92), "tilt is rigid around unchanged ground contact");
            float angle = tilt.degrees;
            tilt.update(-sx, -sy, 1, true); near(tilt.degrees, angle, "hurt freezes visual inclination");
            tilt.update(0, 0, 1, false); near(tilt.degrees, 0, "standing returns upright");
        }
        System.out.println("MonsterTest: " + assertions + " assertions passed");
    }
    private static void checkPursuitGeometry() {
        MonsterBrain direct = walking(0, 0, 500);
        direct.update(3, 500, 0, FIELD);
        check(direct.x == 500 - direct.attackRange && direct.state == MonsterBrain.State.CHASE,
            "a long step stops at first contact without starting the swing");
        direct.update(.01f, 500, 0, FIELD);
        check(direct.state == MonsterBrain.State.ATTACK, "the next decision starts the swing");

        // A 30-degree leg toward (0,162) is tangent at distance 81 along the ray.
        float radius = (float) Math.sqrt(162 * 162 - 81 * 81);
        for (int offset = 0; offset <= 1; offset++) {
            MonsterBrain leg = new MonsterBrain(1, 1, 1, 1, 1, 1, 1, radius);
            leg.spawn(0, 0, 0);
            leg.update(1, 0, 162 + offset, FIELD);
            leg.update(1, 0, 162 + offset, FIELD);
            check(leg.zigzag, "vertical pursuit takes an oblique leg");
            near((float) Math.hypot(leg.movedX, leg.movedY), offset == 0 ? 81 : MonsterBrain.SPEED,
                "a tangent stops at contact, a near miss keeps full speed");
        }

        MonsterBrain slope = walking(0, 0, 400);
        float threshold = MonsterBrain.MAX_SLOPE * 400;
        slope.update(.01f, 400, threshold, FIELD);
        check(!slope.zigzag, "exact slope threshold stays direct");
        slope.update(.01f, slope.x + 400, slope.y + threshold + 1, FIELD);
        check(slope.zigzag, "steeper approach enters zigzag");
        slope.update(.01f, slope.x + 400, slope.y + threshold * .9f, FIELD);
        check(slope.zigzag, "hysteresis retains the current leg");
        slope.update(.01f, slope.x + 400, slope.y + threshold * .8f, FIELD);
        check(!slope.zigzag, "shallower approach leaves zigzag");

        MonsterBrain edge = walking(2000, 0, 2400);
        edge.update(.1f, 2400, 0, FIELD);
        check(edge.blocked && edge.movedX == 0 && edge.movedY == 0 && edge.state == MonsterBrain.State.CHASE,
            "no accepted motion at the edge");
        edge.update(.1f, 1400, 0, FIELD);
        check(!edge.blocked && edge.left && edge.x == 1985, "a target exactly 600 pixels away is pursued");
    }

    private static void checkAttackMarkers() {
        MonsterBrain attacker = walking(0, 0, 100);
        attacker.attackRandom.setSeed(101);
        attacker.update(.01f, 100, 0, FIELD);
        int revision = attacker.revision;
        attacker.update(4, attacker.attackRange + MonsterBrain.ATTACK_EXIT_MARGIN, 0, FIELD);
        check(attacker.attackImpact && attacker.revision == revision + 1 && attacker.elapsed == 0,
            "a long step delivers the prior impact and starts only one new swing");
        check(attacker.hit() && !attacker.attackImpact, "a wound cancels the undelivered impact");
        attacker.update(0, 100, 0, FIELD);
        check(attacker.state == MonsterBrain.State.HURT && attacker.elapsed == 0, "paused wound keeps its first pose");
        attacker.update(.8f, 100, 0, FIELD);
        check(attacker.state == MonsterBrain.State.CHASE, "wound resumes on the clip clock");

        MonsterBrain miss = walking(0, 0, 100);
        miss.update(.01f, 100, 0, FIELD);
        miss.update(.34f, miss.attackRange + MonsterBrain.ATTACK_EXIT_MARGIN + .01f, 0, FIELD);
        check(!miss.attackImpact, "just outside the exit margin the strike misses");
        miss.update(.01f, 100, 0, FIELD);
        check(!miss.attackImpact, "returning within range cannot repeat a missed strike");
    }

    private static float measureHurt(MonsterBrain b) {
        float distance = 0;
        for (int i = 0; i < 100 && b.state == MonsterBrain.State.HURT; i++) {
            float x = b.x, y = b.y;
            b.update(.02f, 100, 0, FIELD);
            distance += Math.hypot(b.x - x, b.y - y);
        }
        check(b.state != MonsterBrain.State.HURT, "hurt completes");
        System.out.println("HURT travel: " + distance + " px");
        return distance;
    }
    private static SpellJet jet(boolean left) {
        SpellJet jet = new SpellJet();
        jet.reset(1, 0, 100, left, 3312.5f, .485f, .18f, .12f, 105);
        return jet;
    }
    private static void near(float a, float b, String message) { check(Math.abs(a - b) < .002f, message); }
    private static void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
}
