package com.ultramega.refinedflowanalytics.screen.sidebuttons;

import java.util.Locale;

import net.minecraft.resources.ResourceLocation;

import static com.ultramega.refinedflowanalytics.util.RefinedFlowAnalyticsIdentifierUtil.createFlowAnalyticsIdentifier;

public enum ValueScale {
    LINEAR,
    NORMALIZED;

    public static ValueScale next(final ValueScale current) {
        return current == LINEAR ? NORMALIZED : LINEAR;
    }

    public ResourceLocation getSprite() {
        return createFlowAnalyticsIdentifier("widget/side_button/value_scale/" + this.toString().toLowerCase(Locale.ROOT));
    }
}
