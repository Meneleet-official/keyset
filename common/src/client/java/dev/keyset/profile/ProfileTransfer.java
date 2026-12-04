package dev.keyset.profile;

import java.nio.file.Path;
import java.util.Locale;

/** What counts as a file Keyset can import. */
public final class ProfileTransfer {
    private ProfileTransfer() {}

    /** Profile exports are JSON; a Minecraft options.txt is converted to a profile on import and a zip is a Keyset backup. */
    public static boolean isImportable(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".json") || name.endsWith(".txt") || name.endsWith(".zip");
    }
}
