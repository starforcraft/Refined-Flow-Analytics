package com.ultramega.refinedflowanalytics.screen.components;

import com.ultramega.refinedflowanalytics.screen.sidebuttons.ValueScale;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphScaleTest {
    private static final long[] NONE = new long[0];

    @Test
    void linearScaleIsProportionalToTheMaximum() {
        final GraphScale scale = GraphScale.of(ValueScale.LINEAR, new long[]{10, 1000}, new long[]{500});

        assertEquals(1, scale.getHeight(1000));
        assertEquals(-0.5, scale.getHeight(-500));
        assertEquals(0.01, scale.getHeight(10), 1.0e-9);
        assertEquals(0, scale.getHeight(0));
    }

    @Test
    void spikeStaysTheHighestPointWithoutFlatteningTheRest() {
        final long[] inflow = spike(100, 100_000);
        final GraphScale scale = GraphScale.of(ValueScale.NORMALIZED, inflow, NONE);

        assertEquals(0.6, scale.getHeight(100), 1.0e-9);
        assertEquals(0.3, scale.getHeight(50), 1.0e-9);
        assertEquals(1, scale.getHeight(100_000), 1.0e-9);
        assertEquals(-1, scale.getHeight(-100_000), 1.0e-9);
        double previous = -1;
        for (int amount = 0; amount <= 100_000; amount += 10) {
            final double height = scale.getHeight(amount);
            assertTrue(height > previous);
            previous = height;
        }
    }

    @Test
    void spikeInOneDirectionAlsoAppliesToTheOther() {
        final long[] steady = new long[200];
        Arrays.fill(steady, 100);
        final GraphScale scale = GraphScale.of(ValueScale.NORMALIZED, steady, spike(0, 50_000));

        assertEquals(0.6, scale.getHeight(100), 1.0e-9);
        assertEquals(-1, scale.getHeight(-50_000), 1.0e-9);
    }

    @Test
    void idleSamplesDoNotCountAsTypical() {
        final long[] inflow = new long[200];
        Arrays.fill(inflow, 0, 5, 10);
        inflow[100] = 10_000;

        assertEquals(0.6, GraphScale.of(ValueScale.NORMALIZED, inflow, NONE).getHeight(10), 1.0e-9);
    }

    @Test
    void normalizingChangesNothingWithoutSpikes() {
        final long[] inflow = new long[200];
        for (int i = 0; i < inflow.length; i++) {
            inflow[i] = 900 + i % 101;
        }
        final GraphScale linear = GraphScale.of(ValueScale.LINEAR, inflow, NONE);
        final GraphScale normalized = GraphScale.of(ValueScale.NORMALIZED, inflow, NONE);

        for (final long amount : inflow) {
            assertEquals(linear.getHeight(amount), normalized.getHeight(amount));
        }
    }

    @Test
    void handlesEmptyAndConstantFlow() {
        for (final ValueScale scale : ValueScale.values()) {
            assertEquals(0, GraphScale.of(scale, NONE, NONE).getHeight(0));
            assertEquals(1, GraphScale.of(scale, new long[]{7, 7}, NONE).getHeight(7));
            assertEquals(1, GraphScale.of(scale, new long[]{Long.MAX_VALUE}, NONE).getHeight(Long.MAX_VALUE));
        }
    }

    private static long[] spike(final long steady, final long spike) {
        final long[] amounts = new long[200];
        Arrays.fill(amounts, steady);
        amounts[120] = spike;
        return amounts;
    }
}
