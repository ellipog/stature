package dev.ellipog.stature.common.mixin;

import dev.ellipog.stature.common.Thresholds;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.core.BlockPos;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets micro entities slip through fences and bars (plan §14.3).
 *
 * <p>Both are cross-collision blocks, which decide collision in this override and never call the
 * base implementation, so this one hook covers them and their modded subclasses. Pathfinding reads
 * the same shapes through the same entity context, so micro mobs route through fences instead of
 * around them. Glass panes share the class and stay solid on purpose: a window is a wall even to
 * something small. Walls are a different class and stay solid too.
 */
@Mixin(CrossCollisionBlock.class)
public abstract class BarsPorousMixin {

    @Inject(
            method = "getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"),
            cancellable = true)
    private void stature$letMicrosThrough(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
            CallbackInfoReturnable<VoxelShape> cir) {
        // Cheapest test first: almost every query comes from something that is not micro.
        if (context instanceof EntityCollisionContext collision
                && collision.getEntity() instanceof LivingEntity living
                && Thresholds.canPassThrough(living)
                && !Thresholds.isGlassPane(state)) {
            cir.setReturnValue(Shapes.empty());
        }
    }
}
