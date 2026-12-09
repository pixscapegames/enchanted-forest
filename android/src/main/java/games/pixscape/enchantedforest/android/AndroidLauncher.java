package games.pixscape.enchantedforest.android;

import android.os.Bundle;

import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import games.pixscape.enchantedforest.EnchantedForestGame;

/** Launches the Android application. */
public class AndroidLauncher extends AndroidApplication {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AndroidApplicationConfiguration configuration = new AndroidApplicationConfiguration();
        configuration.useGL30 = true;
        configuration.useImmersiveMode = true; // Recommended, but not required.
        initialize(new EnchantedForestGame(), configuration);
    }
}
