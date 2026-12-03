package dev.ellipog.stature.common.mixin.client;

import dev.ellipog.stature.api.ScaleAxes;
import dev.ellipog.stature.common.StatureScale;
import dev.ellipog.stature.common.channel.ChannelService;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps oversized pictures from popping out of view (plan §14 dangerous-mode culling).
 *
 * <p>Vanilla culls on the <em>box</em>: {@code getBoundingBoxForCulling(entity, pt).inflate(0.5)}.
 * Past the envelope the picture separates from the box on purpose -- a dangerous-mode model override
 * or a limb part factor -- so a 100× model vanishes the moment its 16× box leaves the frustum.
 * The hook grows the culling box by the visual excess, measured from the box it is given:
 *
 * <ul>
 *   <li>A model ratio {@code r} above the box draws {@code r} times the box about the feet, so it
 *       reaches {@code (r - 1)} box heights above the top and half that many footprints out to
 *       each side, and nothing below.
 *   <li>A shaped model turns with the entity while its box does not, so the picture can reach the
 *       longer horizontal side along either axis.
 *   <li>A limb part factor can pull a limb out in any direction, so its overhang grows the box
 *       every way.
 * </ul>
 *
 * <p>At 1x with no factors every excess is zero and culling is bit-for-bit vanilla. Absurd sizes
 * inflate to effectively-uncullable, which is the honest answer for a picture hundreds of blocks
 * wide.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererCullingMixin {

    @Inject(
            method = "getBoundingBoxForCulling(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/world/phys/AABB;",
            at = @At("RETURN"),
            cancellable = true)
    private void stature$inflateForModel(
            Entity entity, float partialTicks, CallbackInfoReturnable<AABB> cir) {
        if (!(entity instanceof LivingEntity living) || !(entity instanceof StatureScale scaled)) {
            return;
        }
        float base = living.getScale();
        if (!(base > 0.0F) || !Float.isFinite(base)) {
            return;
        }
        AABB box = cir.getReturnValue();
        double footprint = Math.max(box.getXsize(), box.getZsize());
        double height = box.getYsize();
        double side = Math.abs(box.getXsize() - box.getZsize()) * 0.5;
        double up = 0.0;
        float model = ChannelService.visualScale(living, base);
        if (model > base && Float.isFinite(model)) {
            double over = model / base - 1.0;
            side += over * footprint * 0.5;
            up = over * height;
        }
        double limbs = 0.0;
        for (ScaleAxes factors : scaled.stature$partFactors().values()) {
            float limb = Math.max(factors.width(), Math.max(factors.height(), factors.depth()));
            if (limb > 1.0F) {
                limbs = Math.max(limbs, (limb - 1.0) * Math.max(footprint, height));
            }
        }
        if (side == 0.0 && up == 0.0 && limbs == 0.0) {
            return;
        }
        AABB grown = box.inflate(side + limbs, limbs, side + limbs).expandTowards(0.0, up, 0.0);
        if (!grown.hasNaN()) {
            cir.setReturnValue(grown);
        }
    }
}
