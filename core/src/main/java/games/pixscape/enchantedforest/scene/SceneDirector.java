package games.pixscape.enchantedforest.scene;

import games.pixscape.runtime.loading.SceneLoadHandle;

/** Serializes visits on the application thread. Only the host drives Pixscape. */
public final class SceneDirector {
    public interface Host {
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

    public SceneDirector(Host host) {
        this.host = host;
    }

    /** The first valid request wins. The current frame can still finish. */
    public boolean request(GameScene next) {
        if (closed || pending != null || next == null || next == active) return false;
        String name = next.name();
        if (name == null || !host.hasScene(name)) return false;
        pending = next;
        failure = null;
        return true;
    }

    public void frame(float seconds, boolean inputEnabled) {
        if (closed) return;
        boolean entering = pending != null;
        if (entering && !advanceTransition(inputEnabled)) return;
        if (active == null) return;

        // The frame publishing READY still includes loading time.
        float delta = entering || !inputEnabled ? 0f : seconds;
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

            enterReadyScene(inputEnabled);
        } catch (RuntimeException error) {
            return fail(error);
        }
        pending = null;
        loading = null;
        return true;
    }

    private void enterReadyScene(boolean inputEnabled) {
        // Assign first so failure cleanup also exits a partially initialized visit.
        active = pending;
        active.enter(this);
        if (width > 0) active.resize(width, height);
        if (!inputEnabled) active.suspend();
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

    public Throwable failure() {
        return failure;
    }

    public void resize(int width, int height) {
        if (closed || width <= 0 || height <= 0) return;
        this.width = width;
        this.height = height;
        if (active != null) active.resize(width, height);
    }

    public void suspend() {
        if (active != null) active.suspend();
    }

    private void leaveScene() {
        GameScene previous = active;
        active = null;
        if (previous != null) previous.exit();
    }

    public void close() {
        if (closed) return;
        closed = true;
        pending = null;
        loading = null; // Engine disposal cancels an unfinished load.
        leaveScene();
    }
}
