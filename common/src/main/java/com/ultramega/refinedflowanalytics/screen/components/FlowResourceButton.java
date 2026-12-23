package com.ultramega.refinedflowanalytics.screen.components;

import com.ultramega.refinedflowanalytics.data.FlowEstimate;
import com.ultramega.refinedflowanalytics.data.FlowSummary;
import com.ultramega.refinedflowanalytics.screen.FlowRateFormatter;
import com.ultramega.refinedflowanalytics.screen.sidebuttons.Granularity;

import com.refinedmods.refinedstorage.common.api.RefinedStorageClientApi;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.api.support.resource.ResourceRendering;
import com.refinedmods.refinedstorage.common.support.tooltip.SmallText;
import com.refinedmods.refinedstorage.common.support.widget.TextMarquee;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import static com.ultramega.refinedflowanalytics.util.RefinedFlowAnalyticsIdentifierUtil.createFlowAnalyticsTranslation;

/**
 * A resource with its flow, stored amount, and how long that amount lasts. The colored background shows the share of the largest flow.
 */
public class FlowResourceButton extends AbstractFlowPageButton {
    public static final int GAIN_COLOR = 0xff2e6b36;
    public static final int LOSS_COLOR = 0xff9f3a43;
    private static final int TEXT_COLOR = 0xff404040;
    private static final int DETAILS_COLOR = 0xff6b6b6b;
    private static final int GAIN_BAR_COLOR = 0x5063cf78;
    private static final int LOSS_BAR_COLOR = 0x50ef6b73;
    private static final int HOVER_COLOR = 0x60ffffff;
    private static final int RESOURCE_SIZE = 16;
    private static final int PADDING = 2;
    private static final double MAX_TICKS_UNTIL_EMPTY = 20.0 * 60 * 60 * 24 * 100;

    private final Consumer<PlatformResourceKey> onPressed;

    private FlowSummary.@Nullable ResourceFlow flow;
    @Nullable
    private TextMarquee name;
    private int nameWidth;
    private Component details = Component.empty();
    private Component shortDetails = Component.empty();
    private String rate = "";
    private double share;
    private boolean selected;
    private Granularity unit = Granularity.SECOND;
    private double unitsPerWindow = 1;

    public FlowResourceButton(final Consumer<PlatformResourceKey> onPressed) {
        super(0, getButtonHeight(), Component.empty());
        this.onPressed = onPressed;
    }

    /**
     * @param newShare the size of the flow compared to the largest flow on the page, from 0 to 1
     */
    public void setFlow(final FlowSummary summary, final FlowSummary.ResourceFlow newFlow, final double newShare) {
        this.flow = newFlow;
        this.share = newShare;
        this.unit = summary.window().getRateUnit();
        this.unitsPerWindow = (double) Math.max(1, summary.recordedTicks()) / this.unit.getTickAmount();
        final double net = newFlow.series().net() / this.unitsPerWindow;
        this.rate = FlowRateFormatter.format(newFlow.resource(), net, this.unit);
        this.updateDetails(newFlow, net / this.unit.getTickAmount());
        final Component displayName = getRendering(newFlow.resource()).getDisplayName(newFlow.resource());
        if (!displayName.equals(this.message)) {
            this.name = null;
            this.setMessage(displayName);
        }
    }

    private void updateDetails(final FlowSummary.ResourceFlow newFlow, final double netPerTick) {
        final String stored = FlowRateFormatter.formatAmount(newFlow.resource(), newFlow.stored());
        this.details = newFlow.stored() <= 0
            ? createFlowAnalyticsTranslation("gui", "flow_page.resource.empty")
            : createFlowAnalyticsTranslation("gui", "flow_page.resource.stored", stored);
        this.shortDetails = this.details;
        if (newFlow.stored() > 0 && netPerTick < 0 && newFlow.stored() / -netPerTick <= MAX_TICKS_UNTIL_EMPTY) {
            final String duration = FlowEstimate.formatDuration(newFlow.stored() / -netPerTick);
            this.details = createFlowAnalyticsTranslation("gui", "flow_page.resource.stored_until_empty", stored, duration);
            this.shortDetails = createFlowAnalyticsTranslation("gui", "flow_page.resource.until_empty", duration);
        }
    }

    public void setSelected(final boolean selected) {
        this.selected = selected;
    }

    @Override
    public void onPress(final InputWithModifiers input) {
        if (this.flow != null) {
            this.onPressed.accept(this.flow.resource());
        }
    }

    @Override
    protected void extractContents(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTicks) {
        if (this.flow == null) {
            return;
        }
        final boolean gaining = this.flow.series().net() > 0;
        final int barWidth = Math.max(1, (int) Math.round(this.getWidth() * this.share));
        graphics.fill(this.getX(), this.getY(), this.getX() + barWidth, this.getBottom() - 1, gaining ? GAIN_BAR_COLOR : LOSS_BAR_COLOR);
        if (this.isHoveredOrFocused()) {
            graphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom() - 1, HOVER_COLOR);
        }
        if (this.selected) {
            graphics.outline(this.getX(), this.getY(), this.getWidth(), this.getHeight() - 1, TEXT_COLOR);
        }
        getRendering(this.flow.resource()).render(this.flow.resource(), graphics,
            this.getX() + PADDING, this.getY() + (this.getHeight() - 1 - RESOURCE_SIZE) / 2);
        this.drawText(graphics, gaining ? GAIN_COLOR : LOSS_COLOR, partialTicks);
        if (this.isHovered()) {
            graphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, this.createResourceTooltip(this.flow), mouseX, mouseY);
        }
    }

    private void drawText(final GuiGraphicsExtractor graphics, final int rateColor, final float partialTicks) {
        final Font font = Minecraft.getInstance().font;
        final float scale = SmallText.correctScale(SmallText.DEFAULT_SCALE);
        final int nameX = this.getX() + PADDING + RESOURCE_SIZE + PADDING * 2;
        final int nameY = this.getY() + (SmallText.isSmall() ? 3 : 1);
        final int detailsY = this.getY() + (SmallText.isSmall() ? 9 : 11);
        final int right = this.getRight() - PADDING * 2;
        final int rateX = right - (int) Math.ceil(font.width(this.rate) * scale);
        SmallText.render(graphics, font, this.rate, rateX, nameY, rateColor, false, SmallText.DEFAULT_SCALE);
        final Component fittingDetails = font.width(this.details) * scale <= right - nameX ? this.details : this.shortDetails;
        SmallText.render(graphics, font, fittingDetails.getVisualOrderText(), nameX, detailsY, DETAILS_COLOR, false, SmallText.DEFAULT_SCALE);
        final int newNameWidth = Math.max(1, rateX - PADDING * 2 - nameX);
        // Keep the marquee if nothing changed, so that it doesn't start over on every update
        if (this.name == null || this.nameWidth != newNameWidth) {
            this.name = new TextMarquee(this.getMessage(), newNameWidth, TEXT_COLOR, false, TextMarquee.Style.SMALL);
            this.nameWidth = newNameWidth;
        }
        this.name.updateStateAndRender(graphics, nameX, nameY, font, this.isHovered(), partialTicks);
    }

    private List<Component> createResourceTooltip(final FlowSummary.ResourceFlow current) {
        final List<Component> lines = new ArrayList<>(getRendering(current.resource()).getTooltip(current.resource()));
        lines.add(CommonComponents.EMPTY);
        lines.add(FlowChartWidget.createRateLine("flow.inflow",
            FlowRateFormatter.format(current.resource(), current.series().totalInflow() / this.unitsPerWindow, this.unit), FlowGraph.PRODUCTION_GRAPH_COLOR));
        lines.add(FlowChartWidget.createRateLine("flow.outflow",
            FlowRateFormatter.format(current.resource(), -current.series().totalOutflow() / this.unitsPerWindow, this.unit), FlowGraph.CONSUMPTION_GRAPH_COLOR));
        lines.add(createFlowAnalyticsTranslation("gui", this.selected ? "flow_page.resource.deselect" : "flow_page.resource.select")
            .withStyle(ChatFormatting.GRAY));
        return lines;
    }

    public static int getButtonHeight() {
        return SmallText.isSmall() ? 18 : 22;
    }

    private static ResourceRendering getRendering(final PlatformResourceKey resource) {
        return RefinedStorageClientApi.INSTANCE.getResourceRendering(resource.getClass());
    }
}
