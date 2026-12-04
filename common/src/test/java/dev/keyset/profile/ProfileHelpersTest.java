package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProfileHelpersTest {
    @TempDir Path directory;

    private static Profile profile(String id, String name) { return new Profile(id, name, Map.of()); }

    @Test
    void cycleWrapsInBothDirections() {
        List<Profile> profiles = List.of(profile("a", "A"), profile("b", "B"), profile("c", "C"));
        assertEquals("b", ProfileCycle.neighbor(profiles, "a", false).id());
        assertEquals("a", ProfileCycle.neighbor(profiles, "c", false).id());
        assertEquals("c", ProfileCycle.neighbor(profiles, "a", true).id());
        assertEquals("b", ProfileCycle.neighbor(profiles, "missing", false).id());
    }

    @Test
    void cycleNeedsTwoProfiles() {
        assertNull(ProfileCycle.neighbor(List.of(profile("a", "A")), "a", false));
        assertNull(ProfileCycle.neighbor(List.of(), "a", true));
    }

    @Test
    void importsJsonAndOptionsFilesOnly() {
        assertTrue(ProfileTransfer.isImportable(Path.of("keyset-profiles.json")));
        assertTrue(ProfileTransfer.isImportable(Path.of("B.JSON")));
        assertTrue(ProfileTransfer.isImportable(Path.of("options.txt")));
        assertFalse(ProfileTransfer.isImportable(Path.of("screenshot.png")));
    }

    @Test
    void backupCopiesTheFileAndKeepsOnlyTheNewest() throws Exception {
        Path file = directory.resolve("profiles.json");
        assertNull(ProfileBackups.create(file, "none"));
        Files.writeString(file, "{\"v\":1}");
        for (int i = 0; i < ProfileBackups.KEEP + 5; i++) {
            Path backup = ProfileBackups.create(file, "test");
            assertTrue(Files.isRegularFile(backup));
            assertEquals("{\"v\":1}", Files.readString(backup));
        }
        try (var backups = Files.list(directory.resolve("backups"))) {
            assertEquals(ProfileBackups.KEEP, backups.count());
        }
    }
}
