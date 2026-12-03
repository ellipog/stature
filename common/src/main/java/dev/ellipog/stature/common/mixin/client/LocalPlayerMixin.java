package dev.ellipog.stature.common.mixin.client;

import dev.ellipog.stature.common.StatureStepper;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Your own macro footsteps, as you hear them.
 *
 * <p>The local player plays its own steps on the client, through an override of
 * {@code playSound} that calls neither the entity's nor the player's. Without this twin of the
 * reshaping in {@code EntityMixin} and {@code PlayerMixin}, everyone else would hear a giant's
 * steps deepen while the giant heard vanilla ones. See {@link StatureStepper}.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    @ModifyVariable(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float stature$heavyStepVolume(float volume) {
        return StatureStepper.volume((Entity) (Object) this, volume);
    }

    @ModifyVariable(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float stature$heavyStepPitch(float pitch) {
        return StatureStepper.pitch((Entity) (Object) this, pitch);
    }
}
