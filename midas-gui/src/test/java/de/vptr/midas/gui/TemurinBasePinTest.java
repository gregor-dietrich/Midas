package de.vptr.midas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Guards that this module's Dockerfiles pin the same Temurin 25 version, each by digest. lint-pins only requires every
 * image reference to carry a digest, so one Dockerfile's base could move without the other.
 * {@code scripts/check_base_images.py} compares the versions across both modules.
 */
class TemurinBasePinTest {

    private static final Path ALPINE = Path.of("src/main/docker/Dockerfile.jvm-alpine");

    private static final Path UBUNTU = Path.of("src/main/docker/Dockerfile.jvm-ubuntu");

    private static final Pattern FROM_LINE = Pattern.compile("(?i)^\\h*FROM(?:\\h.*)?$");

    private static final Pattern TEMURIN_PIN = Pattern.compile(
            "(?i:FROM)\\h+eclipse-temurin:(25(?:\\.\\d+)*_\\d+)-jre-[a-z]+(?:-\\d+\\.\\d+)?@sha256:[a-f0-9]{64}");

    @Test
    void testTemurinBasePinsMatch() throws IOException {
        assertEquals(version(ALPINE), version(UBUNTU), "Both Dockerfiles must use the same Temurin version");
    }

    private static String version(final Path dockerfile) throws IOException {
        final var instructions = Files.readAllLines(dockerfile).stream()
                .filter(line -> FROM_LINE.matcher(line).matches()).map(String::strip).toList();
        assertEquals(1, instructions.size(), dockerfile + " must have exactly one FROM instruction");
        final var pin = TEMURIN_PIN.matcher(instructions.get(0));
        assertTrue(pin.matches(),
                dockerfile + " FROM must be exactly eclipse-temurin:<Java 25 version>_<build>-jre-<distro>[-<release>]"
                        + "@sha256:<64 hex digits>");
        return pin.group(1);
    }
}
