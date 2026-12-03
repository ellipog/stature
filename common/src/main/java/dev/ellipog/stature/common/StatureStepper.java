package dev.ellipog.stature.common;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Whether an entity is inside one of its own walking steps, implemented on every entity.
 *
 * <p>A macro entity's step is heavier: louder, deeper, and felt by the cameras around it. The step
 * is marked where vanilla decides to make one ({@code Entity.walkingStepSound}), and the sound is
 * reshaped where it is finally played ({@code playSound}), because between those two points most
 * mobs take their own route: a zombie, a spider or an iron golem overrides
 * {@code playStepSound} with its own sound and never reaches the block's.
 */
public interface StatureStepper {

    /** True only while this entity's walking step sound is being played. */
    boolean stature$heavyStep();

    /** The volume a sound plays at: louder inside a macro entity's step, unchanged otherwise. */
    static float volume(Entity entity, float volume) {
        return entity instanceof LivingEntity living && ((StatureStepper) entity).stature$heavyStep()
                ? Thresholds.stepVolume(living, volume)
                : volume;
    }

    /** The pitch a sound plays at: deeper inside a macro entity's step, unchanged otherwise. */
    static float pitch(Entity entity, float pitch) {
        return entity instanceof LivingEntity living && ((StatureStepper) entity).stature$heavyStep()
                ? Thresholds.stepPitch(living, pitch)
                : pitch;
    }
}
