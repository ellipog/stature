package dev.ellipog.stature.gametest;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;

import dev.ellipog.stature.api.ScaleState;
import dev.ellipog.stature.common.ScaleService;
import dev.ellipog.stature.common.StatureConfig;
import dev.ellipog.stature.common.StatureScale;
import dev.ellipog.stature.common.channel.ChannelService;
import dev.ellipog.stature.common.client.CameraTrauma;
import dev.ellipog.stature.common.client.RenderSampler;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Walks a real client through the scenes in TESTING.md, photographs each one, and measures what a
 * photograph cannot show.
 *
 * <p>The same shape as Tenet's tour: the walk is a script rather than code, so a new shot is an
 * edited text file and a rerun, not a rebuild. The script is the file named by {@code STATURE_TOUR},
 * or {@link #DEFAULT} when that is unset. One command per line; {@code #} starts a comment. Lines
 * after {@code dedicated} run on an in-process dedicated server the client joins over the network,
 * which is where spawn protection, a non-op player and real client prediction live.
 *
 * <pre>
 *   dedicated                 everything after this runs on a dedicated server
 *   hud on|off                the F1 state
 *   camera first|back|front   the F5 state
 *   hitbox on|off             the F3+B entity hitboxes (a real client draws them; this one does
 *                             not, so a row that needs the box reads it from dump)
 *   tp X Y Z [YAW PITCH]      teleport the player and wait for the chunks around it
 *   look YAW PITCH            turn the player
 *   lookat X Y Z              turn the player to face a block
 *   fly on|off                creative flight, so a camera can hang in the air
 *   me COMMAND                run COMMAND as the player, at the player (so @s works)
 *   cmd COMMAND               run COMMAND from the console; {me} is the player's name
 *   repeat N cmd|me ...       the same command N times
 *   key NAME                  press a key: F1, E, ESCAPE ... (InputConstants.KEY_*)
 *   use                       press the use key once
 *   button KEY                press the screen button with this translation key
 *   inventory | close         open the inventory, close every screen
 *   respawn                   wait for the death screen and press respawn
 *   relog                     save, leave and reopen the world (singleplayer only)
 *   effect V                  the Screen Effect slider, 0 to 1
 *   config KEY VALUE          write one key into config/stature.json and run /stature reload
 *   claim X1 Z1 X2 Z2 | claim off
 *                             a stand-in claim mod: Fabric's block-break event refuses this area
 *   op NAME                   put a name on the op list (vanilla spawn protection needs one)
 *   wait TICKS
 *   shot NAME                 screenshot to screenshots/NAME.png
 *   dump [TAG]                print the player's (or the tagged entity's) size, box and eye
 *   shadow TAG on|off         check whether the tagged entity's shadow is drawn from here
 *   eye NAME [loose]          check the player's eye is inside its box on both sides
 *   expect KEY=VALUE ...      check the player's state on both sides: scale, depth, eye, height,
 *                             part (a model path such as left_arm), frame (server side only),
 *                             micro (true|false), hands (vanilla|scaled, the first-person arms)
 *   check AXIS OP VALUE       check the client player's position, e.g. check z &gt; 10
 *   hold KEYS TICKS NAME      hold forward,sprint,sneak,jump, then eye-check and shoot NAME while held
 *   walk NAME TICKS [sprint] [maxshake=V] [minshake=V] [corrections=N]
 *                             walk forward, release, coast to a stop; logs speed, coast and shake
 *   drive TAG DIST NAME TICKS [maxshake=V] [minshake=V]
 *                             walk the tagged mob back and forth DIST blocks to the side and
 *                             sample the camera shake it causes. Both shake steps first wait for
 *                             the last step's shake to fade; maxshake=0 means none the camera draws
 *   ease NAME TICKS           sample the player's render blend at partial ticks 0, 0.5 and 1
 *   count NAME BLOCK X1 Y1 Z1 X2 Y2 Z2 [same=OTHER] [fewer=OTHER]
 *                             count blocks of one kind in a box, optionally against an earlier count
 *   mspt NAME TICKS           the server's own tick times over TICKS ticks
 *   perf NAME TICKS           the client's frame time over TICKS ticks
 * </pre>
 *
 * <p>A step that throws is logged and skipped, so one wrong coordinate costs one picture, not the
 * run. A check that fails is logged as {@code TOUR: CHECK FAIL} and the run fails at the end, after
 * every picture has been taken.
 */
public final class StatureTour implements FabricClientGameTest {

    private static final String DEFAULT = """
            # The consistent-settings world is superflat: grass at y=-61, feet at y=-60.
            hud off
            effect 1

            ## Baseline
            tp 0.5 -60 0.5 0 0
            wait 20
            shot 00_vanilla

            ## R2: a shaped model against its hitbox, front, side and above
            # This client does not draw F3+B, so the box to compare with is the dump line.
            cmd summon husk 0.5 -60 6.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["tour","r2"],Rotation:[180f,0f]}
            cmd stature size @e[tag=r2] 0.5 1.2 2.0
            hitbox on
            wait 10
            dump r2
            shot r2_husk_front
            tp 6.5 -60 6.5 90 0
            shot r2_husk_side
            fly on
            tp 0.5 -54 6.5 0 90
            wait 5
            shot r2_husk_above
            fly off
            cmd kill @e[tag=r2]
            tp 0.5 -60 0.5 0 0
            me stature size @s 0.5 1.2 2.0
            wait 10
            dump
            camera front
            shot r2_player_front
            camera back
            shot r2_player_back
            camera first

            ## R3: the paperdoll stays normal size but keeps its shape
            # Survival for the inventory: in creative, vanilla swaps it for the creative tabs,
            # which have no paperdoll on the first tab.
            cmd gamemode survival {me}
            wait 5
            inventory
            shot r3_paperdoll_shaped
            close
            me stature reset @s

            ## R4: the paperdoll at 16x
            me stature set @s 16
            wait 10
            inventory
            shot r4_paperdoll_16x
            close
            cmd gamemode creative {me}
            wait 5
            camera back
            shot r4_16x_back
            camera first
            me stature reset @s
            wait 10

            ## R5: a long right arm holding a sword
            hud on
            cmd item replace entity {me} weapon.mainhand with minecraft:diamond_sword
            me stature part @s arm.right 1 2 1
            wait 10
            expect part=right_arm hands=scaled
            shot r5_long_arm_first_person
            camera back
            shot r5_long_arm_back
            camera first

            ## R6: the same arm from a frame that keeps the first-person hands vanilla
            me stature frame apply @s stature_tour:vanilla_hands
            wait 10
            expect frame=stature_tour:vanilla_hands part=right_arm hands=vanilla
            dump
            shot r6_frame_vanilla_hands
            camera back
            shot r6_frame_back
            camera first
            me stature reset @s
            cmd item replace entity {me} weapon.mainhand with minecraft:air
            hud off

            ## R7: a pumpkin on a doubled head
            me stature part @s head 2 2 2
            cmd item replace entity {me} armor.head with minecraft:carved_pumpkin
            wait 10
            camera front
            shot r7_pumpkin_front
            camera back
            shot r7_pumpkin_back
            camera first
            cmd item replace entity {me} armor.head with minecraft:air
            me stature reset @s

            ## R8: an elytra on a doubled torso
            cmd item replace entity {me} armor.chest with minecraft:elytra
            me stature part @s torso 2 1 1
            wait 10
            camera back
            shot r8_elytra_back
            camera front
            shot r8_elytra_front
            camera first
            cmd item replace entity {me} armor.chest with minecraft:air
            me stature reset @s

            ## R1: an elastic ease blends between ticks rather than stepping
            camera back
            me stature set @s 4 40 elastic
            ease r1_elastic 45
            shot r1_after_ease
            camera first
            me stature reset @s
            wait 10

            ## R9: a named 8x husk, its name tag and its shadow
            # The HUD is on because F1 hides name tags too. Vanilla fades a shadow out 16 blocks
            # from the camera; Stature stretches that by the scale, so at 30 blocks the 8x husk
            # still has one and a 1x one would not.
            hud on
            cmd summon husk 0.5 -60 30.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,CustomName:"Bob",CustomNameVisible:1b,Tags:["tour","bob"],Rotation:[180f,0f]}
            cmd stature set @e[tag=bob] 8
            wait 20
            dump bob
            shadow bob on
            shot r9_bob_8x
            fly on
            tp 0.5 -40 4.5 0 35
            wait 5
            shot r9_bob_from_above
            fly off
            tp 0.5 -60 0.5 0 0
            cmd stature set @e[tag=bob] 1
            wait 10
            shadow bob off
            cmd stature set @e[tag=bob] 8
            wait 10
            hud off

            ## R10: a dangerous 100x model whose 16x box leaves the view first
            # From 30 blocks: the client gametest pins the render distance to 5 chunks, so a husk
            # much past 80 blocks is not sent to the client at all. Turned 75 degrees, or looking
            # straight up, the 16x box is out of the frustum while the 60-block-wide model is not.
            cmd stature set @e[tag=bob] 100 --dangerous
            wait 20
            dump bob
            look 0 -20
            shot r10_front
            look 0 -89
            shot r10_look_up
            look 75 -10
            shot r10_look_away
            look -75 -10
            shot r10_look_away_left
            cmd kill @e[tag=bob]

            ## R11: 0.0625x against a wall, 0.1 blocks away and then pressed against it
            tp -99.5 -60 -22.9 180 0
            wait 10
            cmd fill -103 -60 -24 -97 -56 -24 minecraft:stone
            me stature set @s 0.0625
            wait 20
            tp -99.5 -60 -22.9 180 0
            wait 5
            dump
            shot r11_wall_point_one
            walk r11_press 20
            shot r11_wall_pressed
            dump
            me stature reset @s
            wait 10

            ## R12: a sprint stops the same way at 1x and at 0.0625x
            tp -99.5 -60 0.5 0 0
            walk r12_1x 30 sprint
            me stature set @s 0.0625
            wait 20
            tp -99.5 -60 0.5 0 0
            walk r12_tiny 30 sprint
            me stature reset @s
            wait 10

            ## R14: a framed player swimming, crawling, sleeping in a straw bed and sitting on a cushion
            tp 100.5 -60 0.5 0 0
            me stature frame apply @s stature_tour:tall
            wait 20
            dump
            eye r14_standing
            cmd fill 98 -63 10 103 -61 20 minecraft:water
            tp 100.5 -63 11.5 0 0
            wait 10
            hold forward,sprint 30 r14_swim
            cmd fill 98 -59 30 103 -59 40 minecraft:stone
            tp 100.5 -60 35.5 0 0
            wait 20
            eye r14_crawl
            shot r14_crawl
            cmd setblock 100 -60 50 minecraft:straw_bed[facing=south,part=foot]
            cmd setblock 100 -60 51 minecraft:straw_bed[facing=south,part=head]
            tp 100.5 -60 48.5 0 0
            cmd time set midnight
            lookat 100 -60 50
            use
            wait 40
            eye r14_sleep loose
            shot r14_sleep
            button multiplayer.stopSleeping
            cmd time set noon
            wait 10
            cmd summon minecraft:cushion 100.5 -60 70.5
            tp 100.5 -60 68.5 0 0
            cmd ride {me} mount @e[type=minecraft:cushion,limit=1,sort=nearest]
            wait 10
            eye r14_cushion
            camera back
            shot r14_cushion
            camera first
            cmd ride {me} dismount
            me stature reset @s
            wait 10

            ## R17: a parts-only shape and a frame survive death, a dimension change and a relog
            tp 0.5 -60 0.5 0 0
            me stature part @s arm.left 1 1.5 1
            wait 5
            expect part=left_arm frame=none
            cmd kill {me}
            respawn
            expect part=left_arm frame=none
            me stature frame apply @s stature_tour:tall
            wait 10
            expect frame=stature_tour:tall height=2.7 eye=2.4
            cmd kill {me}
            respawn
            expect frame=stature_tour:tall height=2.7 eye=2.4
            cmd execute in minecraft:the_nether run tp {me} 0.5 100 0.5
            wait 20
            expect frame=stature_tour:tall height=2.7 eye=2.4
            cmd execute in minecraft:overworld run tp {me} 0.5 -60 0.5
            wait 20
            relog
            expect frame=stature_tour:tall height=2.7 eye=2.4
            me stature reset @s
            wait 10

            ## R15: a 16x player through a poplar wood
            tp 200.5 -60 0.5 0 0
            wait 20
            cmd fill 190 -60 20 210 -57 80 minecraft:yellow_poplar_leaves[persistent=true]
            me stature set @s 16
            wait 30
            tp 200.5 -60 0.5 0 0
            count r15_before minecraft:yellow_poplar_leaves 190 -60 20 210 -57 80
            walk r15_wood 40
            count r15_after minecraft:yellow_poplar_leaves 190 -60 20 210 -57 80 fewer=r15_before
            shot r15_after
            me stature reset @s
            wait 10

            ## M5-7 and R16, own steps: a 16x walker's camera wobbles only gently
            tp 0.5 -60 400.5 0 0
            me stature set @s 16
            wait 30
            walk m57_self_16x 60 minshake=0.01 maxshake=0.151
            config camera_shake_self_strength 0
            tp 0.5 -60 400.5 0 0
            walk m57_self_off 60 maxshake=0
            config camera_shake_self_strength 0.35
            me stature reset @s
            wait 10

            ## M5-1, M5-7 and R16, a nearby giant: capped near, nothing past 48 blocks
            tp 0.5 -60 400.5 0 0
            cmd forceload add 180 380 220 420
            cmd summon husk 10.5 -60 400.5 {PersistenceRequired:1b,Tags:["tour","giant"]}
            cmd stature set @e[tag=giant] 16
            wait 30
            drive giant 10 m51_16x_10 100 minshake=0.3 maxshake=0.601
            drive giant 40 m51_16x_40 100 minshake=0.001 maxshake=0.601
            drive giant 50 m51_16x_50 100 maxshake=0
            drive giant 200 m51_16x_200 100 maxshake=0
            cmd stature set @e[tag=giant] 4
            wait 20
            drive giant 10 m57_4x_10 100 minshake=0.3 maxshake=0.601
            cmd stature set @e[tag=giant] 16
            wait 20
            effect 0
            drive giant 10 m51_effect_0 100 maxshake=0
            effect 0.5
            drive giant 10 m51_effect_half 100
            effect 1
            config camera_shake_strength 0
            drive giant 10 m57_strength_0 100 maxshake=0
            config camera_shake_strength 1
            config camera_shake_self_strength 0
            drive giant 10 m57_self_0_nearby 100 minshake=0.3
            config camera_shake_self_strength 0.35
            config seismic_footsteps false
            drive giant 10 m57_seismic_off 100 maxshake=0
            config seismic_footsteps true
            cmd kill @e[tag=giant]
            cmd forceload remove all

            ## M5-2: twenty husks at 1x, then the same pen at 16x
            fly on
            tp 200.5 -30 140.5 0 25
            wait 20
            cmd fill 168 -60 168 232 -21 168 minecraft:barrier
            cmd fill 168 -60 232 232 -21 232 minecraft:barrier
            cmd fill 168 -60 168 168 -21 232 minecraft:barrier
            cmd fill 232 -60 168 232 -21 232 minecraft:barrier
            repeat 20 cmd summon husk 200.5 -60 200.5 {PersistenceRequired:1b,Tags:["tour","pen"]}
            wait 100
            mspt m52_1x 600
            perf m52_1x_client 200
            shot m52_pen_1x
            cmd stature set @e[tag=pen] 16
            wait 100
            mspt m52_16x 600
            perf m52_16x_client 200
            shot m52_pen_16x
            config trampling false
            mspt m52_16x_no_trample 600
            config trampling true
            # the baseline: the same box from vanilla's own scale attribute, with no Stature size
            cmd stature reset @e[tag=pen]
            wait 40
            cmd execute as @e[tag=pen] run attribute @s minecraft:scale base set 16
            wait 100
            mspt m52_vanilla_16x 600
            perf m52_vanilla_16x_client 200
            cmd kill @e[tag=pen]
            fly off

            dedicated
            cmd setworldspawn 0 -60 0
            cmd gamemode creative {me}
            cmd time set noon
            cmd weather clear

            ## R13: a frame-micro player through bars and bamboo and up a wall, with no rubber-banding
            cmd fill 38 -60 4 43 -58 4 minecraft:iron_bars
            cmd fill 38 -60 9 43 -58 9 minecraft:bamboo
            # six blocks deep, so a climber that tops out is still on the wall when the check runs
            cmd fill 38 -60 14 43 -54 19 minecraft:stone
            tp 40.5 -60 0.5 0 0
            cmd stature frame apply {me} stature_tour:micro
            wait 20
            dump
            expect micro=true
            shot r13_before_bars
            walk r13_porous 110 corrections=0
            check z > 10.2
            walk r13_climb 60 corrections=0
            check y > -58
            shot r13_after_climb
            cmd stature reset {me}
            wait 10

            ## M5-3: a non-op 16x player inside spawn protection and inside a claim, then outside both
            op tour_admin
            cmd gamemode survival {me}
            cmd fill -6 -60 -6 6 -58 6 minecraft:oak_leaves[persistent=true]
            tp 0.5 -60 -14.5 0 0
            cmd stature set {me} 16
            wait 30
            tp 0.5 -60 -14.5 0 0
            count m53_spawn_before minecraft:oak_leaves -6 -60 -6 6 -58 6
            walk m53_spawn 30
            count m53_spawn_after minecraft:oak_leaves -6 -60 -6 6 -58 6 same=m53_spawn_before
            claim 80 -40 120 40
            tp 100.5 -60 -14.5 0 0
            wait 10
            cmd fill 94 -60 -6 106 -58 6 minecraft:oak_leaves[persistent=true]
            count m53_claim_before minecraft:oak_leaves 94 -60 -6 106 -58 6
            walk m53_claim 30
            count m53_claim_after minecraft:oak_leaves 94 -60 -6 106 -58 6 same=m53_claim_before
            claim off
            tp -99.5 -60 85.5 0 0
            wait 10
            cmd fill -106 -60 94 -94 -58 106 minecraft:oak_leaves[persistent=true]
            count m53_open_before minecraft:oak_leaves -106 -60 94 -94 -58 106
            walk m53_open 30
            count m53_open_after minecraft:oak_leaves -106 -60 94 -94 -58 106 fewer=m53_open_before
            cmd stature reset {me}
            cmd gamemode creative {me}
            wait 20
            check connected
            """;

    /** The stand-in claim: Fabric's block-break event refuses breaks inside it. Null when off. */
    private static volatile AABB claim;

    private static boolean claimHooked;

    @Override
    public void runTest(ClientGameTestContext context) {
        hookClaim();
        context.getInput().resizeWindow(1920, 1080);
        List<String> script = script();
        int split = script.stream().map(String::strip).toList().indexOf("dedicated");
        List<String> singleplayer = split < 0 ? script : script.subList(0, split);
        List<String> dedicated = split < 0 ? List.of() : script.subList(split + 1, script.size());

        Run run = new Run(context);
        try {
            // Closed by hand, not by try-with-resources: relog swaps the world, and the one to
            // close at the end is whichever is open then, exactly once.
            run.singleplayer = context.worldBuilder().setUseConsistentSettings(true).create();
            try {
                run.attach(run.singleplayer.getServer(), run.singleplayer.getConnection());
                run.prepare();
                run.play(singleplayer);
            } finally {
                if (run.singleplayer != null) {
                    run.singleplayer.close();
                    run.singleplayer = null;
                }
            }
            if (!dedicated.isEmpty()) {
                Properties properties = new Properties();
                properties.setProperty("spawn-protection", "16");
                try (TestDedicatedServerContext server = context.worldBuilder().setUseConsistentSettings(true)
                        .createServer(properties);
                        TestDedicatedServerConnection connection = server.connect()) {
                    run.singleplayer = null;
                    run.attach(server, connection);
                    run.prepare();
                    run.play(dedicated);
                }
            }
        } finally {
            claim = null;
            resetConfig();
        }
        if (!run.failures.isEmpty()) {
            throw new AssertionError("the tour found " + run.failures.size() + " failed check(s):\n  "
                    + String.join("\n  ", run.failures));
        }
    }

    /** Registers the stand-in claim once. Off unless a script turns it on. */
    private static synchronized void hookClaim() {
        if (claimHooked) {
            return;
        }
        claimHooked = true;
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            AABB box = claim;
            return box == null || !box.contains(pos.getX() + 0.5, box.minY + 1.0, pos.getZ() + 0.5);
        });
    }

    private static List<String> script() {
        String path = System.getenv("STATURE_TOUR");
        if (path == null || path.isBlank()) {
            return DEFAULT.lines().toList();
        }
        try {
            return Files.readAllLines(Path.of(path));
        } catch (IOException failure) {
            throw new IllegalStateException("cannot read STATURE_TOUR " + path, failure);
        }
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("stature.json");
    }

    /** The tour edits the shared config; leave the defaults behind whatever happened. */
    private static void resetConfig() {
        try {
            Files.deleteIfExists(configFile());
        } catch (IOException ignored) {
            // The next run's doFirst deletes it too.
        }
    }

    /** One run of the script, across one or two worlds. */
    private static final class Run {

        private final ClientGameTestContext context;

        private final TestInput input;

        private final List<String> failures = new ArrayList<>();

        private final Map<String, Integer> counts = new HashMap<>();

        private TestSingleplayerContext singleplayer;

        private TestServerContext server;

        private TestServerConnection connection;

        private String me;

        private boolean hudHidden;

        Run(ClientGameTestContext context) {
            this.context = context;
            this.input = context.getInput();
        }

        void attach(TestServerContext server, TestServerConnection connection) {
            this.server = server;
            this.connection = connection;
        }

        void prepare() {
            connection.waitForChunksDownload();
            connection.waitForChunksRender();
            me = context.computeOnClient(client -> client.getUser().getName());
            server.runCommand("gamemode creative " + me);
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
            context.waitTicks(20);
        }

        void play(List<String> lines) {
            for (String raw : lines) {
                String line = raw.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                try {
                    step(line);
                } catch (Throwable failure) {
                    System.out.println("TOUR: step failed: " + line + " -> " + failure);
                    failures.add("step failed: " + line + " -> " + failure);
                }
            }
        }

        private void check(boolean ok, String what) {
            System.out.println("TOUR: CHECK " + (ok ? "ok   " : "FAIL ") + what);
            if (!ok) {
                failures.add(what);
            }
        }

        private void step(String line) {
            String[] word = line.split("\\s+", 2);
            String rest = word.length > 1 ? word[1] : "";
            String[] arg = rest.isEmpty() ? new String[0] : rest.split("\\s+");
            Map<String, String> option = options(arg);
            System.out.println("TOUR: " + line);
            switch (word[0].toLowerCase(Locale.ROOT)) {
                case "hud" -> hud(arg[0].equals("off"));
                case "camera" -> {
                    CameraType type = switch (arg[0]) {
                        case "back" -> CameraType.THIRD_PERSON_BACK;
                        case "front" -> CameraType.THIRD_PERSON_FRONT;
                        default -> CameraType.FIRST_PERSON;
                    };
                    context.runOnClient(client -> client.options.setCameraType(type));
                    context.waitTicks(2);
                }
                case "hitbox" -> {
                    DebugScreenEntryStatus status = arg[0].equals("on")
                            ? DebugScreenEntryStatus.ALWAYS_ON : DebugScreenEntryStatus.NEVER;
                    context.runOnClient(client -> client.debugEntries.setStatus(DebugScreenEntries.ENTITY_HITBOXES, status));
                    context.waitTicks(2);
                }
                case "tp" -> {
                    String rotation = arg.length >= 5 ? " " + arg[3] + " " + arg[4] : "";
                    server.runCommand("tp " + me + " " + arg[0] + " " + arg[1] + " " + arg[2] + rotation);
                    context.waitTicks(3);
                    connection.waitForChunksRender();
                    if (arg.length >= 5) {
                        input.lookAt(Float.parseFloat(arg[3]), Float.parseFloat(arg[4]));
                    }
                    context.waitTicks(2);
                }
                case "look" -> {
                    input.lookAt(Float.parseFloat(arg[0]), Float.parseFloat(arg[1]));
                    context.waitTicks(2);
                }
                case "lookat" -> {
                    input.lookAt(new BlockPos(Integer.parseInt(arg[0]), Integer.parseInt(arg[1]), Integer.parseInt(arg[2])));
                    context.waitTicks(2);
                }
                case "fly" -> {
                    boolean on = arg[0].equals("on");
                    context.runOnClient(client -> {
                        if (client.player != null) {
                            client.player.getAbilities().flying = on;
                            client.player.onUpdateAbilities();
                        }
                    });
                    context.waitTicks(2);
                }
                case "me" -> server.runCommand("execute as " + me + " at @s run " + rest);
                case "cmd" -> server.runCommand(rest.replace("{me}", me));
                case "repeat" -> {
                    String inner = rest.substring(rest.indexOf(' ') + 1);
                    for (int i = 0; i < Integer.parseInt(arg[0]); i++) {
                        step(inner);
                    }
                }
                case "key" -> input.pressKey(key(arg[0]));
                case "use" -> {
                    input.pressKey(options -> options.keyUse);
                    context.waitTicks(2);
                }
                case "button" -> System.out.println("TOUR: button " + rest + " pressed=" + context.tryClickScreenButton(rest));
                case "inventory" -> {
                    context.runOnClient(client -> {
                        if (client.player != null) {
                            client.setScreenAndShow(new InventoryScreen(client.player));
                        }
                    });
                    context.waitTicks(10);
                }
                case "close" -> {
                    context.setScreen(() -> null);
                    context.waitTicks(2);
                }
                case "respawn" -> {
                    context.waitForScreen(DeathScreen.class);
                    context.waitTicks(25);
                    context.clickScreenButton("deathScreen.respawn");
                    context.waitFor(client -> client.player != null && client.player.isAlive()
                            && client.gui.screen() == null);
                    connection.waitForChunksRender();
                    context.waitTicks(10);
                }
                case "relog" -> relog();
                case "effect" -> {
                    double value = Double.parseDouble(arg[0]);
                    context.runOnClient(client -> client.options.screenEffectScale().set(value));
                }
                case "config" -> config(arg[0], arg[1]);
                case "claim" -> {
                    claim = arg[0].equals("off") ? null : new AABB(
                            Double.parseDouble(arg[0]), -1000.0, Double.parseDouble(arg[1]),
                            Double.parseDouble(arg[2]), 1000.0, Double.parseDouble(arg[3]));
                }
                case "op" -> server.runOnServer(s -> s.getPlayerList().op(
                        new NameAndId(UUID.nameUUIDFromBytes(("tour:" + arg[0]).getBytes()), arg[0])));
                case "wait" -> context.waitTicks(Integer.parseInt(arg[0]));
                case "shot" -> {
                    context.waitTicks(2);
                    context.takeScreenshot(arg[0]);
                }
                case "dump" -> dump(arg.length > 0 ? arg[0] : null);
                case "shadow" -> shadow(arg[0], arg[1].equals("on"));
                case "eye" -> eye(arg[0], arg.length > 1 && arg[1].equals("loose"));
                case "expect" -> expect(option);
                case "check" -> checkPosition(arg);
                case "hold" -> hold(arg[0], Integer.parseInt(arg[1]), arg[2]);
                case "walk" -> walk(arg[0], Integer.parseInt(arg[1]), Arrays.asList(arg).contains("sprint"), option);
                case "drive" -> drive(arg[0], Double.parseDouble(arg[1]), arg[2], Integer.parseInt(arg[3]), option);
                case "ease" -> ease(arg[0], Integer.parseInt(arg[1]));
                case "count" -> count(arg, option);
                case "mspt" -> mspt(arg[0], Integer.parseInt(arg[1]));
                case "perf" -> perf(arg[0], Integer.parseInt(arg[1]));
                default -> throw new IllegalArgumentException("unknown command " + word[0]);
            }
        }

        private static Map<String, String> options(String[] arg) {
            Map<String, String> option = new HashMap<>();
            for (String a : arg) {
                int eq = a.indexOf('=');
                if (eq > 0 && !a.contains("{") && !a.contains("[")) {
                    option.put(a.substring(0, eq), a.substring(eq + 1));
                }
            }
            return option;
        }

        private void hud(boolean hidden) {
            if (hidden != hudHidden) {
                input.pressKey(InputConstants.KEY_F1);
                hudHidden = hidden;
                context.waitTicks(2);
            }
        }

        private void relog() {
            if (singleplayer == null) {
                throw new IllegalStateException("relog is a singleplayer step");
            }
            context.waitTicks(5);
            TestWorldSave save = singleplayer.getWorldSave();
            singleplayer.close();
            // Cleared before the reopen, so a failed open does not leave a closed world to close.
            singleplayer = null;
            singleplayer = save.open();
            attach(singleplayer.getServer(), singleplayer.getConnection());
            connection.waitForChunksDownload();
            connection.waitForChunksRender();
            context.waitTicks(20);
        }

        private void config(String key, String value) {
            Path file = configFile();
            try {
                JsonObject json = Files.exists(file)
                        ? JsonParser.parseString(Files.readString(file)).getAsJsonObject()
                        : new JsonObject();
                if (value.equals("true") || value.equals("false")) {
                    json.addProperty(key, Boolean.parseBoolean(value));
                } else {
                    json.addProperty(key, Double.parseDouble(value));
                }
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json));
            } catch (IOException failure) {
                throw new IllegalStateException("cannot write " + file, failure);
            }
            server.runCommand("stature reload");
            context.waitTicks(5);
            connection.waitForClientboundPackets();
        }

        /** The tagged entity on the server, or the server's copy of the player. */
        private LivingEntity serverTarget(MinecraftServer s, String tag) {
            if (tag == null) {
                return connection.getServerPlayer();
            }
            for (ServerLevel level : s.getAllLevels()) {
                for (Entity entity : level.getAllEntities()) {
                    if (entity instanceof LivingEntity living && entity.entityTags().contains(tag)) {
                        return living;
                    }
                }
            }
            throw new IllegalStateException("no entity tagged " + tag);
        }

        private static String describe(LivingEntity entity) {
            StatureScale duck = (StatureScale) entity;
            ScaleState state = ScaleService.stateOf(entity);
            AABB box = entity.getBoundingBox();
            return String.format(Locale.ROOT,
                    "scale=%.4f axes=%.3f/%.3f/%.3f frame=%s source=%s parts=%s pose=%s box=%.3fx%.3fx%.3f eye=%.3f micro=%s macro=%s hands_vanilla=%s",
                    state.scale(), state.axes().width(), state.axes().height(), state.axes().depth(),
                    duck.stature$frame(), duck.stature$frameSource(), duck.stature$partFactors(),
                    entity.getPose(), box.getXsize(), box.getYsize(), box.getZsize(), entity.getEyeHeight(),
                    StatureConfig.isMicro(entity), StatureConfig.isMacro(entity), duck.stature$firstPersonVanilla());
        }

        private void dump(String tag) {
            String[] serverSide = {""};
            int[] id = {-1};
            server.runOnServer(s -> {
                LivingEntity entity = serverTarget(s, tag);
                serverSide[0] = describe(entity);
                id[0] = entity.getId();
            });
            String clientSide = context.computeOnClient(client -> {
                if (client.level == null) {
                    return "no level";
                }
                Entity entity = tag == null ? client.player : client.level.getEntity(id[0]);
                if (!(entity instanceof LivingEntity living)) {
                    return "not on the client";
                }
                // The drawn model can differ from the box: a dangerous set holds the box at the
                // envelope and draws the requested size.
                return describe(living) + String.format(Locale.ROOT, " model=%.4f",
                        ChannelService.visualScale(living, living.getScale()));
            });
            System.out.println("TOUR: dump " + (tag == null ? me : tag) + " server: " + serverSide[0]);
            System.out.println("TOUR: dump " + (tag == null ? me : tag) + " client: " + clientSide);
        }

        /**
         * Whether the tagged entity's shadow is drawn from where the camera is now: the render
         * state the next frame would build, read for shadow pieces.
         */
        private void shadow(String tag, boolean expected) {
            int[] id = {-1};
            server.runOnServer(s -> id[0] = serverTarget(s, tag).getId());
            String[] seen = {"not on the client"};
            boolean drawn = context.computeOnClient(client -> {
                Entity entity = client.level == null ? null : client.level.getEntity(id[0]);
                if (entity == null) {
                    return false;
                }
                EntityRenderState state = client.getEntityRenderDispatcher().extractEntity(entity, 1.0F);
                seen[0] = String.format(Locale.ROOT, "radius %.2f, %d pieces, %.1f blocks away",
                        state.shadowRadius, state.shadowPieces.size(), Math.sqrt(state.distanceToCameraSq));
                return !state.shadowPieces.isEmpty();
            });
            check(drawn == expected, tag + ": shadow " + (expected ? "drawn" : "not drawn") + " (" + seen[0] + ")");
        }

        /** The eye inside the box: the camera is never drawn from outside the entity. */
        private void eye(String name, boolean loose) {
            String[] serverSide = {""};
            boolean[] serverOk = {false};
            server.runOnServer(s -> {
                Player player = connection.getServerPlayer();
                serverOk[0] = inside(player);
                serverSide[0] = player.getPose() + " eye " + fmt(player.getEyeHeight()) + " box " + fmt(player.getBoundingBox().getYsize());
            });
            String[] clientSide = {""};
            boolean clientOk = context.computeOnClient(client -> {
                clientSide[0] = client.player.getPose() + " eye " + fmt(client.player.getEyeHeight()) + " box "
                        + fmt(client.player.getBoundingBox().getYsize());
                return inside(client.player);
            });
            String what = name + ": eye inside the box (server " + serverSide[0] + "; client " + clientSide[0] + ")";
            if (loose) {
                System.out.println("TOUR: note " + what + " server=" + serverOk[0] + " client=" + clientOk);
            } else {
                check(serverOk[0] && clientOk, what);
            }
        }

        private static boolean inside(Entity entity) {
            AABB box = entity.getBoundingBox().inflate(1.0E-4);
            return box.contains(entity.getEyePosition());
        }

        private void expect(Map<String, String> want) {
            String[] serverSide = {""};
            server.runOnServer(s -> serverSide[0] = expectFailures(connection.getServerPlayer(), want, true));
            String clientSide = context.computeOnClient(client -> expectFailures(client.player, want, false));
            check(serverSide[0].isEmpty() && clientSide.isEmpty(),
                    "expect " + want + (serverSide[0].isEmpty() ? "" : "; server " + serverSide[0])
                            + (clientSide.isEmpty() ? "" : "; client " + clientSide));
        }

        /**
         * What differs from the expectation on one side. The frame id never leaves the server: the
         * client gets the box, the eye and the parts the frame made, so the id is checked there only.
         */
        private static String expectFailures(LivingEntity entity, Map<String, String> want, boolean serverSide) {
            StatureScale duck = (StatureScale) entity;
            ScaleState state = ScaleService.stateOf(entity);
            List<String> wrong = new ArrayList<>();
            for (Map.Entry<String, String> entry : want.entrySet()) {
                String value = entry.getValue();
                if (entry.getKey().equals("frame") && !serverSide) {
                    continue;
                }
                boolean ok = switch (entry.getKey()) {
                    case "scale" -> Math.abs(state.scale() - Float.parseFloat(value)) < 1.0E-3F;
                    case "depth" -> Math.abs(state.axes().depth() - Float.parseFloat(value)) < 1.0E-3F;
                    case "frame" -> value.equals("none")
                            ? duck.stature$frame() == null
                            : Identifier.parse(value).equals(duck.stature$frame());
                    case "part" -> duck.stature$partFactors().containsKey(value);
                    case "micro" -> StatureConfig.isMicro(entity) == Boolean.parseBoolean(value);
                    case "eye" -> Math.abs(entity.getEyeHeight() - Float.parseFloat(value)) < 1.0E-3F;
                    case "height" -> Math.abs(entity.getBbHeight() - Float.parseFloat(value)) < 1.0E-3F;
                    case "hands" -> duck.stature$firstPersonVanilla() == value.equals("vanilla");
                    default -> throw new IllegalArgumentException("cannot expect " + entry.getKey());
                };
                if (!ok) {
                    wrong.add(entry.getKey() + " was " + switch (entry.getKey()) {
                        case "scale" -> state.scale();
                        case "depth" -> state.axes().depth();
                        case "frame" -> duck.stature$frame();
                        case "part" -> duck.stature$partFactors().keySet();
                        case "eye" -> entity.getEyeHeight();
                        case "height" -> entity.getBbHeight();
                        case "hands" -> duck.stature$firstPersonVanilla() ? "vanilla" : "scaled";
                        default -> StatureConfig.isMicro(entity);
                    });
                }
            }
            return String.join(", ", wrong);
        }

        private void checkPosition(String[] arg) {
            if (arg[0].equals("connected")) {
                check(context.computeOnClient(client -> client.player != null && client.getConnection() != null),
                        "the client is still connected");
                return;
            }
            double value = Double.parseDouble(arg[2]);
            double at = context.computeOnClient(client -> switch (arg[0]) {
                case "x" -> client.player.getX();
                case "y" -> client.player.getY();
                default -> client.player.getZ();
            });
            boolean ok = arg[1].equals(">") ? at > value : at < value;
            check(ok, "position " + arg[0] + " " + fmt(at) + " " + arg[1] + " " + arg[2]);
        }

        private void hold(String keys, int ticks, String name) {
            List<KeyMapping> held = new ArrayList<>();
            for (String key : keys.split(",")) {
                held.add(context.computeOnClient(client -> mapping(client.options, key)));
            }
            held.forEach(input::holdKey);
            context.waitTicks(ticks);
            eye(name, false);
            context.waitTicks(2);
            context.takeScreenshot(name);
            held.forEach(input::releaseKey);
            context.waitTicks(5);
        }

        private static KeyMapping mapping(Options options, String key) {
            return switch (key) {
                case "forward" -> options.keyUp;
                case "sprint" -> options.keySprint;
                case "sneak" -> options.keyShift;
                case "jump" -> options.keyJump;
                default -> throw new IllegalArgumentException("no key " + key);
            };
        }

        /**
         * Walks forward, then lets go and coasts.
         *
         * <p>Logs the speed at release, how many ticks the coast took to fall below 1% of it, and
         * the coast distance in blocks and in body heights. Friction is multiplicative per tick, so
         * vanilla stops in the same number of ticks at every size: a tiny player that coasts for
         * longer is sliding. A step backwards larger than 0.05 blocks while walking forward is
         * counted as a server correction.
         */
        private void walk(String name, int ticks, boolean sprint, Map<String, String> option) {
            float scale = context.computeOnClient(client -> ScaleService.stateOf(client.player).scale());
            if (option.containsKey("maxshake") || option.containsKey("minshake")) {
                settleShake();
            }
            input.holdKey(options -> options.keyUp);
            if (sprint) {
                input.holdKey(options -> options.keySprint);
            }
            Shake shake = new Shake();
            Ticks serverTicks = new Ticks();
            int corrections = 0;
            Vec3 before = clientPosition();
            Vec3 facing = context.computeOnClient(client -> Vec3.directionFromRotation(0.0F, client.player.getYRot()));
            Vec3 last = before;
            for (int i = 0; i < ticks; i++) {
                context.waitTick();
                shake.sample();
                serverTicks.sample();
                Vec3 now = clientPosition();
                if (now.subtract(last).dot(facing) < -0.05) {
                    corrections++;
                }
                last = now;
            }
            Vec3 previous = clientPosition();
            context.waitTick();
            Vec3 current = clientPosition();
            double releaseSpeed = horizontal(current.subtract(previous));
            input.releaseKey(options -> options.keyUp);
            if (sprint) {
                input.releaseKey(options -> options.keySprint);
            }
            Vec3 released = current;
            int coast = 0;
            for (; coast < 100; coast++) {
                previous = current;
                context.waitTick();
                shake.sample();
                current = clientPosition();
                if (horizontal(current.subtract(previous)) <= Math.max(releaseSpeed * 0.01, 1.0E-6)) {
                    break;
                }
            }
            double coastDistance = horizontal(current.subtract(released));
            // A micro walker pressed against a wall climbs it, so a walk that ends at a wall ends in
            // the air. Positions are compared once the player has landed: mid-fall the client is a
            // tick of falling ahead of the server, which is latency, not disagreement.
            Vec3 airborne = clientPosition();
            Vec3 airborneServer = server.computeOnServer(s -> connection.getServerPlayer().position());
            int fall = 0;
            for (; fall < 100 && !context.computeOnClient(client -> client.player.onGround()); fall++) {
                context.waitTick();
            }
            if (fall > 0) {
                System.out.printf(Locale.ROOT,
                        "TOUR: walk %s ended in the air: client=%.4f/%.4f/%.4f server=%.4f/%.4f/%.4f, landed after %d ticks%n",
                        name, airborne.x, airborne.y, airborne.z, airborneServer.x, airborneServer.y, airborneServer.z, fall);
            }
            connection.waitForServerboundPackets();
            context.waitTicks(2);
            Vec3 clientNow = clientPosition();
            Vec3 serverNow = server.computeOnServer(s -> connection.getServerPlayer().position());
            System.out.printf(Locale.ROOT,
                    "TOUR: walk %s scale=%.4f moved=%.3f release_speed=%.4f coast_ticks=%d coast=%.4f coast_per_height=%.3f corrections=%d client_server_gap=%.4f shake_max=%.3f shake_mean=%.3f server_tick_max=%.2fms%n",
                    name, scale, horizontal(released.subtract(before)), releaseSpeed, coast, coastDistance,
                    coastDistance / (1.8 * scale), corrections, clientNow.distanceTo(serverNow), shake.max, shake.mean(),
                    serverTicks.maxMillis());
            System.out.printf(Locale.ROOT, "TOUR: walk %s client=%.4f/%.4f/%.4f server=%.4f/%.4f/%.4f%n", name,
                    clientNow.x, clientNow.y, clientNow.z, serverNow.x, serverNow.y, serverNow.z);
            shake.check(this, name, option);
            if (option.containsKey("corrections")) {
                check(corrections <= Integer.parseInt(option.get("corrections")),
                        name + ": " + corrections + " server corrections");
                check(clientNow.distanceTo(serverNow) < 0.1,
                        name + ": client and server agree within 0.1 blocks (" + fmt(clientNow.distanceTo(serverNow)) + ")");
            }
        }

        /**
         * Waits, up to ten seconds, for the previous step's shake to decay out of sight, so a shake
         * measurement counts only what happens during it.
         */
        private void settleShake() {
            for (int i = 0; i < 200; i++) {
                if (context.computeOnClient(client -> CameraTrauma.sample()) < 1.0E-3F) {
                    return;
                }
                context.waitTick();
            }
        }

        /**
         * Walks a tagged mob back and forth DIST blocks to the side of the player and samples the
         * camera shake its steps cause, the single-client stand-in for a second player.
         */
        private void drive(String tag, double distance, String name, int ticks, Map<String, String> option) {
            Vec3 player = server.computeOnServer(s -> connection.getServerPlayer().position());
            Vec3 a = player.add(distance, 0.0, -10.0);
            Vec3 b = player.add(distance, 0.0, 10.0);
            server.runOnServer(s -> {
                LivingEntity mob = serverTarget(s, tag);
                mob.teleportTo(a.x, a.y, a.z);
                mob.setDeltaMovement(Vec3.ZERO);
            });
            context.waitTicks(10);
            settleShake();
            Shake shake = new Shake();
            double[] range = {Double.MAX_VALUE, 0.0};
            Vec3[] target = {b};
            for (int i = 0; i < ticks; i++) {
                server.runOnServer(s -> {
                    LivingEntity living = serverTarget(s, tag);
                    if (!(living instanceof Mob mob)) {
                        return;
                    }
                    Vec3 at = mob.position();
                    if (horizontal(at.subtract(target[0])) < 3.0) {
                        target[0] = target[0] == b ? a : b;
                    }
                    if (!mob.getNavigation().moveTo(target[0].x, target[0].y, target[0].z, 1.0)) {
                        mob.getMoveControl().setWantedPosition(target[0].x, target[0].y, target[0].z, 1.0);
                    }
                    double d = horizontal(at.subtract(player));
                    range[0] = Math.min(range[0], d);
                    range[1] = Math.max(range[1], d);
                });
                context.waitTick();
                shake.sample();
            }
            System.out.printf(Locale.ROOT, "TOUR: drive %s distance=%.1f..%.1f shake_max=%.3f shake_mean=%.3f%n",
                    name, range[0], range[1], shake.max, shake.mean());
            shake.check(this, name, option);
        }

        /**
         * Samples the render blend during an ease. A blend at partial 0.5 that sits strictly between
         * 0 and 1 on every moving tick is a picture that glides rather than steps at 20 Hz.
         */
        private void ease(String name, int ticks) {
            int moving = 0;
            int between = 0;
            List<String> samples = new ArrayList<>();
            for (int i = 0; i < ticks; i++) {
                context.waitTick();
                float[] s = context.computeOnClient(client -> {
                    RenderSampler sampler = ((StatureScale) client.player).stature$renderSampler();
                    return new float[] {sampler.scale(0.0F), sampler.scale(0.5F), sampler.scale(1.0F)};
                });
                if (Math.abs(s[2] - s[0]) > 1.0E-4F) {
                    moving++;
                    float lo = Math.min(s[0], s[2]);
                    float hi = Math.max(s[0], s[2]);
                    if (s[1] > lo && s[1] < hi) {
                        between++;
                    }
                }
                if (i % 5 == 0) {
                    samples.add(String.format(Locale.ROOT, "%.3f/%.3f/%.3f", s[0], s[1], s[2]));
                }
                if (i == ticks / 3) {
                    context.takeScreenshot(name + "_mid");
                }
            }
            System.out.println("TOUR: ease " + name + " moving_ticks=" + moving + " blended=" + between
                    + " samples(p0/p0.5/p1 every 5 ticks)=" + samples);
            check(moving > 10 && between == moving, name + ": every moving tick blends between its samples ("
                    + between + "/" + moving + ")");
        }

        private void count(String[] arg, Map<String, String> option) {
            String name = arg[0];
            Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(arg[1]));
            int[] c = Arrays.stream(arg, 2, 8).mapToInt(Integer::parseInt).toArray();
            int found = server.computeOnServer(s -> {
                ServerLevel level = connection.getServerLevel();
                int n = 0;
                for (BlockPos pos : BlockPos.betweenClosed(c[0], c[1], c[2], c[3], c[4], c[5])) {
                    if (level.getBlockState(pos).is(block)) {
                        n++;
                    }
                }
                return n;
            });
            counts.put(name, found);
            System.out.println("TOUR: count " + name + " " + arg[1] + " = " + found);
            if (option.containsKey("same")) {
                int earlier = counts.getOrDefault(option.get("same"), -1);
                check(found == earlier, name + ": " + found + " left of " + earlier + " (nothing may break)");
            }
            if (option.containsKey("fewer")) {
                int earlier = counts.getOrDefault(option.get("fewer"), -1);
                check(found < earlier, name + ": " + found + " left of " + earlier + " (" + (earlier - found) + " broke)");
            }
        }

        /** The server's own measurement of each tick, read straight from its ring buffer. */
        private void mspt(String name, int ticks) {
            Ticks serverTicks = new Ticks();
            for (int i = 0; i < ticks; i++) {
                context.waitTick();
                serverTicks.sample();
            }
            long[] sorted = serverTicks.sorted();
            System.out.printf(Locale.ROOT, "TOUR: mspt %s ticks=%d mean=%.3fms median=%.3fms p90=%.3fms max=%.3fms%n",
                    name, sorted.length, Arrays.stream(sorted).average().orElse(0) / 1.0E6,
                    sorted[sorted.length / 2] / 1.0E6, sorted[sorted.length * 9 / 10] / 1.0E6,
                    sorted[sorted.length - 1] / 1.0E6);
        }

        /** One frame time a tick, sorted, and the four numbers a comparison needs. */
        private void perf(String name, int ticks) {
            long[] frames = new long[ticks];
            for (int i = 0; i < ticks; i++) {
                context.waitTick();
                frames[i] = context.computeOnClient(Minecraft::getFrameTimeNs);
            }
            Arrays.sort(frames);
            double mean = Arrays.stream(frames).average().orElse(0) / 1000.0;
            System.out.printf(Locale.ROOT, "TOUR: perf %s frames=%d median=%.0fus p10=%.0fus p90=%.0fus mean=%.0fus%n",
                    name, ticks, frames[ticks / 2] / 1000.0, frames[ticks / 10] / 1000.0,
                    frames[ticks * 9 / 10] / 1000.0, mean);
        }

        private Vec3 clientPosition() {
            return context.computeOnClient(client -> client.player.position());
        }

        /** Camera trauma sampled once a tick on the render thread. */
        private final class Shake {

            private float max;

            private double sum;

            private int samples;

            void sample() {
                float trauma = context.computeOnClient(client -> CameraTrauma.sample());
                max = Math.max(max, trauma);
                sum += trauma;
                samples++;
            }

            double mean() {
                return samples == 0 ? 0.0 : sum / samples;
            }

            void check(Run run, String name, Map<String, String> option) {
                if (option.containsKey("maxshake")) {
                    float limit = Float.parseFloat(option.get("maxshake"));
                    if (limit == 0.0F) {
                        // "No shake" means none the camera draws: trauma decays exponentially and
                        // never lands on exactly zero, and the renderer skips anything this small.
                        run.check(max < CameraTrauma.VISIBLE_TRAUMA,
                                name + ": shake " + fmt(max) + " below the drawn " + CameraTrauma.VISIBLE_TRAUMA);
                    } else {
                        run.check(max <= limit, name + ": shake " + fmt(max) + " <= " + limit);
                    }
                }
                if (option.containsKey("minshake")) {
                    float floor = Float.parseFloat(option.get("minshake"));
                    run.check(max >= floor, name + ": shake " + fmt(max) + " >= " + floor);
                }
            }
        }

        /** Server tick times, one per client tick, read from the server's own ring buffer. */
        private final class Ticks {

            private final List<Long> nanos = new ArrayList<>();

            void sample() {
                nanos.add(server.computeOnServer(s -> s.getTickTimesNanos()[s.getTickCount() % 100]));
            }

            long[] sorted() {
                return nanos.stream().mapToLong(Long::longValue).sorted().toArray();
            }

            double maxMillis() {
                return nanos.stream().mapToLong(Long::longValue).max().orElse(0) / 1.0E6;
            }
        }
    }

    private static double horizontal(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static int key(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        try {
            Field field = InputConstants.class.getField("KEY_" + upper);
            return field.getInt(null);
        } catch (ReflectiveOperationException missing) {
            throw new IllegalArgumentException("no key " + name, missing);
        }
    }
}
