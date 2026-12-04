package dev.keyset.profile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Everything of an installation in one zip: every profile (as a Keyset file), the saved themes and the interface
 * settings. Restoring only adds what is missing; the caller decides how each part is merged.
 */
public final class LibraryBackup {
    private static final int MAX_ENTRIES = 1000;
    private static final int MAX_ENTRY_BYTES = 1 << 20;

    private LibraryBackup() {}

    /** The extracted parts of a backup, as files in the extraction folder. */
    public record Contents(List<Path> profiles, List<Path> themes, Path interfaceFile) {}

    public static boolean isBackup(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /** Writes the zip. Profiles are written as plain (non-priority) files so restoring never switches the active one. */
    public static void write(Path zip, List<ModpackPreset> profiles, List<SavedTheme> themes, InterfacePreset interfaceSettings)
            throws IOException {
        Files.createDirectories(zip.toAbsolutePath().getParent());
        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream archive = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            int index = 1;
            for (ModpackPreset profile : profiles) add(archive, "profiles/" + index++ + ".json", profile.toJson());
            index = 1;
            for (SavedTheme theme : themes) add(archive, "themes/" + index++ + ".json", ThemeStore.encodeTheme(theme));
            if (interfaceSettings != null) add(archive, "interface.json", interfaceSettings.toJson());
        }
    }

    private static void add(ZipOutputStream archive, String name, String text) throws IOException {
        archive.putNextEntry(new ZipEntry(name));
        archive.write(text.getBytes(StandardCharsets.UTF_8));
        archive.closeEntry();
    }

    /**
     * Unpacks the known parts into {@code directory} under names this method chooses, so nothing in the zip can write
     * outside it. Oversized entries and anything unknown are skipped.
     */
    public static Contents extract(Path zip, Path directory) throws IOException {
        Files.createDirectories(directory);
        List<Path> profiles = new ArrayList<>();
        List<Path> themes = new ArrayList<>();
        Path interfaceFile = null;
        try (InputStream in = Files.newInputStream(zip); ZipInputStream archive = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            int seen = 0;
            while ((entry = archive.getNextEntry()) != null) {
                if (++seen > MAX_ENTRIES) break;
                String name = entry.getName();
                if (entry.isDirectory() || !name.endsWith(".json")) continue;
                byte[] data = readBounded(archive);
                if (data == null) continue;
                Path target;
                if (name.startsWith("profiles/")) {
                    target = directory.resolve("profile-" + profiles.size() + ".json");
                    profiles.add(target);
                } else if (name.startsWith("themes/")) {
                    target = directory.resolve("theme-" + themes.size() + ".json");
                    themes.add(target);
                } else if (name.equals("interface.json")) {
                    target = directory.resolve("interface.json");
                    interfaceFile = target;
                } else {
                    continue;
                }
                Files.write(target, data);
            }
            if (seen == 0) throw new IOException("Not a Keyset backup: " + zip);
        } catch (java.util.zip.ZipException broken) {
            throw new IOException("Not a Keyset backup: " + zip, broken);
        }
        return new Contents(profiles, themes, interfaceFile);
    }

    /** Reads one entry, or returns null when it is larger than a Keyset file can reasonably be. */
    private static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = in.read(chunk)) > 0) {
            buffer.write(chunk, 0, read);
            if (buffer.size() > MAX_ENTRY_BYTES) return null;
        }
        return buffer.toByteArray();
    }
}
