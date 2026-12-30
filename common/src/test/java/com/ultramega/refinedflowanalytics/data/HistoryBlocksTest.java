package com.ultramega.refinedflowanalytics.data;

import com.ultramega.refinedflowanalytics.resource.ResourceChangeKey;

import com.refinedmods.refinedstorage.common.support.resource.ItemResource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryBlocksTest {
    private static final int HOUR = 60 * 60;
    private static final int DETAILED = 209 * 60;
    private static final int BLOCK = 6 * 60;
    private static final int WEEK = 7 * 24 * HOUR;

    @TempDir
    private Path directory;

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.run();
    }

    @Test
    void recentIntervalsStayExactAndNothingIsLost() {
        final SparseSnapshotHistory<String> merged = createMerged();
        final SparseSnapshotHistory<String> exact = new SparseSnapshotHistory<>(WEEK);
        final Random random = new Random(5);
        for (int i = 0; i < 2 * 24 * HOUR + 1234; i++) {
            final Map<String, Long> changes = random.nextInt(3) == 0 ? Map.of()
                : Map.of("iron", (long) random.nextInt(64), "coal", -1L - random.nextInt(5));
            merged.record(changes);
            exact.record(changes);
        }
        assertEquals(exact.size(), merged.size());
        assertTrue(merged.storedSize() < DETAILED + BLOCK + 2 * 24 * HOUR / BLOCK);
        for (final String key : List.of("iron", "coal")) {
            assertArrayEquals(frames(exact, key, 1, 209), frames(merged, key, 1, 209));
            assertArrayEquals(frames(exact, key, 60, 209), frames(merged, key, 60, 209));
            assertEquals(Arrays.stream(frames(exact, key, HOUR, 209)).sum(), Arrays.stream(frames(merged, key, HOUR, 209)).sum());
        }
    }

    @Test
    void constantFlowStaysConstantPerHour() {
        final SparseSnapshotHistory<String> history = createMerged();
        for (int i = 0; i < 3 * 24 * HOUR; i++) {
            history.record(Map.of("iron", 10L));
        }
        for (int step = 0; step < BLOCK; step += 7) {
            history.record(Map.of("iron", 10L));
            final long[] hours = frames(history, "iron", HOUR, 48);
            for (int i = 0; i < hours.length; i++) {
                // The hour in which the blocks begin can be off by half a block
                final int tolerance = i == hours.length - 4 ? BLOCK / 2 : 0;
                assertEquals(HOUR * 10.0, hours[i], tolerance * 10.0, "hour " + i);
            }
        }
    }

    @Test
    void idleTimeMergesAndExpiresLikeActivity() {
        final SparseSnapshotHistory<String> history = createMerged();
        for (int i = 0; i < 100; i++) {
            history.record(Map.of("iron", 1L));
        }
        history.advanceEmpty(DETAILED + BLOCK);
        assertEquals(1, history.storedSize());
        assertEquals(100, history.sumRecent(WEEK, "iron"::equals));
        history.advanceEmpty(WEEK);
        assertEquals(0, history.storedSize());
        assertEquals(WEEK, history.size());
    }

    @Test
    void savedBlocksKeepTheirBoundaries() throws IOException {
        final FlowSnapshotData uninterrupted = new FlowSnapshotData();
        FlowSnapshotData restarted = new FlowSnapshotData();
        final Path file = this.directory.resolve("history.dat");
        final var iron = new ItemResource(Items.IRON_INGOT);
        for (int i = 0; i < WEEK + 5 * HOUR; i++) {
            final Map<ResourceChangeKey, Long> changes = Map.of(FlowSnapshotData.changeKey(iron, (short) 1), 1L + i % 50);
            uninterrupted.recordSnapshot(changes);
            restarted.recordSnapshot(changes);
            if (i % (WEEK / 5) == 12_345 || i == WEEK + 4 * HOUR + 77) {
                restarted.save(file);
                FlowSnapshotData.flushPendingSaves();
                restarted = FlowSnapshotNbtReader.read(file);
            }
        }
        assertEquals(uninterrupted.getSnapshots(), restarted.getSnapshots());
        for (final int granularity : new int[]{20, 20 * 60, 20 * HOUR, 20 * 24 * HOUR}) {
            assertArrayEquals(uninterrupted.getSamples(iron, granularity, 209).inflow(), restarted.getSamples(iron, granularity, 209).inflow());
        }
        assertEquals(uninterrupted.getSummary(FlowWindow.DAY, Runnable::run).join().types().getFirst().total().totalInflow(),
            restarted.getSummary(FlowWindow.DAY, Runnable::run).join().types().getFirst().total().totalInflow());
    }

    @Test
    void lookingUpOneResourceMatchesCheckingAll() {
        final FlowSnapshotData data = new FlowSnapshotData();
        final var iron = new ItemResource(Items.IRON_INGOT);
        final var coal = new ItemResource(Items.COAL);
        for (int i = 0; i < 6 * HOUR; i++) {
            final Map<ResourceChangeKey, Long> changes = new HashMap<>();
            changes.put(FlowSnapshotData.changeKey(iron, (short) 1), 3L + i % 7);
            changes.put(FlowSnapshotData.changeKey(iron, (short) -1), -1L - i % 4);
            changes.put(FlowSnapshotData.changeKey(coal, (short) -1), -9L);
            data.recordSnapshot(changes);
        }
        for (final int granularity : new int[]{20, 20 * 60, 20 * HOUR}) {
            final var direct = data.getSamples(iron, granularity, 200);
            final var checked = data.getSamples(iron::equals, granularity, 200);
            assertArrayEquals(checked.inflow(), direct.inflow());
            assertArrayEquals(checked.outflow(), direct.outflow());
        }
    }

    private static SparseSnapshotHistory<String> createMerged() {
        return new SparseSnapshotHistory<>(WEEK, DETAILED, BLOCK);
    }

    private static long[] frames(final SparseSnapshotHistory<String> history, final String key, final int size, final int limit) {
        final long[] frames = new long[history.frameCount(size, limit)];
        history.forEachRecent(size, limit, (index, changes) -> frames[index] += changes.getOrDefault(key, 0L));
        return frames;
    }
}
