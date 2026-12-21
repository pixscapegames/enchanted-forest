package games.pixscape.enchantedforest.scene;

import games.pixscape.runtime.loading.SceneLoadHandle;
import games.pixscape.runtime.loading.SceneLoadPhase;

/** A two-step load makes each frame boundary observable without GL or a project. */
public final class SceneDirectorTest implements SceneDirector.Host {
    private final SceneDirector scenes = new SceneDirector(this);
    private final StringBuilder events = new StringBuilder();
    private Load load;
    private int frames;

    public static void main(String[] args) {
        new SceneDirectorTest().travel();
        new SceneDirectorTest().failAndRetry();
        new SceneDirectorTest().closeDuringLoad();
        System.out.println("SceneDirectorTest passed");
    }

    private void travel() {
        Visit forest = new Visit("forest");
        Visit village = new Visit("village");
        scenes.resize(640, 360);
        check(scenes.request(forest), "initial visit");
        check(!scenes.request(village), "first request wins");
        scenes.frame(4, true);
        expect("begin forest 640x360 step");
        check(!scenes.request(village), "cannot replace a load in progress");
        scenes.resize(800, 600);
        scenes.resize(960, 540);
        scenes.resize(0, 0);
        scenes.frame(3, false);
        expect("step enter forest resize 960x540 suspend update 0.0 false present 0.0");

        scenes.frame(.5f, true);
        scenes.suspend();
        scenes.frame(1, false);
        scenes.resize(320, 240);
        expect("update 0.5 true present 0.5 suspend update 0.0 false present 0.0 resize 320x240");
        check(!scenes.request(forest) && !scenes.request(new Visit("missing")), "reject before exit");
        forest.destination = village;
        scenes.frame(.25f, true);
        expect("update 0.25 true present 0.25");
        scenes.frame(1, true);
        expect("exit forest begin village 320x240 step");
        scenes.frame(1, true);
        expect("step enter village resize 320x240 update 0.0 true present 0.0");
        check(frames == 5, "one presentation per active frame");
        check(scenes.request(new Visit("forest")), "queue return");
        scenes.close();
        scenes.close();
        scenes.frame(1, true);
        expect("exit village");
        check(!scenes.request(new Visit("forest")), "closed director");
    }

    private void failAndRetry() {
        Visit forest = new Visit("forest");
        scenes.request(forest);
        scenes.frame(1, true);
        scenes.frame(1, true);
        expect("begin forest 0x0 step step enter forest update 0.0 true present 0.0");

        scenes.request(new Visit("village"));
        scenes.frame(1, true);
        load.failure = new IllegalStateException("missing dependency");
        scenes.frame(1, true);
        scenes.frame(1, true);
        check(scenes.failure() == load.failure, "original failure retained");
        expect("exit forest begin village 0x0 step step");

        Visit broken = new Visit("village");
        broken.enterFailure = new IllegalStateException("missing actor");
        check(scenes.request(broken), "retry after loading failure");
        scenes.frame(1, true);
        scenes.frame(1, true);
        check(scenes.failure() == broken.enterFailure, "activation failure retained");
        expect("begin village 0x0 step step enter village exit village");

        Visit invalid = new Visit("forest");
        invalid.prepareFailure = new IllegalArgumentException("bad configuration");
        check(scenes.request(invalid), "retry after partial entry");
        scenes.frame(1, true);
        check(scenes.failure() == invalid.prepareFailure, "preparation failure");
        expect("begin forest 0x0");
        check(scenes.request(new Visit("forest")), "retry after preparation failure");
        scenes.frame(1, true);
        scenes.frame(1, true);
        check(scenes.failure() == null, "successful recovery");
        expect("begin forest 0x0 step step enter forest update 0.0 true present 0.0");
        scenes.close();
    }

    private void closeDuringLoad() {
        scenes.request(new Visit("forest"));
        scenes.frame(1, true);
        scenes.close();
        scenes.resize(640, 480);
        scenes.frame(1, true);
        check(load.steps == 1, "abandoned handle must never advance again");
        expect("begin forest 0x0 step");
    }

    @Override public boolean hasScene(String name) {
        return "forest".equals(name) || "village".equals(name);
    }

    @Override public SceneLoadHandle begin(GameScene next, int width, int height) {
        events.append("begin ").append(next.name()).append(' ').append(width).append('x').append(height).append(' ');
        next.beforeLoad();
        load = new Load();
        return load;
    }

    @Override public void present(float seconds) {
        events.append("present ").append(seconds).append(' ');
        frames++;
    }

    private final class Visit implements GameScene {
        final String name;
        GameScene destination;
        RuntimeException prepareFailure, enterFailure;

        Visit(String name) { this.name = name; }
        @Override public String name() { return name; }
        @Override public void beforeLoad() {
            if (prepareFailure != null) throw prepareFailure;
        }
        @Override public void enter(SceneDirector director) {
            check(load.isReady() && director == scenes, "enter after READY");
            events.append("enter ").append(name).append(' ');
            if (enterFailure != null) throw enterFailure;
        }
        @Override public void resize(int width, int height) {
            events.append("resize ").append(width).append('x').append(height).append(' ');
        }
        @Override public void update(float seconds, boolean inputEnabled) {
            events.append("update ").append(seconds).append(' ').append(inputEnabled).append(' ');
            if (destination != null) check(scenes.request(destination), "door request");
        }
        @Override public void suspend() { events.append("suspend "); }
        @Override public void exit() { events.append("exit ").append(name).append(' '); }
    }

    private final class Load implements SceneLoadHandle {
        int steps;
        Throwable failure;
        @Override public void update() { steps++; events.append("step "); }
        @Override public boolean isReady() { return steps == 2 && !isFailed(); }
        @Override public boolean isFailed() { return failure != null; }
        @Override public Throwable failure() { return failure; }
        @Override public float progress() { return steps * .5f; }
        @Override public SceneLoadPhase phase() { return isReady() ? SceneLoadPhase.READY : SceneLoadPhase.FILES; }
    }

    private void expect(String expected) {
        String actual = events.toString().trim();
        check(expected.equals(actual), "Expected " + expected + ", got " + actual);
        events.setLength(0);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
