package games.pixscape.enchantedforest.teavm;

import com.github.xpenatan.gdx.teavm.backends.web.WebApplication;
import com.github.xpenatan.gdx.teavm.backends.web.WebApplicationConfiguration;
import games.pixscape.enchantedforest.EnchantedForestGame;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

public final class TeaVMLauncher {
    public static void main(String[] args) {
        WebApplicationConfiguration config = new WebApplicationConfiguration("canvas");
        config.useGL30 = true;
        config.width = config.height = 0;
        config.usePhysicalPixels = false;
        EnchantedForestGame game = new EnchantedForestGame();
        bindFocus(game::setInputFocused);
        new WebApplication(game, config);
    }

    @JSFunctor
    private interface FocusHandler extends JSObject {
        void focus(boolean focused);
    }

    @JSBody(params = "focus", script =
        "function refresh() { focus(!document.hidden && document.hasFocus()); }" +
        "window.addEventListener('blur', function() { focus(false); });" +
        "window.addEventListener('focus', refresh);" +
        "document.addEventListener('visibilitychange', refresh);" +
        "refresh();")
    private static native void bindFocus(FocusHandler focus);
}
