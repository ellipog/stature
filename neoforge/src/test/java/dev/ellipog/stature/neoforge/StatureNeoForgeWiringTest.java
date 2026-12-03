package dev.ellipog.stature.neoforge;

import dev.ellipog.armature.api.net.NetworkBackend;
import dev.ellipog.stature.api.Stature;
import dev.ellipog.stature.common.gametest.StatureGameTests;

import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.common.Mod;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The NeoForge entry shape, pinned without launching anything.
 *
 * <p>Every fault this guards is silent at build time and visible only in a running game: a missing
 * or misnamed {@code @Mod} is a mod that never constructs, a {@code neoforge.mods.toml} that still
 * carries a {@code ${...}} placeholder or names the wrong Armature range is a refusal on a player's
 * machine, and a shared gametest body that this loader forgot to register is a test that passes on
 * Fabric and is never run here. None of them needs registries or a world.
 */
@DisplayName("the NeoForge entry wiring")
class StatureNeoForgeWiringTest {

    @Test
    @DisplayName("the entry point carries this mod's marker")
    void entryCarriesMarker() {
        Mod mod = StatureNeoForge.class.getAnnotation(Mod.class);
        assertNotNull(mod, "without the marker the loader never constructs the entry");
        assertEquals(Stature.MOD_ID, mod.value(), "for this mod, not another");
    }

    @Test
    @DisplayName("the network backend honours Armature's seam")
    void backendHonoursSeam() {
        assertTrue(NetworkBackend.class.isAssignableFrom(NeoForgeNetworkBackend.class),
                "ArmatureNetwork.install takes a NetworkBackend");
    }

    @Test
    @DisplayName("the shipped mods.toml is expanded and names the versions gradle.properties pins")
    void modsTomlMatchesTheBuild() throws IOException {
        String toml = staturesModsToml();
        Properties build = gradleProperties();
        assertFalse(toml.contains("${"), "an unexpanded placeholder reaches the player verbatim:\n" + toml);
        assertEquals(build.getProperty("version"), field(toml, "version"), "the mod's own version");
        assertEquals("[" + build.getProperty("armature_version") + ",)", dependencyRange(toml, "armature"),
                "the Armature range is the version Stature compiles against, or newer");
        assertEquals(build.getProperty("minecraft_version_range"), dependencyRange(toml, "minecraft"),
                "the Minecraft range");
        assertTrue(toml.contains("config = \"stature.mixins.json\""), "the mixin config is declared");
        assertNotNull(getClass().getClassLoader().getResource("stature.mixins.json"),
                "and the file it names ships");
        assertNotNull(getClass().getClassLoader().getResource("assets/stature/icon.png"),
                "the icon the metadata names ships");
    }

    @Test
    @DisplayName("every shared gametest body is registered here, and nothing else is")
    void everySharedBodyIsRegistered() {
        TreeSet<String> shared = new TreeSet<>();
        for (Method method : StatureGameTests.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers())
                    && Arrays.equals(method.getParameterTypes(), new Class<?>[] {GameTestHelper.class})) {
                shared.add(snake(method.getName()));
            }
        }
        List<String> registered = NeoForgeStatureGameTests.names();
        assertEquals(registered.size(), new TreeSet<>(registered).size(), "a name registered twice: " + registered);
        assertEquals(shared, new TreeSet<>(registered),
                "the NeoForge list and StatureGameTests disagree; a body missing here passes on Fabric and never runs on NeoForge");
    }

    private static String snake(String camel) {
        return camel.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(java.util.Locale.ROOT);
    }

    /** Stature's own mods.toml: NeoForge's jars carry theirs on the same classpath. */
    private String staturesModsToml() throws IOException {
        List<String> seen = new ArrayList<>();
        for (URL url : Collections.list(getClass().getClassLoader().getResources("META-INF/neoforge.mods.toml"))) {
            try (InputStream in = url.openStream()) {
                String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                if (text.contains("modId = \"" + Stature.MOD_ID + "\"")) {
                    return text;
                }
                seen.add(url.toString());
            }
        }
        throw new AssertionError("no neoforge.mods.toml declares modId stature; saw " + seen);
    }

    private static String field(String toml, String key) {
        Matcher matcher = Pattern.compile("(?m)^" + key + "\\s*=\\s*\"([^\"]*)\"").matcher(toml);
        assertTrue(matcher.find(), "no " + key + " line");
        return matcher.group(1);
    }

    /** The versionRange of the dependency block naming this mod id. */
    private static String dependencyRange(String toml, String modId) {
        Matcher matcher = Pattern.compile(
                "modId\\s*=\\s*\"" + Pattern.quote(modId) + "\"[^\\[]*?versionRange\\s*=\\s*\"([^\"]*)\"",
                Pattern.DOTALL).matcher(toml);
        assertTrue(matcher.find(), "no dependency on " + modId);
        return matcher.group(1);
    }

    /** The root gradle.properties, found by walking up from the module the test runs in. */
    static Properties gradleProperties() throws IOException {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            Path file = dir.resolve("gradle.properties");
            if (Files.isRegularFile(file) && Files.readString(file).contains("mod_id=stature")) {
                Properties properties = new Properties();
                try (var reader = Files.newBufferedReader(file)) {
                    properties.load(reader);
                }
                return properties;
            }
            dir = dir.getParent();
        }
        throw new AssertionError("no Stature gradle.properties above " + Path.of("").toAbsolutePath());
    }
}
