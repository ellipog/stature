package dev.ellipog.stature.fabric;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.ellipog.armature.api.net.NetworkBackend;
import dev.ellipog.stature.api.Stature;
import dev.ellipog.stature.common.gametest.StatureGameTests;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.gametest.framework.GameTestHelper;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Fabric entry shape, pinned without launching anything.
 *
 * <p>Every fault this guards is silent at build time: the loader never calls an entry point that
 * does not implement its initialiser, a {@code fabric.mod.json} that names a class that is not there
 * fails on a player's machine, and the gametest metadata carries literal versions (Loom does not
 * expand its resources) that nothing else holds to {@code gradle.properties}. None of it needs
 * registries or a world.
 */
@DisplayName("the Fabric entry wiring")
class StatureFabricWiringTest {

    @Test
    @DisplayName("the entry points implement the loader's initialisers")
    void entriesImplementInitialisers() {
        assertTrue(ModInitializer.class.isAssignableFrom(StatureFabric.class),
                "the common initialiser is what the loader constructs");
        assertTrue(ClientModInitializer.class.isAssignableFrom(StatureFabricClient.class),
                "and the client one is what it constructs on a client");
    }

    @Test
    @DisplayName("the network backend honours Armature's seam")
    void backendHonoursSeam() {
        assertTrue(NetworkBackend.class.isAssignableFrom(FabricNetworkBackend.class),
                "ArmatureNetwork.install takes a NetworkBackend");
    }

    @Test
    @DisplayName("the shipped fabric.mod.json is expanded, and every class it names is there")
    void modJsonMatchesTheBuild() throws Exception {
        JsonObject mod = modJson(Stature.MOD_ID);
        Properties build = gradleProperties();
        assertFalse(mod.toString().contains("${"), "an unexpanded placeholder reaches the player verbatim: " + mod);
        assertEquals(build.getProperty("version"), mod.get("version").getAsString(), "the mod's own version");

        JsonObject depends = mod.getAsJsonObject("depends");
        assertEquals(">=" + build.getProperty("armature_version"), depends.get("armature").getAsString(),
                "the Armature range is the version Stature compiles against, or newer");
        assertEquals(build.getProperty("minecraft_version_range_fabric"), depends.get("minecraft").getAsString(),
                "the Minecraft range is the same one NeoForge declares");

        JsonObject entrypoints = mod.getAsJsonObject("entrypoints");
        assertImplements(entrypoints.getAsJsonArray("main").get(0).getAsString(), ModInitializer.class);
        assertImplements(entrypoints.getAsJsonArray("client").get(0).getAsString(), ClientModInitializer.class);

        String mixins = mod.getAsJsonArray("mixins").get(0).getAsString();
        assertNotNull(getClass().getClassLoader().getResource(mixins), "the mixin config it names ships");
        assertNotNull(getClass().getClassLoader().getResource(mod.get("icon").getAsString()),
                "and so does the icon");
    }

    @Test
    @DisplayName("the gametest metadata's literal versions match gradle.properties")
    void gametestMetadataIsCurrent() throws Exception {
        JsonObject mod = modJson("stature-gametest");
        Properties build = gradleProperties();
        JsonObject depends = mod.getAsJsonObject("depends");
        assertEquals(">=" + build.getProperty("fabric_loader_min_version"), depends.get("fabricloader").getAsString(),
                "bump the literal in fabric/src/gametest/resources/fabric.mod.json with gradle.properties");
        assertEquals(build.getProperty("minecraft_version"), depends.get("minecraft").getAsString(),
                "bump the literal in fabric/src/gametest/resources/fabric.mod.json with gradle.properties");
        for (String key : List.of("fabric-gametest", "fabric-client-gametest")) {
            for (var entry : mod.getAsJsonObject("entrypoints").getAsJsonArray(key)) {
                assertNotNull(Class.forName(entry.getAsString(), false, getClass().getClassLoader()),
                        key + " names a class that exists");
            }
        }
    }

    @Test
    @DisplayName("every shared gametest body is registered on Fabric, and nothing else is")
    void everySharedBodyIsRegistered() throws Exception {
        TreeSet<String> shared = new TreeSet<>();
        for (Method method : StatureGameTests.class.getDeclaredMethods()) {
            if (isBody(method)) {
                shared.add(method.getName());
            }
        }
        Class<?> fabric = Class.forName("dev.ellipog.stature.gametest.StatureFabricGameTests");
        TreeSet<String> registered = new TreeSet<>();
        for (Method method : fabric.getDeclaredMethods()) {
            if (method.isAnnotationPresent(net.fabricmc.fabric.api.gametest.v1.GameTest.class)) {
                registered.add(method.getName());
            }
        }
        assertEquals(shared, registered,
                "StatureFabricGameTests and StatureGameTests disagree; a body missing here passes on NeoForge and never runs on Fabric");
    }

    private static boolean isBody(Method method) {
        return Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers())
                && Arrays.equals(method.getParameterTypes(), new Class<?>[] {GameTestHelper.class});
    }

    private void assertImplements(String className, Class<?> initialiser) throws ClassNotFoundException {
        Class<?> type = Class.forName(className, false, getClass().getClassLoader());
        assertTrue(initialiser.isAssignableFrom(type), className + " implements " + initialiser.getSimpleName());
    }

    /** The fabric.mod.json declaring this id: every Fabric API module carries its own on the classpath. */
    private JsonObject modJson(String id) throws IOException {
        List<String> seen = new ArrayList<>();
        for (URL url : Collections.list(getClass().getClassLoader().getResources("fabric.mod.json"))) {
            try (InputStream in = url.openStream()) {
                JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                if (json.has("id") && id.equals(json.get("id").getAsString())) {
                    return json;
                }
                seen.add(url.toString());
            }
        }
        throw new AssertionError("no fabric.mod.json declares id " + id + "; saw " + seen.size() + " others");
    }

    /** The root gradle.properties, found by walking up from the module the test runs in. */
    private static Properties gradleProperties() throws IOException {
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
