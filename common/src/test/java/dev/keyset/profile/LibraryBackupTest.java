package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LibraryBackupTest {
    @TempDir Path directory;

    @Test
    void roundTripsProfilesThemesAndInterface() throws IOException {
        ModpackPreset profile = new ModpackPreset("p1", 1, "Mine",
                Map.of("key.jump", new Binding("key.keyboard.space", false, false, false)), true);
        SavedTheme theme = SavedTheme.capture("Dark", UiAppearance.defaults());
        InterfacePreset ui = new InterfacePreset(1, List.of("key.categories.misc"), List.of("jei"), null, null);
        Path zip = directory.resolve("backup.zip");
        LibraryBackup.write(zip, List.of(profile), List.of(theme), ui);

        LibraryBackup.Contents contents = LibraryBackup.extract(zip, directory.resolve("out"));
        assertEquals(1, contents.profiles().size());
        assertEquals("Mine", ModpackPreset.read(contents.profiles().get(0), false).profileName());
        assertEquals(1, contents.themes().size());
        assertNotNull(contents.interfaceFile());
        assertEquals(List.of("jei"), InterfacePreset.read(contents.interfaceFile()).hiddenMods());
    }

    @Test
    void unknownEntriesAndPathTricksAreIgnored() throws IOException {
        Path zip = directory.resolve("odd.zip");
        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream archive = new ZipOutputStream(out)) {
            for (String name : new String[] {"../evil.json", "readme.txt", "profiles/../../x.json"}) {
                archive.putNextEntry(new ZipEntry(name));
                archive.write("{}".getBytes());
                archive.closeEntry();
            }
        }
        Path out = directory.resolve("out");
        LibraryBackup.Contents contents = LibraryBackup.extract(zip, out);
        assertTrue(contents.themes().isEmpty());
        assertNull(contents.interfaceFile());
        assertTrue(contents.profiles().stream().allMatch(p -> p.startsWith(out)));
        assertTrue(Files.notExists(directory.resolve("evil.json")));
    }

    @Test
    void aFileThatIsNotAZipIsRejected() throws IOException {
        Path file = directory.resolve("fake.zip");
        Files.writeString(file, "not a zip");
        assertTrue(LibraryBackup.isBackup(file));
        assertThrows(IOException.class, () -> LibraryBackup.extract(file, directory.resolve("out")));
    }
}
