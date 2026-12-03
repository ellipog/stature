package dev.ellipog.stature.common.mixin.client;

import java.util.Map;

import dev.ellipog.stature.api.ScaleAxes;
import dev.ellipog.stature.common.StatureScale;
import dev.ellipog.stature.common.channel.ChannelService;
import dev.ellipog.stature.common.client.PartPoseScope;
import dev.ellipog.stature.common.client.RenderSampler;
import dev.ellipog.stature.common.client.StatureRenderState;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws a shaped entity shaped (plan §14.2's "render matrices" half).
 *
 * <p>Two injections, because 26.3 splits drawing in two. {@code extractRenderState} is where the
 * entity is still visible, so the blended visual scale and shape are sampled there from the
 * entity's {@code RenderSampler}; {@code submit} is where the matrix is written, so the incoming
 * uniform is bent there.
 *
 * <pre>
 * LivingEntityRenderer   float scale = state.scale;
 * LivingEntityRenderer   poseStack.scale(scale, scale, scale);
 * LivingEntityRenderer   this.setupRotations(state, poseStack, state.bodyRot, scale);
 * LivingEntityRenderer   poseStack.scale(-1.0F, -1.0F, 1.0F);
 * </pre>
 *
 * <p>The handler tells the two calls apart by their arguments rather than by order: the entity
 * scale is uniform and positive, the facing flip is exactly {@code (-1, -1, 1)}, and anything else
 * is passed straight through. The uniform part of the picture goes on the first call. The shape
 * goes on the flip, because that one comes after the body rotations: width and depth are the
 * model's own left-right and front-back, so they have to turn with it. Bent onto the first call
 * they would stretch along the world's X and Z, and a wide, shallow mob would turn deep when it
 * faced east and shear on the way round. A {@code WrapOperation} rather than a redirect, so
 * another mod wrapping the same call composes instead of conflicting.
 *
 * <p>The incoming uniform is authoritative: the draw is
 * {@code incoming × (visual / attribute) × shape}. Outside the inventory the incoming uniform
 * <em>is</em> the attribute scale, so the ratio cancels and the picture is the blended visual
 * times the shape. The inventory forces the incoming uniform to 1.0, so a 16× player's paperdoll
 * stays 1× and only the shape -- and any {@code stature:model} ratio -- shows.
 *
 * <p>Only the picture is blended. The hitbox lives on the server at whole-tick values, and a
 * render that glides between them while the box steps is exactly vanilla's own split between
 * interpolated positions and exact collision.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("TAIL"))
    private void stature$copyShapeOntoState(
            LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo info) {
        if (entity instanceof StatureScale scaled && state instanceof StatureRenderState render) {
            // The model channel replaces the attribute scale as the visual base: unset, the
            // override is absent and this is exactly entity.getScale(), so vanilla-sized drawing
            // is bit-for-bit what it was; set, the picture separates from the box on purpose.
            // The sampler blends the last two client ticks at this frame's partial tick, because
            // the state itself is rebuilt every frame and cannot remember the previous one.
            RenderSampler sampler = scaled.stature$renderSampler();
            if (sampler.seeded()) {
                render.stature$pushVisual(
                        sampler.scale(partialTicks), entity.getScale(), sampler.axes(partialTicks));
            } else {
                // Drawn before its first client tick: nothing to blend yet, so draw it as it is.
                render.stature$pushVisual(
                        ChannelService.visualScale(entity, entity.getScale()), entity.getScale(),
                        scaled.stature$axes());
            }
            render.stature$pushChannels(scaled.stature$channelOverrides());
            render.stature$pushParts(scaled.stature$partFactors());
        }
    }

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
    private void stature$drawShaped(
            PoseStack instance,
            float x,
            float y,
            float z,
            Operation<Void> original,
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState camera) {
        if (!(state instanceof StatureRenderState render)) {
            original.call(instance, x, y, z);
            return;
        }
        if (x == -1.0F && y == -1.0F && z == 1.0F) {
            // The facing flip, after the body rotations: the shape bends the model in its own
            // frame here. Exactly the flip when the shape is uniform.
            ScaleAxes shape = render.stature$visualShape();
            original.call(instance, -shape.width(), -shape.height(), shape.depth());
            return;
        }
        if (x != y || y != z || x <= 0.0F) {
            original.call(instance, x, y, z);
            return;
        }

        float visual = render.stature$visualScale();
        float attribute = render.stature$attributeScale();
        float ratio = attribute != 0.0F ? visual / attribute : 1.0F;
        if (!Float.isFinite(ratio)) {
            ratio = 1.0F;
        }
        float uniform = x * ratio;
        original.call(instance, uniform, uniform, uniform);
    }

    /**
     * Opens the submit-phase part scope: layers pose parts during {@code submit}, long after
     * {@code prepareModel} ran, so the node map they need is handed over here and dropped at
     * {@code RETURN}. Empty factors set nothing, keeping the vanilla fast path allocation-free.
     */
    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"))
    private void stature$openSubmitScope(
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState camera,
            CallbackInfo info) {
        // A submit that threw never reached its RETURN; its scope must not pose this entity.
        PartPoseScope.clearSubmit();
        if (state instanceof StatureRenderState render) {
            Map<String, ScaleAxes> factors = render.stature$partFactors();
            if (!factors.isEmpty()) {
                @SuppressWarnings({"rawtypes", "unchecked"})
                EntityModel<?> model = ((LivingEntityRenderer) (Object) this).getModel();
                Map<ModelPart, ScaleAxes> resolved = PartPoseScope.resolveNodes(
                        model.getClass().getSimpleName(), model.root(), factors, true);
                if (!resolved.isEmpty()) {
                    PartPoseScope.setSubmit(resolved);
                }
            }
        }
    }

    /** Drops whatever the HEAD hook handed over. Layers never outlive the submit they ran in. */
    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("RETURN"))
    private void stature$closeSubmitScope(
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            CameraRenderState camera,
            CallbackInfo info) {
        PartPoseScope.clearSubmit();
    }

    @Inject(
            method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F",
            at = @At("RETURN"),
            cancellable = true)
    private void stature$scaleShadow(
            LivingEntityRenderState state, CallbackInfoReturnable<Float> cir) {
        // The radius already follows the uniform scale through vanilla's own multiply, so this
        // only bends it further when asked. Subclasses that override and call super pass through
        // here on the way, which is what makes one hook cover every living renderer.
        if (state instanceof StatureRenderState render) {
            float factor = render.stature$shadowFactor();
            if (factor != 1.0F) {
                cir.setReturnValue(cir.getReturnValue() * factor);
            }
        }
    }
}
