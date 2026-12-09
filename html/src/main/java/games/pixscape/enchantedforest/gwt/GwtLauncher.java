package games.pixscape.enchantedforest.gwt;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.gwt.GwtApplication;
import com.badlogic.gdx.backends.gwt.GwtApplicationConfiguration;
import games.pixscape.enchantedforest.EnchantedForestGame;

/** Launches the GWT application. */
public class GwtLauncher extends GwtApplication {
        @Override
        public GwtApplicationConfiguration getConfig () {
            // Resizable application, uses available space in browser with no padding:
            GwtApplicationConfiguration cfg = new GwtApplicationConfiguration(true);
            cfg.useGL30 = true;
            cfg.padVertical = 0;
            cfg.padHorizontal = 0;
            return cfg;
            // If you want a fixed size application, comment out the above resizable section,
            // and uncomment below:
            //return new GwtApplicationConfiguration(640, 480);
        }
        @Override
        public ApplicationListener createApplicationListener () {
            EnchantedForestGame game = new EnchantedForestGame();
            bindFocus(game);
            return game;
        }

        private native void bindFocus(EnchantedForestGame game) /*-{
            function focus(value) {
                game.@games.pixscape.enchantedforest.EnchantedForestGame::setInputFocused(Z)(value);
            }
            $wnd.addEventListener('blur', $entry(function() { focus(false); }));
            $wnd.addEventListener('focus', $entry(function() { focus(!$doc.hidden); }));
            $doc.addEventListener('visibilitychange', $entry(function() {
                focus(!$doc.hidden && $doc.hasFocus());
            }));
            focus(!$doc.hidden && $doc.hasFocus());
        }-*/;
}
