package com.ultramega.refinedflowanalytics.data;

import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;

import java.util.List;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowSummaryTest {
    private final ItemResource iron = new ItemResource(Items.IRON_INGOT);
    private final ItemResource gold = new ItemResource(Items.GOLD_INGOT);
    private final ItemResource stone = new ItemResource(Items.STONE);
    private final FluidResource water = new FluidResource(Fluids.WATER);

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.run();
    }

    @Test
    void separatesTotalsByResourceTypeAndSplitsGainingFromLosing() {
        final FlowSnapshotData data = new FlowSnapshotData();
        data.recordChange(iron, 100);
        data.recordChange(iron, -30);
        data.recordChange(gold, -5);
        data.recordChange(stone, 8);
        data.recordChange(stone, -8);
        data.recordChange(water, 1000);
        tick(data, 40);

        final FlowSummary summary = summarize(data, FlowWindow.MINUTE);

        assertTrue(summary.recording());
        assertEquals(40, summary.recordedTicks());
        assertEquals(2, summary.types().size());
        final FlowSummary.TypeFlow items = summary.types().getFirst();
        assertEquals(108, items.total().totalInflow());
        assertEquals(43, items.total().totalOutflow());
        assertEquals(65, items.total().net());
        assertEquals(List.of(iron), items.gaining().stream().map(FlowSummary.ResourceFlow::resource).toList());
        assertEquals(100, items.gaining().getFirst().series().totalInflow());
        assertEquals(30, items.gaining().getFirst().series().totalOutflow());
        assertEquals(List.of(gold), items.losing().stream().map(FlowSummary.ResourceFlow::resource).toList());
        final FlowSummary.TypeFlow fluids = summary.types().getLast();
        assertEquals(water, fluids.example());
        assertEquals(1000, fluids.total().totalInflow());
    }

    @Test
    void onlyKeepsTheResourcesThatChangeTheMost() {
        final FlowSnapshotData data = new FlowSnapshotData();
        final List<Item> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).limit(20).toList();
        for (int i = 0; i < items.size(); i++) {
            data.recordChange(new ItemResource(items.get(i)), i + 1);
        }
        tick(data, 20);

        final FlowSummary.TypeFlow type = summarize(data, FlowWindow.MINUTE).types().getFirst();

        assertEquals(210, type.total().totalInflow());
        assertEquals(List.of(20L, 19L, 18L, 17L, 16L), type.gaining().stream().map(flow -> flow.series().net()).toList());
        assertTrue(type.losing().isEmpty());
    }

    @Test
    void forgetsFlowOlderThanTheWindow() {
        final FlowSnapshotData data = new FlowSnapshotData();
        data.recordChange(iron, 64);
        tick(data, 20 + 20 * 60);

        assertTrue(summarize(data, FlowWindow.MINUTE).types().isEmpty());
        assertEquals(64, summarize(data, FlowWindow.TEN_MINUTES).types().getFirst().total().totalInflow());
    }

    @Test
    void capsTotalsInsteadOfOverflowing() {
        final FlowSnapshotData data = new FlowSnapshotData();
        data.recordChange(iron, Long.MAX_VALUE);
        data.recordChange(gold, Long.MAX_VALUE);
        tick(data, 20);

        assertEquals(Long.MAX_VALUE, summarize(data, FlowWindow.MINUTE).types().getFirst().total().totalInflow());
    }

    @Test
    void framesAreFilledFromOldToNewAndKnowHowMuchTheyCover() {
        final FlowSnapshotData data = new FlowSnapshotData();
        // Five seconds in frames of two: 1+2, 3+4, 5
        for (int second = 1; second <= 5; second++) {
            data.recordChange(iron, second);
            data.recordChange(gold, -second);
            tick(data, 20);
        }

        final FlowSummary summary = summarize(data, FlowWindow.MINUTE);
        final FlowSummary.TypeFlow items = summary.types().getFirst();

        assertEquals(3, summary.frames());
        assertEquals(List.of(3L, 7L, 5L), items.total().inflow());
        assertEquals(List.of(3L, 7L, 5L), items.total().outflow());
        assertEquals(List.of(0L, 0L, 0L), items.gaining().getFirst().series().outflow());
        assertEquals(List.of(40, 40, 20), IntStream.range(0, 3).mapToObj(summary::ticksOf).toList());
    }

    @Test
    void finishedFramesStayTheSameWhileRecording() {
        final FlowSnapshotData data = new FlowSnapshotData();
        for (int second = 1; second <= 200; second++) {
            data.recordChange(iron, second);
            tick(data, 20);
            final FlowSummary summary = summarize(data, FlowWindow.MINUTE);
            final List<Long> inflow = summary.types().getFirst().total().inflow();
            assertEquals(summary.frames(), inflow.size());
            assertTrue(inflow.size() <= FlowWindow.FRAMES);
            assertEquals(summary.recordedTicks(), IntStream.range(0, summary.frames()).map(summary::ticksOf).sum());
            // Every frame but the newest one always holds an odd second and the even one after it
            final int newestStart = second % 2 == 0 ? second - 1 : second;
            for (int frame = 0; frame < inflow.size() - 1; frame++) {
                final long start = newestStart - 2L * (inflow.size() - 1 - frame);
                assertEquals(start + start + 1, inflow.get(frame));
            }
        }
    }

    @Test
    void addsStoredAmounts() {
        final FlowSnapshotData data = new FlowSnapshotData();
        data.recordChange(iron, 5);
        data.recordChange(gold, -5);
        tick(data, 20);

        final FlowSummary.TypeFlow items = summarize(data, FlowWindow.HOUR).withStored(resource -> resource.equals(gold) ? 7 : 3).types().getFirst();

        assertEquals(3, items.gaining().getFirst().stored());
        assertEquals(7, items.losing().getFirst().stored());
    }

    @Test
    void emptyHistoryHasNoFrames() {
        final FlowSummary summary = summarize(new FlowSnapshotData(), FlowWindow.DAY);

        assertEquals(0, summary.frames());
        assertEquals(List.of(), summary.types());
    }

    @Test
    void survivesTheNetwork() {
        final FlowSnapshotData data = new FlowSnapshotData();
        data.recordChange(iron, 64);
        data.recordChange(gold, -12);
        data.recordChange(water, -500);
        tick(data, 20 * 70);
        data.recordChange(iron, 3);
        tick(data, 20);
        final RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));

        for (final FlowWindow window : FlowWindow.values()) {
            final FlowSummary summary = summarize(data, window).withStored(_ -> 1234);
            FlowSummary.STREAM_CODEC.encode(buffer, summary);
            assertEquals(summary, FlowSummary.STREAM_CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        }
    }

    private static FlowSummary summarize(final FlowSnapshotData data, final FlowWindow window) {
        return data.getSummary(window, Runnable::run).join();
    }

    private static void tick(final FlowSnapshotData data, final int ticks) {
        for (int i = 0; i < ticks; i++) {
            data.tick();
        }
    }
}
