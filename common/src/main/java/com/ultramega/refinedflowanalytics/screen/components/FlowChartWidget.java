package com.ultramega.refinedflowanalytics.screen.components;

import com.ultramega.refinedflowanalytics.data.FlowEstimate;
import com.ultramega.refinedflowanalytics.data.FlowSummary;
import com.ultramega.refinedflowanalytics.data.FlowWindow;
import com.ultramega.refinedflowanalytics.screen.FlowRateFormatter;
import com.ultramega.refinedflowanalytics.screen.sidebuttons.Granularity;

import com.refinedmods.refinedstorage.common.api.networking.NetworkNodeDetailsViewport;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import static com.ultramega.refinedflowanalytics.util.RefinedFlowAnalyticsIdentifierUtil.createFlowAnalyticsTranslation;

/**
 * Shows the inflow above and the outflow below a zero line, with a bar for each frame.
 */
public class FlowChartWidget extends AbstractWidget implements FlowPageElement {
    public static final int HEIGHT = 48;

    private static final int BAR_WIDTH = 4;
    private static final int BAR_DISTANCE = BAR_WIDTH + 1;
    private static final int PADDING = 2;
    private static final int WIDTH = FlowWindow.FRAMES * BAR_DISTANCE - 1 + PADDING * 2;
    private static final int BACKGROUND_COLOR = 0xff212121;
    private static final int BORDER_DARK_COLOR = 0xff373737;
    private static final int BORDER_LIGHT_COLOR = 0xffffffff;
    private static final int ZERO_LINE_COLOR = 0xff6b6b6b;
    private static final int HOVER_COLOR = 0x30ffffff;

    @Nullable
    private FlowSummary summary;
    private FlowSummary.@Nullable Series series;
    @Nullable
    private PlatformResourceKey example;

    public FlowChartWidget(final Component message) {
        super(0, 0, WIDTH, HEIGHT, message);
        this.visible = false;
    }

    /**
     * @param newExample the resource that decides how to format the amounts
     * @param newSeries  the flow to show, or null if there wasn't any
     */
    public void setFlow(final FlowSummary newSummary, @Nullable final PlatformResourceKey newExample, final FlowSummary.@Nullable Series newSeries) {
        this.summary = newSummary;
        this.example = newExample;
        this.series = newSeries;
    }

    @Override
    public void place(final NetworkNodeDetailsViewport viewport, final int x, final int y) {
        this.setPosition(x, y);
        this.visible = viewport.isVisible(y, this.getHeight());
    }

    @Override
    protected boolean isValidClickButton(final MouseButtonInfo buttonInfo) {
        return false;
    }

    @Override
    protected void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTicks) {
        graphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), BORDER_LIGHT_COLOR);
        graphics.fill(this.getX(), this.getY(), this.getRight() - 1, this.getBottom() - 1, BORDER_DARK_COLOR);
        graphics.fill(this.getX() + 1, this.getY() + 1, this.getRight() - 1, this.getBottom() - 1, BACKGROUND_COLOR);
        if (this.summary == null) {
            return;
        }
        this.drawBars(graphics, this.summary);
        if (this.isHovered()) {
            final int column = Math.clamp((mouseX - this.getX() - PADDING) / BAR_DISTANCE, 0, FlowWindow.FRAMES - 1);
            final int frame = column - (FlowWindow.FRAMES - this.summary.frames());
            if (frame >= 0) {
                final int barX = this.getColumnX(column);
                graphics.fill(barX, this.getY() + 1, barX + BAR_WIDTH, this.getBottom() - 1, HOVER_COLOR);
                graphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, this.getFrameTooltip(this.summary, frame), mouseX, mouseY);
            }
        }
    }

    private int getColumnX(final int column) {
        return this.getX() + PADDING + column * BAR_DISTANCE;
    }

    private void drawBars(final GuiGraphicsExtractor graphics, final FlowSummary current) {
        final int frames = current.frames();
        double maxInflow = 0;
        double maxOutflow = 0;
        if (this.series != null) {
            for (int i = 0; i < frames; i++) {
                maxInflow = Math.max(maxInflow, perTick(current, this.series.inflow(), i));
                maxOutflow = Math.max(maxOutflow, perTick(current, this.series.outflow(), i));
            }
        }
        // Both directions have the same scale, so the zero line moves to where there is the most space
        final double range = maxInflow + maxOutflow;
        final int barSpace = HEIGHT - PADDING * 2 - 1;
        final int inflowSpace = range == 0 ? barSpace / 2 : (int) Math.round(barSpace * maxInflow / range);
        final int zeroY = this.getY() + PADDING + inflowSpace;
        for (int i = 0; i < frames; i++) {
            final int barX = this.getColumnX(FlowWindow.FRAMES - frames + i);
            graphics.fill(barX, zeroY, barX + BAR_DISTANCE, zeroY + 1, ZERO_LINE_COLOR);
            if (this.series != null && range > 0) {
                final int up = getBarHeight(perTick(current, this.series.inflow(), i), range, barSpace, inflowSpace);
                final int down = getBarHeight(perTick(current, this.series.outflow(), i), range, barSpace, barSpace - inflowSpace);
                graphics.fill(barX, zeroY - up, barX + BAR_WIDTH, zeroY, FlowGraph.PRODUCTION_GRAPH_COLOR);
                graphics.fill(barX, zeroY + 1, barX + BAR_WIDTH, zeroY + 1 + down, FlowGraph.CONSUMPTION_GRAPH_COLOR);
            }
        }
    }

    private static double perTick(final FlowSummary summary, final List<Long> amounts, final int frame) {
        return (double) amounts.get(frame) / Math.max(1, summary.ticksOf(frame));
    }

    private static int getBarHeight(final double value, final double range, final int space, final int limit) {
        // Keep small amounts visible
        return value == 0 ? 0 : Math.clamp(Math.round(space * value / range), 1, Math.max(1, limit));
    }

    private List<Component> getFrameTooltip(final FlowSummary current, final int frame) {
        int newestAge = 0;
        for (int i = frame + 1; i < current.frames(); i++) {
            newestAge += current.ticksOf(i);
        }
        final Component time = createFlowAnalyticsTranslation("gui", "flow_page.chart.time",
            FlowEstimate.formatDuration(newestAge + current.ticksOf(frame)), FlowEstimate.formatDuration(newestAge));
        if (this.series == null || this.example == null) {
            return List.of(time, createFlowAnalyticsTranslation("gui", "flow_page.chart.no_flow").withStyle(ChatFormatting.GRAY));
        }
        final Granularity unit = current.window().getRateUnit();
        final double inflow = perTick(current, this.series.inflow(), frame) * unit.getTickAmount();
        final double outflow = perTick(current, this.series.outflow(), frame) * unit.getTickAmount();
        return List.of(
            time,
            createRateLine("flow.inflow", FlowRateFormatter.format(this.example, inflow, unit), FlowGraph.PRODUCTION_GRAPH_COLOR),
            createRateLine("flow.outflow", FlowRateFormatter.format(this.example, -outflow, unit), FlowGraph.CONSUMPTION_GRAPH_COLOR),
            createRateLine("flow_page.net", FlowRateFormatter.format(this.example, inflow - outflow, unit), FlowGraph.NET_GRAPH_COLOR)
        );
    }

    static Component createRateLine(final String label, final String rate, final int color) {
        return createFlowAnalyticsTranslation("gui", "flow_page.rate", createFlowAnalyticsTranslation("gui", label), rate).withColor(color);
    }

    @Override
    protected void updateWidgetNarration(final NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, this.getMessage());
    }
}
