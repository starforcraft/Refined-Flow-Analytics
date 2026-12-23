package com.ultramega.refinedflowanalytics.screen.components;

import com.ultramega.refinedflowanalytics.screen.sidebuttons.ValueScale;

import java.util.Arrays;
import java.util.stream.LongStream;

/**
 * Converts amounts to a height in a graph. Amounts up to the typical one are linear. Above that they are compressed, so that a spike
 * stays the highest point without flattening everything else.
 *
 * @param typical       the amount up to which the scale is linear
 * @param typicalHeight the height of the typical amount, from 0 to 1
 * @param maximum       the amount that reaches the full height
 */
record GraphScale(double typical, double typicalHeight, double maximum) {
    private static final double TYPICAL_PERCENTILE = 0.9;
    // Keeps the regular peaks above the percentile from being compressed too
    private static final double TYPICAL_HEADROOM = 1.25;
    private static final double MIN_TYPICAL_HEIGHT = 0.75;

    static GraphScale of(final ValueScale scale, final long[] inflow, final long[] outflow) {
        // Idle samples say nothing about how high the flow usually is
        final long[] amounts = LongStream.concat(Arrays.stream(inflow), Arrays.stream(outflow)).filter(amount -> amount > 0).sorted().toArray();
        if (amounts.length == 0) {
            return new GraphScale(1, 1, 1);
        }
        final double maximum = amounts[amounts.length - 1];
        if (scale == ValueScale.LINEAR) {
            return new GraphScale(maximum, 1, maximum);
        }
        final double typical = Math.min(maximum, amounts[(int) ((amounts.length - 1) * TYPICAL_PERCENTILE)] * TYPICAL_HEADROOM);
        // Without a spike this is the same as the linear scale
        return new GraphScale(typical, Math.max(MIN_TYPICAL_HEIGHT, typical / maximum), maximum);
    }

    /**
     * @return the height from -1 to 1, with the same sign as the amount
     */
    double getHeight(final double amount) {
        final double magnitude = Math.min(Math.abs(amount), this.maximum);
        final double height = magnitude <= this.typical
            ? magnitude / this.typical * this.typicalHeight
            : this.typicalHeight + (1 - this.typicalHeight) * Math.log(magnitude / this.typical) / Math.log(this.maximum / this.typical);
        return Math.copySign(height, amount);
    }
}
