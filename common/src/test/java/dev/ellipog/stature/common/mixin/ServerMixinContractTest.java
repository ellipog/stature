package dev.ellipog.stature.common.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

/**
 * The server-side twin of the render contract test: every method a server mixin injects into,
 * pinned by descriptor.
 *
 * <p>The mixin config is already {@code required} with {@code defaultRequire}, so a Mojang rename
 * would die loudly at launch; this dies one step earlier, at build time, and names the exact
 * signature that moved. {@code restoreFrom} is the load-bearing one here: it is the only thing
 * that carries an explicit size across death, and a silent miss would mean dying quietly
 * un-sizes you.
 */
class ServerMixinContractTest {

    @Test
    void saveAndLoadAreTheConcreteEntityMethods() throws Exception {
        assertEquals(void.class,
                Entity.class.getDeclaredMethod("saveWithoutId", ValueOutput.class).getReturnType());
        assertEquals(void.class,
                Entity.class.getDeclaredMethod("load", ValueInput.class).getReturnType());
    }

    @Test
    void depthLivesOnThePositionedBoxBuilder() throws Exception {
        assertEquals(net.minecraft.world.phys.AABB.class,
                Entity.class.getDeclaredMethod("makeBoundingBox", Vec3.class).getReturnType());
    }

    @Test
    void dimensionsAndTickAreWhereTheShapeHooksSit() throws Exception {
        assertEquals(net.minecraft.world.entity.EntityDimensions.class,
                LivingEntity.class.getDeclaredMethod("getDimensions", Pose.class).getReturnType());
        assertEquals(void.class, LivingEntity.class.getDeclaredMethod("tick").getReturnType());
    }

    @Test
    void respawnCarriesThroughRestoreFrom() throws Exception {
        assertEquals(void.class, ServerPlayer.class
                .getDeclaredMethod("restoreFrom", ServerPlayer.class, boolean.class).getReturnType());
    }

    @Test
    void knockbackHasOneFunnelEachWay() throws Exception {
        assertEquals(void.class, LivingEntity.class.getDeclaredMethod(
                "knockback", double.class, double.class, double.class,
                DamageSource.class, float.class, boolean.class).getReturnType());
        assertEquals(float.class, LivingEntity.class.getDeclaredMethod(
                "getKnockback", Entity.class, DamageSource.class).getReturnType());
    }

    @Test
    void hungerFunnelsThroughCauseFoodExhaustion() throws Exception {
        assertEquals(void.class, net.minecraft.world.entity.player.Player.class
                .getDeclaredMethod("causeFoodExhaustion", float.class).getReturnType());
    }

    @Test
    void everyProjectileDispatchesThroughOnHit() throws Exception {
        assertEquals(void.class, net.minecraft.world.entity.projectile.Projectile.class
                .getDeclaredMethod("onHit", net.minecraft.world.phys.HitResult.class).getReturnType());
    }

    @Test
    void damageLandsInHurtServerWithDamageThird() throws Exception {
        var method = LivingEntity.class.getDeclaredMethod(
                "hurtServer", net.minecraft.server.level.ServerLevel.class,
                DamageSource.class, float.class);
        assertEquals(boolean.class, method.getReturnType());
        var params = method.getParameterTypes();
        assertEquals(3, params.length);
        assertEquals(float.class, params[2]);
    }

    @Test
    void meleeStartsAtAttack() throws Exception {
        assertEquals(void.class, net.minecraft.world.entity.player.Player.class
                .getDeclaredMethod("attack", Entity.class).getReturnType());
    }

    @Test
    void climbingFlowsThroughOnClimbable() throws Exception {
        assertEquals(boolean.class, LivingEntity.class
                .getDeclaredMethod("onClimbable").getReturnType());
    }

    @Test
    void porousBlocksShareOneCollisionShape() throws Exception {
        var shape = net.minecraft.world.phys.shapes.VoxelShape.class;
        var params = new Class<?>[]{
                net.minecraft.world.level.block.state.BlockState.class,
                net.minecraft.world.level.BlockGetter.class,
                net.minecraft.core.BlockPos.class,
                net.minecraft.world.phys.shapes.CollisionContext.class};
        assertEquals(shape, net.minecraft.world.level.block.BambooStalkBlock.class
                .getDeclaredMethod("getCollisionShape", params).getReturnType());
        assertEquals(shape, net.minecraft.world.level.block.CrossCollisionBlock.class
                .getDeclaredMethod("getCollisionShape", params).getReturnType());
        // Fences reach the cross-collision override: one hook there covers them and bars alike.
        assertEquals(net.minecraft.world.level.block.CrossCollisionBlock.class,
                net.minecraft.world.level.block.FenceBlock.class.getSuperclass());
        org.junit.jupiter.api.Assertions.assertThrows(NoSuchMethodException.class, () ->
                net.minecraft.world.level.block.FenceBlock.class
                        .getDeclaredMethod("getCollisionShape", params));
    }

    @Test
    void stepsSoundThroughPlayStepSound() throws Exception {
        var method = Entity.class.getDeclaredMethod("playStepSound",
                net.minecraft.core.BlockPos.class,
                net.minecraft.world.level.block.state.BlockState.class);
        assertEquals(void.class, method.getReturnType());
        // The heavy step wraps the call inside walkingStepSound, which every walking entity
        // reaches whatever its own playStepSound does.
        assertEquals(void.class, Entity.class.getDeclaredMethod("walkingStepSound",
                net.minecraft.core.BlockPos.class,
                net.minecraft.world.level.block.state.BlockState.class).getReturnType());
        // And reshapes the sound where it is played: the entity's playSound and the player's
        // override of it, which never calls the entity's.
        var sound = new Class<?>[]{net.minecraft.sounds.SoundEvent.class, float.class, float.class};
        assertEquals(void.class, Entity.class.getDeclaredMethod("playSound", sound).getReturnType());
        assertEquals(void.class, net.minecraft.world.entity.player.Player.class
                .getDeclaredMethod("playSound", sound).getReturnType());
    }
}
