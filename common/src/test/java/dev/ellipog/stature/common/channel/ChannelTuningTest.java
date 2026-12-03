package dev.ellipog.stature.common.channel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChannelTuningTest {

    @Test
    void clampKeepsTheConfiguredBounds() {
        assertEquals(0.25F, ChannelTuning.clamp(0.01F, 0.25F, 4.0F));
        assertEquals(4.0F, ChannelTuning.clamp(16.0F, 0.25F, 4.0F));
        assertEquals(1.0F, ChannelTuning.clamp(1.0F, 0.25F, 4.0F));
    }

    @Test
    void corruptBoundsAndValuesDegradeToNeutral() {
        assertEquals(1.0F, ChannelTuning.clamp(Float.NaN, 0.25F, 4.0F));
        assertEquals(1.0F, ChannelTuning.clamp(1.0F, Float.NaN, Float.NaN));
        assertEquals(0.25F, ChannelTuning.clamp(-1.0F, 0.25F, 4.0F));
    }

    @Test
    void anInvertedPairCollapsesToItsLowerBound() {
        assertEquals(5.0F, ChannelTuning.clamp(2.0F, 5.0F, 1.0F));
    }

    @Test
    void aOneTimesEntityIgnoresStrength() {
        // The vanilla mobs around a scaled one must not change when a strength is turned down.
        for (float strength : new float[]{0.0F, 0.5F, 1.0F, 2.0F, 4.0F}) {
            assertEquals(1.0F, ChannelTuning.strengthen(1.0F, strength));
        }
    }

    @Test
    void strengthScalesTheExponentBothWays() {
        assertEquals(4.0F, ChannelTuning.strengthen(4.0F, 1.0F));
        assertEquals(2.0F, ChannelTuning.strengthen(4.0F, 0.5F), 1e-6F);
        assertEquals(0.5F, ChannelTuning.strengthen(0.25F, 0.5F), 1e-6F);
        assertEquals(16.0F, ChannelTuning.strengthen(4.0F, 2.0F), 1e-5F);
        assertEquals(1.0F, ChannelTuning.strengthen(4.0F, 0.0F));
        assertEquals(1.0F, ChannelTuning.strengthen(0.25F, 0.0F));
    }
}
