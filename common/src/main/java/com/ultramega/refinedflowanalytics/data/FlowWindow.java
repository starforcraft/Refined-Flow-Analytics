package com.ultramega.refinedflowanalytics.data;

import com.ultramega.refinedflowanalytics.screen.sidebuttons.Granularity;

import java.util.Locale;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A time span that a {@link FlowSummary} can cover. Every window has the same number of frames, so that it fills the chart.
 */
public enum FlowWindow {
    MINUTE(2, 20, Granularity.SECOND),
    TEN_MINUTES(20, 20, Granularity.MINUTE),
    HOUR(2 * 60, 20 * 5, Granularity.MINUTE),
    DAY(48 * 60, 20 * 30, Granularity.HOUR);

    public static final int FRAMES = 30;
    public static final StreamCodec<ByteBuf, FlowWindow> STREAM_CODEC = ByteBufCodecs.idMapper(FlowWindow::byId, FlowWindow::ordinal);

    private static final FlowWindow[] VALUES = values();

    private final int frameSeconds;
    private final int refreshTicks;
    private final Granularity rateUnit;

    FlowWindow(final int frameSeconds, final int refreshTicks, final Granularity rateUnit) {
        this.frameSeconds = frameSeconds;
        this.refreshTicks = refreshTicks;
        this.rateUnit = rateUnit;
    }

    private static FlowWindow byId(final int id) {
        if (id < 0 || id >= VALUES.length) {
            throw new DecoderException("Unknown flow window: " + id);
        }
        return VALUES[id];
    }

    public int getFrameTicks() {
        return this.frameSeconds * Granularity.SECOND.getTickAmount();
    }

    /**
     * @return how often a page that shows this window asks for new data
     */
    public int getRefreshTicks() {
        return this.refreshTicks;
    }

    /**
     * @return the time unit that suits the rates of this window
     */
    public Granularity getRateUnit() {
        return this.rateUnit;
    }

    public String getTranslationKey() {
        return "flow_page.window." + this.name().toLowerCase(Locale.ROOT);
    }
}
