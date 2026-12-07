package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProfilePathsSandboxTest {
    @Test
    void detectsTheModrinthSandboxVariable() {
        assertTrue(ProfilePaths.insideModrinthSandbox(Map.of("INSIDE_MODRINTH_SANDBOX", "1")));
        assertFalse(ProfilePaths.insideModrinthSandbox(Map.of()));
        assertFalse(ProfilePaths.insideModrinthSandbox(Map.of("INSIDE_MODRINTH_SANDBOX", " ")));
    }

    @Test
    void writableDirectoryIsUsableAndCreated(@TempDir Path temp) {
        Path directory = temp.resolve("a/b");
        assertTrue(ProfilePaths.isUsableDirectory(directory));
        assertTrue(Files.isDirectory(directory));
    }

    @Test
    void unreachableDirectoryIsReportedNotThrown(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("occupied"), "x");
        // A path below a regular file can never become a directory, like a folder a sandbox refuses to open.
        assertFalse(ProfilePaths.isUsableDirectory(file.resolve("child")));
    }
}
