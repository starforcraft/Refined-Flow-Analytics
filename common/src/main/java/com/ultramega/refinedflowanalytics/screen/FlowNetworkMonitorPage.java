package com.ultramega.refinedflowanalytics.screen;

import com.ultramega.refinedflowanalytics.data.FlowSummary;
import com.ultramega.refinedflowanalytics.data.FlowWindow;
import com.ultramega.refinedflowanalytics.network.MenuState;
import com.ultramega.refinedflowanalytics.network.MenuStateUpdateMessage;
import com.ultramega.refinedflowanalytics.screen.components.FlowChartWidget;
import com.ultramega.refinedflowanalytics.screen.components.FlowPageElement;
import com.ultramega.refinedflowanalytics.screen.components.FlowResourceButton;
import com.ultramega.refinedflowanalytics.screen.components.FlowTabButton;
import com.ultramega.refinedflowanalytics.screen.sidebuttons.Granularity;

import com.refinedmods.refinedstorage.common.Platform;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.RefinedStorageClientApi;
import com.refinedmods.refinedstorage.common.api.grid.view.GridResourceType;
import com.refinedmods.refinedstorage.common.api.networking.NetworkMonitorPage;
import com.refinedmods.refinedstorage.common.api.networking.NetworkNodeDetailsViewport;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.support.tooltip.SmallText;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

import static com.ultramega.refinedflowanalytics.util.RefinedFlowAnalyticsIdentifierUtil.createFlowAnalyticsTranslation;

public class FlowNetworkMonitorPage implements NetworkMonitorPage {
    private static final Component NAME = createFlowAnalyticsTranslation("gui", "flow_page");
    private static final Component LOADING = createFlowAnalyticsTranslation("gui", "flow.loading");
    private static final Component NOT_RECORDING = createFlowAnalyticsTranslation("gui", "flow_page.not_recording");
    private static final Component NO_FLOW = createFlowAnalyticsTranslation("gui", "flow_page.no_flow");
    private static final Component TOTAL = createFlowAnalyticsTranslation("gui", "flow_page.total");
    private static final Component NOW = createFlowAnalyticsTranslation("gui", "flow_page.chart.now");
    private static final Component INFLOW = createFlowAnalyticsTranslation("gui", "flow.inflow");
    private static final Component OUTFLOW = createFlowAnalyticsTranslation("gui", "flow.outflow");
    private static final Component NET = createFlowAnalyticsTranslation("gui", "flow_page.net");
    private static final Component GAINING = createFlowAnalyticsTranslation("gui", "flow_page.gaining");
    private static final Component LOSING = createFlowAnalyticsTranslation("gui", "flow_page.losing");

    private static final int PADDING = 4;
    private static final int TEXT_COLOR = 0xff404040;
    private static final int SECONDARY_TEXT_COLOR = 0xff6b6b6b;

    private static FlowWindow window = FlowWindow.MINUTE;
    @Nullable
    private static GridResourceType preferredType;
    @Nullable
    private static FlowNetworkMonitorPage opened;

    private final AbstractContainerMenu menu;
    // The Network Monitor only asks for the widgets once, so there is one for everything that can appear later
    private final Map<GridResourceType, FlowTabButton> typeButtons = new LinkedHashMap<>();
    private final Map<FlowWindow, FlowTabButton> windowButtons = new EnumMap<>(FlowWindow.class);
    private final FlowChartWidget chart = new FlowChartWidget(NAME);
    private final List<FlowResourceButton> resourceButtons = new ArrayList<>();
    private final List<AbstractWidget> widgets;

    private final List<PlacedElement> elements = new ArrayList<>();
    private final List<PlacedText> texts = new ArrayList<>();

    private MenuRequestTracker requests = new MenuRequestTracker();
    private int ticksUntilRequest;
    @Nullable
    private FlowSummary summary;
    @Nullable
    private PlatformResourceKey selectedResource;

    public FlowNetworkMonitorPage(final AbstractContainerMenu menu) {
        this.menu = menu;
        for (final GridResourceType type : RefinedStorageApi.INSTANCE.getGridResourceTypeRegistry().getAll()) {
            this.typeButtons.put(type, new FlowTabButton(getTitle(type), () -> this.selectType(type)));
        }
        for (final FlowWindow choice : FlowWindow.values()) {
            final FlowTabButton button = new FlowTabButton(createFlowAnalyticsTranslation("gui", choice.getTranslationKey()), () -> this.selectWindow(choice));
            button.setTooltip(Tooltip.create(createFlowAnalyticsTranslation("gui", choice.getTranslationKey() + ".tooltip")));
            this.windowButtons.put(choice, button);
        }
        for (int i = 0; i < FlowSummary.MAX_RESOURCES * 2; i++) {
            this.resourceButtons.add(new FlowResourceButton(this::selectResource));
        }
        this.widgets = Stream.of(this.typeButtons.values(), this.windowButtons.values(), List.of(this.chart), this.resourceButtons)
            .<AbstractWidget>flatMap(Collection::stream)
            .toList();
    }

    public static void update(final MenuStateUpdateMessage message, final FlowSummary summary) {
        if (opened != null && opened.menu.containerId == message.containerId()
            && opened.requests.complete(message.requestId()) == MenuRequestTracker.Completion.CURRENT) {
            opened.summary = summary;
            opened.updateWidgets();
        }
    }

    @Override
    public Component getName() {
        return NAME;
    }

    @Override
    public void onOpened() {
        opened = this;
        this.requests = new MenuRequestTracker();
        this.ticksUntilRequest = 0;
        this.requestIfNeeded();
    }

    @Override
    public void onClosed() {
        if (opened == this) {
            opened = null;
        }
    }

    @Override
    public void tick() {
        this.ticksUntilRequest--;
        this.requestIfNeeded();
    }

    private void requestIfNeeded() {
        if (this.ticksUntilRequest > 0) {
            return;
        }
        final long requestId = this.requests.tryStartRequest();
        if (requestId != -1) {
            this.ticksUntilRequest = window.getRefreshTicks();
            Platform.INSTANCE.sendPacketToServer(
                new MenuStateUpdateMessage(this.menu.containerId, requestId, new MenuState.SummaryRequest(window)));
        }
    }

    private void selectWindow(final FlowWindow newWindow) {
        window = newWindow;
        this.requests.invalidate();
        this.ticksUntilRequest = 0;
        this.requestIfNeeded();
        this.updateWidgets();
    }

    private void selectType(final GridResourceType type) {
        preferredType = type;
        this.selectedResource = null;
        this.updateWidgets();
    }

    private void selectResource(final PlatformResourceKey resource) {
        this.selectedResource = resource.equals(this.selectedResource) ? null : resource;
        this.updateWidgets();
    }

    private static GridResourceType getSelectedType(final FlowSummary summary) {
        if (preferredType != null) {
            return preferredType;
        }
        final List<GridResourceType> types = RefinedStorageApi.INSTANCE.getGridResourceTypeRegistry().getAll();
        return types.stream().filter(type -> getFlow(summary, type) != null).findFirst().orElseGet(types::getFirst);
    }

    private static FlowSummary.@Nullable TypeFlow getSelectedFlow(final FlowSummary summary) {
        return getFlow(summary, getSelectedType(summary));
    }

    private static FlowSummary.@Nullable TypeFlow getFlow(final FlowSummary summary, final GridResourceType type) {
        return summary.types().stream().filter(flow -> flow.example().getClass() == type.getResourceType()).findFirst().orElse(null);
    }

    private static List<FlowSummary.ResourceFlow> getResources(final FlowSummary.TypeFlow type) {
        return Stream.concat(type.gaining().stream(), type.losing().stream()).toList();
    }

    private FlowSummary.@Nullable ResourceFlow getSelectedResource(final FlowSummary.TypeFlow type) {
        return getResources(type).stream().filter(flow -> flow.resource().equals(this.selectedResource)).findFirst().orElse(null);
    }

    private void updateWidgets() {
        this.windowButtons.forEach((choice, button) -> button.setSelected(choice == window));
        final FlowSummary current = this.summary;
        if (current == null) {
            return;
        }
        final GridResourceType selectedType = getSelectedType(current);
        this.typeButtons.forEach((type, button) -> button.setSelected(type == selectedType));
        final FlowSummary.TypeFlow type = getSelectedFlow(current);
        if (type == null) {
            this.selectedResource = null;
            this.chart.setFlow(current, null, null);
            return;
        }
        final FlowSummary.ResourceFlow selected = this.getSelectedResource(type);
        if (selected == null) {
            this.selectedResource = null;
        }
        this.chart.setFlow(current, type.example(), selected == null ? type.total() : selected.series());
        final List<FlowSummary.ResourceFlow> flows = getResources(type);
        final double largest = flows.stream().mapToDouble(flow -> Math.abs((double) flow.series().net())).max().orElse(1);
        for (int i = 0; i < flows.size(); i++) {
            final FlowResourceButton button = this.resourceButtons.get(i);
            button.setFlow(current, flows.get(i), Math.abs(flows.get(i).series().net()) / largest);
            button.setSelected(flows.get(i) == selected);
        }
    }

    @Override
    public List<AbstractWidget> getWidgets(final int width) {
        return this.widgets;
    }

    @Override
    public int getHeight(final int width) {
        this.elements.clear();
        this.texts.clear();
        return this.layout(width - PADDING * 2) + PADDING;
    }

    @Override
    public void positionWidgets(final NetworkNodeDetailsViewport viewport, final int y) {
        this.widgets.forEach(widget -> widget.visible = false);
        this.elements.forEach(element -> element.element().place(viewport, viewport.x() + PADDING + element.x(), y + element.y()));
    }

    @Override
    public void render(final GuiGraphicsExtractor graphics,
                       final NetworkNodeDetailsViewport viewport,
                       final int y,
                       final int mouseX,
                       final int mouseY) {
        for (final PlacedText text : this.texts) {
            if (viewport.isVisible(y + text.y(), getLineHeight())) {
                SmallText.render(graphics, Minecraft.getInstance().font, text.text(), viewport.x() + PADDING + text.x(), y + text.y(),
                    text.color(), false, SmallText.DEFAULT_SCALE);
            }
        }
    }

    /**
     * Decides where everything goes, relative to the top of the page.
     *
     * @return the height
     */
    private int layout(final int width) {
        final FlowSummary current = this.summary;
        if (current == null) {
            return this.addParagraph(LOADING, PADDING, width);
        }
        if (!current.recording()) {
            return this.addParagraph(NOT_RECORDING, PADDING, width);
        }
        int y = this.addTabs(PADDING, width) + PADDING;
        final FlowSummary.TypeFlow type = getSelectedFlow(current);
        final FlowSummary.ResourceFlow selected = type == null ? null : this.getSelectedResource(type);
        this.addText(selected == null ? TOTAL : getDisplayName(selected.resource()), 0, y, TEXT_COLOR);
        y += getLineHeight();
        this.elements.add(new PlacedElement(this.chart, 0, y));
        y += FlowChartWidget.HEIGHT + PADDING / 2;
        this.addText(createFlowAnalyticsTranslation("gui", "flow_page.chart.start",
            createFlowAnalyticsTranslation("gui", current.window().getTranslationKey())), 0, y, SECONDARY_TEXT_COLOR);
        this.addText(NOW, width - getTextWidth(NOW), y, SECONDARY_TEXT_COLOR);
        y += getLineHeight() + PADDING / 2;
        if (type == null) {
            return this.addParagraph(NO_FLOW, y, width);
        }
        y = this.addTotals(type.example(), selected == null ? type.total() : selected.series(), current, y, width);
        y = this.addResources(GAINING, 0, type.gaining().size(), y, width);
        return this.addResources(LOSING, type.gaining().size(), type.losing().size(), y, width);
    }

    /**
     * Puts the resource types on the left and the time spans on the right, or below if there isn't enough space.
     */
    private int addTabs(final int startY, final int width) {
        int x = 0;
        int y = startY;
        for (final FlowTabButton button : this.typeButtons.values()) {
            if (x > 0 && x + button.getWidth() > width) {
                x = 0;
                y += button.getHeight();
            }
            this.elements.add(new PlacedElement(button, x, y));
            x += button.getWidth();
        }
        final int windowsWidth = this.windowButtons.values().stream().mapToInt(FlowTabButton::getWidth).sum();
        if (x + PADDING + windowsWidth > width) {
            y += FlowTabButton.getButtonHeight();
        }
        x = width - windowsWidth;
        for (final FlowTabButton button : this.windowButtons.values()) {
            this.elements.add(new PlacedElement(button, x, y));
            x += button.getWidth();
        }
        return y + FlowTabButton.getButtonHeight();
    }

    private int addTotals(final PlatformResourceKey example, final FlowSummary.Series series, final FlowSummary current, final int startY, final int width) {
        final Granularity unit = current.window().getRateUnit();
        final double unitsPerWindow = (double) Math.max(1, current.recordedTicks()) / unit.getTickAmount();
        final List<Total> totals = List.of(
            createTotal(INFLOW, example, series.totalInflow() / unitsPerWindow, unit),
            createTotal(OUTFLOW, example, -series.totalOutflow() / unitsPerWindow, unit),
            createTotal(NET, example, series.net() / unitsPerWindow, unit)
        );
        final int columnWidth = width / totals.size();
        final boolean columns = totals.stream().allMatch(total -> getTextWidth(total.rate()) < columnWidth && getTextWidth(total.label()) < columnWidth);
        int y = startY;
        if (!columns) {
            for (final Total total : totals) {
                this.addText(total.label(), 0, y, TEXT_COLOR);
                this.addText(total.rate(), width - getTextWidth(total.rate()), y, total.color());
                y += getLineHeight();
            }
            return y;
        }
        for (int i = 0; i < totals.size(); i++) {
            this.addText(totals.get(i).label(), i * columnWidth, y, SECONDARY_TEXT_COLOR);
            this.addText(totals.get(i).rate(), i * columnWidth, y + getLineHeight(), totals.get(i).color());
        }
        return y + getLineHeight() * 2;
    }

    private static Total createTotal(final Component label, final PlatformResourceKey example, final double rate, final Granularity unit) {
        final int color = rate > 0 ? FlowResourceButton.GAIN_COLOR : rate < 0 ? FlowResourceButton.LOSS_COLOR : TEXT_COLOR;
        return new Total(label, Component.literal(FlowRateFormatter.format(example, rate, unit)), color);
    }

    private int addResources(final Component title, final int from, final int amount, final int startY, final int width) {
        if (amount == 0) {
            return startY;
        }
        int y = startY + PADDING;
        this.addText(title, 0, y, TEXT_COLOR);
        y += getLineHeight();
        for (final FlowResourceButton button : this.resourceButtons.subList(from, from + amount)) {
            button.setWidth(width);
            this.elements.add(new PlacedElement(button, 0, y));
            y += button.getHeight();
        }
        return y;
    }

    private int addParagraph(final Component text, final int startY, final int width) {
        int y = startY;
        for (final FormattedCharSequence line : Minecraft.getInstance().font.split(text, (int) (width / getScale()))) {
            this.texts.add(new PlacedText(line, 0, y, TEXT_COLOR));
            y += getLineHeight();
        }
        return y;
    }

    private void addText(final Component text, final int x, final int y, final int color) {
        this.texts.add(new PlacedText(text.getVisualOrderText(), x, y, color));
    }

    private static Component getDisplayName(final PlatformResourceKey resource) {
        return RefinedStorageClientApi.INSTANCE.getResourceRendering(resource.getClass()).getDisplayName(resource);
    }

    private static Component getTitle(final GridResourceType type) {
        return type.getTitle().copy().setStyle(Style.EMPTY);
    }

    private static float getScale() {
        return SmallText.correctScale(SmallText.DEFAULT_SCALE);
    }

    private static int getTextWidth(final Component text) {
        return (int) Math.ceil(Minecraft.getInstance().font.width(text) * getScale());
    }

    private static int getLineHeight() {
        return (int) (Minecraft.getInstance().font.lineHeight * getScale()) + PADDING;
    }

    private record PlacedElement(FlowPageElement element, int x, int y) {
    }

    private record PlacedText(FormattedCharSequence text, int x, int y, int color) {
    }

    private record Total(Component label, Component rate, int color) {
    }
}
