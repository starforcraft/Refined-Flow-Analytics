package com.ultramega.refinedflowanalytics.screen;

import com.ultramega.refinedflowanalytics.data.FlowEstimate;
import com.ultramega.refinedflowanalytics.screen.sidebuttons.Granularity;

import com.refinedmods.refinedstorage.common.api.RefinedStorageClientApi;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;

public final class FlowRateFormatter {
    private FlowRateFormatter() {
    }

    /**
     * Formats a signed amount per time unit, which can be a fraction.
     */
    public static String format(final PlatformResourceKey resourceKey, final double amount, final Granularity target) {
        final double magnitude = Math.abs(amount);
        final String singleUnit = formatAmount(resourceKey, 1);
        final String formatted;
        if (magnitude < 1000 && "1".equals(singleUnit)) {
            formatted = FlowEstimate.formatNumber(magnitude);
        } else if (resourceKey instanceof FluidResource && magnitude < 1000) {
            formatted = FlowEstimate.formatNumber(resourceKey.getResourceType().getDisplayAmount(1) * magnitude) + " B";
        } else if (magnitude > 0 && magnitude < 1000 && magnitude != Math.rint(magnitude)) {
            formatted = FlowEstimate.formatNumber(magnitude) + " × " + singleUnit;
        } else {
            formatted = formatAmount(resourceKey, Math.round(magnitude));
        }
        return (amount < 0 ? "-" : amount > 0 ? "+" : "") + formatted + target.perStr();
    }

    public static String formatAmount(final PlatformResourceKey resourceKey, final long amount) {
        return RefinedStorageClientApi.INSTANCE.getResourceRendering(resourceKey.getClass()).formatAmount(amount, true);
    }
}
