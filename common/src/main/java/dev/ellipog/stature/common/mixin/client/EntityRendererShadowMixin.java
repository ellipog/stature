package dev.ellipog.stature.common.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lets a giant's shadow fade at a giant's distance.
 *
 * <p>Vanilla fades every shadow as {@code 1 - distanceSq / 256}, so it is gone 16 blocks from the
 * camera whatever the entity's size. The radius already follows the scale, but a 16x giant is 31
 * blocks tall: anywhere far enough back to see all of it, it has no shadow and looks pasted on.
 * The hook reads the camera distance in units of the entity's own size, so the fade ends at
 * {@code 16 * scale} blocks.
 *
 * <p>Only scales above 1 change anything. A small entity keeps vanilla's fade, and its shadow is
 * a few pixels wide by then anyway. Non-living entities have no Stature scale and are untouched.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererShadowMixin {

    @WrapOperation(
            method = "extractShadow",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/entity/state/EntityRenderState;distanceToCameraSq:D"))
    private double stature$fadeAtScale(EntityRenderState state, Operation<Double> original) {
        double distanceSq = original.call(state);
        if (state instanceof LivingEntityRenderState living) {
            float scale = living.scale;
            if (scale > 1.0F && Float.isFinite(scale)) {
                return distanceSq / ((double) scale * scale);
            }
        }
        return distanceSq;
    }
}
