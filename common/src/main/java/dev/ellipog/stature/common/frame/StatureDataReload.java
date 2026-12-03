package dev.ellipog.stature.common.frame;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import dev.ellipog.stature.api.Stature;
import dev.ellipog.stature.common.StatureConfig;
import dev.ellipog.stature.common.parts.RigRegistry;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Answers vanilla {@code /reload} with the same refresh {@code /stature reload} does.
 *
 * <p>Frames are datapack JSON, so a pack edit followed by {@code /reload} must move
 * automatically assigned entities without anyone re-running the Stature command. The work
 * splits in three, each where vanilla's own reload does the same kind of work:
 *
 * <ul>
 *   <li>Frames and rigs are read and checked on the background executor, touching nothing live.
 *   <li>They become live after the barrier, on the game thread, so a reload that fails in some
 *       other listener leaves the old frames in place with the rest of the old data.
 *   <li>Entities are re-evaluated by {@link #afterReload}, which each loader calls once the
 *       reload has finished. That is after vanilla binds the new tags: a frame declared for an
 *       entity tag must match against the tags the same {@code /reload} just loaded, and those
 *       are bound only after every listener, this one included, has completed.
 * </ul>
 *
 * <p>Both loaders register this one listener: Fabric through the resource-loader entrypoint,
 * NeoForge through {@code AddServerReloadListenersEvent} on the game bus. At startup it runs
 * before any level exists, so it only installs; the entrypoints keep their own startup load as
 * the fallback, so frames exist either way.
 */
public final class StatureDataReload implements PreparableReloadListener {

    /** Where this listener sits in the reload order, and its log name. */
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Stature.MOD_ID, "frames");

    private static final StatureDataReload INSTANCE = new StatureDataReload();

    /** What the background half hands the game-thread half. */
    private record Prepared(StatureFrames.Loaded frames, RigRegistry.Loaded rigs) {
    }

    private StatureDataReload() {
    }

    public static PreparableReloadListener listener() {
        return INSTANCE;
    }

    /**
     * Re-evaluates every entity's automatic frame against the reloaded packs and tags.
     *
     * <p>Called on the server thread once a {@code /reload} has completed, after the new tags
     * are bound. Not called for a reload that failed: that one kept the old data, and the
     * entities still match it.
     */
    public static void afterReload(MinecraftServer server) {
        FrameService.refreshAutomatic(server);
        StatureConfig.refreshAllThresholds(server);
    }

    @Override
    public CompletableFuture<Void> reload(
            SharedState sharedState,
            Executor backgroundExecutor,
            PreparationBarrier barrier,
            Executor gameExecutor) {
        ResourceManager resources = sharedState.resourceManager();
        return CompletableFuture
                .supplyAsync(() -> new Prepared(
                        StatureFrames.read(resources), RigRegistry.instance().read(resources)),
                        backgroundExecutor)
                .thenCompose(barrier::wait)
                .thenAcceptAsync(prepared -> {
                    StatureFrames.install(prepared.frames());
                    RigRegistry.instance().install(prepared.rigs());
                }, gameExecutor);
    }
}
