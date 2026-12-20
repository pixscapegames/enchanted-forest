package games.pixscape.enchantedforest;

import games.pixscape.runtime.loading.SceneLoadHandle;

/** Serializes visits on the application thread. Only the host drives Pixscape. */
final class SceneDirector {
    interface Host {
        boolean hasScene(String name);
        SceneLoadHandle begin(GameScene next, int width, int height);
        void present(float seconds);
    }

    private final Host host;
    private GameScene active;
    private GameScene pending;
    private SceneLoadHandle loading;
    private Throwable failure;
    private int width, height;
    private boolean closed;

    SceneDirector(Host host) {
        this.host = host;
    }

    /** The first valid request wins. The current frame can still finish. */
    boolean request(GameScene next) {
        if (closed || pending != null || next == null || next == active) return false;
        String name = next.name();
        if (name == null || !host.hasScene(name)) return false;
        pending = next;
        failure = null;
        return true;
    }

    void frame(float seconds, boolean inputEnabled) {
        if (closed) return;
        boolean changing = pending != null;
        if (changing && !advanceTransition(inputEnabled)) return;
        if (active == null) return;

        // The frame publishing READY still includes loading time.
        float delta = changing || !inputEnabled ? 0f : seconds;
        active.update(delta, inputEnabled);
        host.present(delta);
    }

    private boolean advanceTransition(boolean inputEnabled) {
        try {
            if (loading == null) {
                leaveScene();
                loading = host.begin(pending, width, height);
            }
            // Yield between steps so browser asset requests can complete.
            loading.update();
            if (loading.isFailed()) return fail(loading.failure());
            if (!loading.isReady()) return false;

            active = pending;
            active.enter(this);
            if (width > 0) active.resize(width, height);
            if (!inputEnabled) active.suspend();
        } catch (RuntimeException error) {
            return fail(error);
        }
        pending = null;
        loading = null;
        return true;
    }

    private boolean fail(Throwable reason) {
        failure = reason;
        try {
            leaveScene();
        } catch (RuntimeException cleanup) {
            if (cleanup != reason) reason.addSuppressed(cleanup);
        }
        pending = null;
        loading = null;
        return false;
    }

    Throwable failure() {
        return failure;
    }

    void resize(int width, int height) {
        if (closed || width <= 0 || height <= 0) return;
        this.width = width;
        this.height = height;
        if (active != null) active.resize(width, height);
    }

    void suspend() {
        if (active != null) active.suspend();
    }

    private void leaveScene() {
        GameScene previous = active;
        active = null;
        if (previous != null) previous.exit();
    }

    void close() {
        if (closed) return;
        closed = true;
        pending = null;
        loading = null; // Engine disposal cancels an unfinished load.
        leaveScene();
    }
}
