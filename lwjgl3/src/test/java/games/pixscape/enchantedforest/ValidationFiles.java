package games.pixscape.enchantedforest;

import com.badlogic.gdx.files.FileHandle;

import java.nio.file.Files;
import java.nio.file.Path;

/** Desktop test captures belong to the module build, even when launched from the IDE. */
public final class ValidationFiles {
    private ValidationFiles() {}

    public static FileHandle file(String name) {
        String configured = System.getProperty("enchantedForest.validationDir");
        Path directory = configured == null || configured.isBlank() ? defaultDirectory() : Path.of(configured);
        Path output = directory.resolve(name).normalize();
        if (!directory.isAbsolute() || !output.startsWith(directory.normalize())) {
            throw new IllegalArgumentException("Invalid validation path: " + output);
        }
        FileHandle file = new FileHandle(output.toFile());
        file.parent().mkdirs();
        return file;
    }

    private static Path defaultDirectory() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.isRegularFile(dir.resolve("settings.gradle"))
                    && Files.isRegularFile(dir.resolve("lwjgl3/build.gradle"))) {
                return dir.resolve("lwjgl3/build/validation");
            }
        }
        throw new IllegalStateException("Cannot locate the Enchanted Forest project root");
    }
}
