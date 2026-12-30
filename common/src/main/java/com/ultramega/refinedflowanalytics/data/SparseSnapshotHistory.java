package com.ultramega.refinedflowanalytics.data;

import java.util.AbstractList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Iterables;
import com.google.common.collect.Iterators;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

/**
 * A bounded timeline of fixed-duration intervals. Missing entries are zero-flow intervals.
 * Intervals that are too old to be shown in detail are merged into blocks, which keeps long histories small.
 */
final class SparseSnapshotHistory<K> {
    private final int capacity;
    private final int detailedIntervals;
    private final int blockSize;
    private final Deque<Snapshot<K>> blocks = new ArrayDeque<>();
    private final Deque<Snapshot<K>> snapshots = new ArrayDeque<>();
    private long nextSequence;
    private int intervalCount;

    SparseSnapshotHistory(final int capacity) {
        this(capacity, capacity, 1);
    }

    /**
     * @param detailedIntervals how many of the newest intervals are never merged
     * @param blockSize         how many older intervals are merged into one
     */
    SparseSnapshotHistory(final int capacity, final int detailedIntervals, final int blockSize) {
        if (capacity <= 0 || detailedIntervals <= 0 || blockSize <= 0) {
            throw new IllegalArgumentException("History capacity, detail and block size must be positive");
        }
        this.capacity = capacity;
        this.detailedIntervals = detailedIntervals;
        this.blockSize = blockSize;
    }

    /**
     * Continues the numbering of a saved history, so that its blocks keep their boundaries.
     */
    void startAt(final long sequence) {
        if (this.intervalCount > 0) {
            throw new IllegalStateException("The history has already started");
        }
        this.nextSequence = sequence;
    }

    long getOldestSequence() {
        return this.nextSequence - this.intervalCount;
    }

    boolean record(final Map<K, Long> deltas) {
        if (deltas.isEmpty()) {
            return this.advanceEmpty(1);
        }
        final Map<K, Long> nonzero = new Object2LongOpenHashMap<>(deltas.size());
        deltas.forEach((key, value) -> {
            if (value != 0) {
                nonzero.put(key, value);
            }
        });
        return this.recordOwned(nonzero);
    }

    /** Takes ownership of a private map of nonzero changes so saves and forks can safely share it. */
    boolean recordOwned(final Map<K, Long> nonzero) {
        if (nonzero.isEmpty()) {
            return this.advanceEmpty(1);
        }
        this.snapshots.addLast(new Snapshot<>(this.nextSequence, nonzero.size() == 1 ? Map.copyOf(nonzero) : Collections.unmodifiableMap(nonzero)));
        this.nextSequence++;
        this.intervalCount = (int) Math.min(this.capacity, (long) this.intervalCount + 1);
        this.removeExpired();
        this.mergeOld();
        return true;
    }

    boolean advanceEmpty(final int intervals) {
        if (intervals < 0) {
            throw new IllegalArgumentException("Interval count must not be negative");
        }
        // A full window of zeros stays identical when another idle interval elapses.
        final boolean changed = intervals > 0 && (this.intervalCount < this.capacity || this.storedSize() > 0);
        this.nextSequence += intervals;
        this.intervalCount = (int) Math.min(this.capacity, (long) this.intervalCount + intervals);
        this.removeExpired();
        this.mergeOld();
        return changed;
    }

    boolean trimToLast(final int max) {
        if (max < 0) {
            throw new IllegalArgumentException("Retention must not be negative");
        }
        if (this.intervalCount <= max) {
            return false;
        }
        this.intervalCount = max;
        this.removeExpired();
        return true;
    }

    private void removeExpired() {
        final long oldest = this.getOldestSequence();
        removeBefore(this.blocks, oldest);
        removeBefore(this.snapshots, oldest);
    }

    private static <K> void removeBefore(final Deque<Snapshot<K>> snapshots, final long oldest) {
        while (!snapshots.isEmpty() && snapshots.getFirst().sequence() < oldest) {
            snapshots.removeFirst();
        }
    }

    private void mergeOld() {
        while (!this.snapshots.isEmpty()) {
            final long block = Math.floorDiv(this.snapshots.getFirst().sequence(), (long) this.blockSize);
            final long end = (block + 1) * this.blockSize;
            if (end > this.nextSequence - this.detailedIntervals) {
                return;
            }
            final List<Snapshot<K>> old = new ArrayList<>();
            while (!this.snapshots.isEmpty() && this.snapshots.getFirst().sequence() < end) {
                old.add(this.snapshots.removeFirst());
            }
            // The middle, so that the block counts towards the frame that covers most of it
            this.blocks.addLast(old.size() == 1 ? old.getFirst() : new Snapshot<>(end - (this.blockSize + 1) / 2, merge(old)));
        }
    }

    private static <K> Map<K, Long> merge(final List<Snapshot<K>> snapshots) {
        final Object2LongOpenHashMap<K> total = new Object2LongOpenHashMap<>();
        for (final Snapshot<K> snapshot : snapshots) {
            snapshot.deltas().forEach(total::addTo);
        }
        total.trim();
        return Collections.unmodifiableMap(total);
    }

    private Iterator<Snapshot<K>> newestFirst() {
        return Iterators.concat(this.snapshots.descendingIterator(), this.blocks.descendingIterator());
    }

    int size() {
        return this.intervalCount;
    }

    void copyTo(final SparseSnapshotHistory<K> target) {
        target.blocks.clear();
        target.blocks.addAll(this.blocks);
        target.snapshots.clear();
        target.snapshots.addAll(this.snapshots);
        target.nextSequence = this.nextSequence;
        target.intervalCount = this.intervalCount;
    }

    int frameCount(final int intervalsPerFrame, final int limit) {
        if (intervalsPerFrame <= 0 || limit <= 0) {
            throw new IllegalArgumentException("Frame size and limit must be positive");
        }
        return (int) Math.min(limit, ((long) this.intervalCount + intervalsPerFrame - 1) / intervalsPerFrame);
    }

    void forEachRecent(final int intervalsPerFrame, final int limit, final BiConsumer<Integer, Map<K, Long>> consumer) {
        final int frames = this.frameCount(intervalsPerFrame, limit);
        final var iterator = this.newestFirst();
        while (iterator.hasNext()) {
            final Snapshot<K> snapshot = iterator.next();
            final long fromNewest = (this.nextSequence - 1 - snapshot.sequence()) / intervalsPerFrame;
            if (fromNewest >= frames) {
                break;
            }
            consumer.accept(frames - 1 - (int) fromNewest, snapshot.deltas());
        }
    }

    /**
     * Copies the newest intervals, divided into frames. The start of a frame stays the same while new intervals are recorded,
     * so the amounts of finished frames don't change. The newest frame is incomplete until enough intervals are recorded.
     */
    Recent<K> recent(final int intervalsPerFrame, final int maxFrames) {
        final int newest = Math.min(this.intervalCount, (int) Math.floorMod(this.nextSequence - 1, (long) intervalsPerFrame) + 1);
        final int intervals = (int) Math.min(this.intervalCount, newest + (maxFrames - 1L) * intervalsPerFrame);
        final List<Snapshot<K>> newestFirst = new ArrayList<>();
        final var iterator = this.newestFirst();
        while (iterator.hasNext()) {
            final Snapshot<K> snapshot = iterator.next();
            if (this.nextSequence - snapshot.sequence() > intervals) {
                break;
            }
            newestFirst.add(snapshot);
        }
        return new Recent<>(newestFirst, this.nextSequence, intervals, newest, intervalsPerFrame);
    }

    long sumRecent(final int intervals, final Predicate<K> matches) {
        final long[] total = {0};
        this.forEachRecent(intervals, 1, (_, changes) -> changes.forEach((key, amount) -> {
            if (matches.test(key)) {
                total[0] += amount;
            }
        }));
        return total[0];
    }

    void forEachStored(final BiConsumer<Integer, Map<K, Long>> consumer) {
        this.forEachStoredChecked(consumer::accept);
    }

    int storedSize() {
        return this.blocks.size() + this.snapshots.size();
    }

    <E extends Exception> void forEachStoredChecked(final StoredConsumer<K, E> consumer) throws E {
        final long oldest = this.getOldestSequence();
        for (final Snapshot<K> snapshot : Iterables.concat(this.blocks, this.snapshots)) {
            consumer.accept((int) (snapshot.sequence() - oldest), snapshot.deltas());
        }
    }

    /**
     * An immutable diagnostic view: zero intervals are expanded only when accessed.
     */
    List<Map<K, Long>> asList() {
        final List<Snapshot<K>> retained = ImmutableList.copyOf(Iterables.concat(this.blocks, this.snapshots));
        final int size = this.intervalCount;
        final long oldest = this.nextSequence - size;
        return new AbstractList<>() {
            @Override
            public Map<K, Long> get(final int index) {
                if (index < 0 || index >= size) {
                    throw new IndexOutOfBoundsException(index);
                }
                final long sequence = oldest + index;
                return getSnapshot(retained, sequence);
            }

            @Override
            public int size() {
                return size;
            }
        };
    }

    private static <K> Map<K, Long> getSnapshot(final List<Snapshot<K>> retained, final long sequence) {
        int low = 0;
        int high = retained.size() - 1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final Snapshot<K> snapshot = retained.get(middle);
            if (snapshot.sequence() == sequence) {
                return snapshot.deltas();
            }
            if (snapshot.sequence() < sequence) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return Map.of();
    }

    @FunctionalInterface
    interface StoredConsumer<K, E extends Exception> {
        void accept(int offset, Map<K, Long> deltas) throws E;
    }

    /**
     * An independent copy that can be read on another thread.
     */
    record Recent<K>(List<Snapshot<K>> newestFirst, long nextSequence, int intervals, int newestIntervals, int intervalsPerFrame) {
        int frames() {
            return this.intervals == 0 ? 0 : 1 + Math.ceilDiv(this.intervals - this.newestIntervals, this.intervalsPerFrame);
        }

        void forEach(final BiConsumer<Integer, Map<K, Long>> consumer) {
            final int newestFrame = this.frames() - 1;
            for (final Snapshot<K> snapshot : this.newestFirst) {
                final long age = this.nextSequence - 1 - snapshot.sequence();
                final long framesAgo = age < this.newestIntervals ? 0 : 1 + (age - this.newestIntervals) / this.intervalsPerFrame;
                consumer.accept(newestFrame - (int) framesAgo, snapshot.deltas());
            }
        }
    }

    record Snapshot<K>(long sequence, Map<K, Long> deltas) {
    }
}
