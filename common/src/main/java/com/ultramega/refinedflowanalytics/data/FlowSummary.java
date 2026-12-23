package com.ultramega.refinedflowanalytics.data;

import com.ultramega.refinedflowanalytics.resource.ResourceChangeKey;

import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.api.support.resource.ResourceType;
import com.refinedmods.refinedstorage.common.support.resource.ResourceCodecs;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.stream.Stream;

import com.google.common.math.LongMath;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The recent flow of a whole network. Amounts of different resource types can't be added together, so there are totals for each type.
 *
 * @param recording     whether an active flow block is recording the network
 * @param window        the time span that was asked for
 * @param recordedTicks the ticks that the amounts cover, which is less than the window if the recording started recently
 * @param newestTicks   the ticks that the newest frame covers, because it is still being filled
 * @param types         the resource types that had flow, in the order of the resource type registry
 */
public record FlowSummary(boolean recording, FlowWindow window, int recordedTicks, int newestTicks, List<TypeFlow> types) {
    public static final int MAX_RESOURCES = 5;

    public static final StreamCodec<RegistryFriendlyByteBuf, FlowSummary> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, FlowSummary::recording,
        FlowWindow.STREAM_CODEC, FlowSummary::window,
        ByteBufCodecs.VAR_INT, FlowSummary::recordedTicks,
        ByteBufCodecs.VAR_INT, FlowSummary::newestTicks,
        TypeFlow.STREAM_CODEC.apply(ByteBufCodecs.list()), FlowSummary::types,
        FlowSummary::new
    );

    public static FlowSummary notRecording(final FlowWindow window) {
        return new FlowSummary(false, window, 0, 0, List.of());
    }

    /**
     * Only reads its parameters, so this can run on another thread. The stored amounts are 0 until {@link #withStored} fills them in.
     */
    static FlowSummary of(final SparseSnapshotHistory.Recent<ResourceChangeKey> recent, final FlowWindow window, final int ticksPerInterval) {
        final Map<ResourceType, Totals> types = new HashMap<>();
        final Map<PlatformResourceKey, Totals> resources = new HashMap<>();
        recent.forEach((frame, changes) -> changes.forEach((key, amount) -> {
            final PlatformResourceKey resource = key.resourceKey();
            types.computeIfAbsent(resource.getResourceType(), _ -> new Totals(recent.frames())).add(frame, key.sign(), amount);
            // Only the resources that end up in the summary need frames
            resources.computeIfAbsent(resource, _ -> new Totals(1)).add(0, key.sign(), amount);
        }));

        final Map<ResourceType, List<Map.Entry<PlatformResourceKey, Totals>>> gaining = new HashMap<>();
        final Map<ResourceType, List<Map.Entry<PlatformResourceKey, Totals>>> losing = new HashMap<>();
        for (final ResourceType type : types.keySet()) {
            gaining.put(type, top(resources, type, net -> net > 0));
            losing.put(type, top(resources, type, net -> net < 0));
        }
        final Map<PlatformResourceKey, Totals> shown = new HashMap<>();
        Stream.concat(gaining.values().stream(), losing.values().stream()).flatMap(List::stream)
            .forEach(entry -> shown.put(entry.getKey(), new Totals(recent.frames())));
        recent.forEach((frame, changes) -> changes.forEach((key, amount) -> {
            final Totals totals = shown.get(key.resourceKey());
            if (totals != null) {
                totals.add(frame, key.sign(), amount);
            }
        }));

        final Function<Map.Entry<PlatformResourceKey, Totals>, ResourceFlow> toFlow =
            entry -> new ResourceFlow(entry.getKey(), shown.get(entry.getKey()).toSeries(), 0);
        return new FlowSummary(true, window, recent.intervals() * ticksPerInterval, recent.newestIntervals() * ticksPerInterval,
            RefinedStorageApi.INSTANCE.getResourceTypeRegistry().getAll().stream()
                .filter(types::containsKey)
                .map(type -> new TypeFlow(
                    resources.keySet().stream().filter(resource -> resource.getResourceType() == type).findFirst().orElseThrow(),
                    types.get(type).toSeries(),
                    gaining.get(type).stream().map(toFlow).toList(),
                    losing.get(type).stream().map(toFlow).toList()))
                .toList());
    }

    private static List<Map.Entry<PlatformResourceKey, Totals>> top(final Map<PlatformResourceKey, Totals> resources,
                                                                    final ResourceType type,
                                                                    final Predicate<Long> direction) {
        return resources.entrySet().stream()
            .filter(entry -> entry.getKey().getResourceType() == type && direction.test(entry.getValue().net()))
            // The name keeps resources with the same flow from swapping places on every update
            .sorted(Comparator.<Map.Entry<PlatformResourceKey, Totals>>comparingLong(entry -> -Math.abs(entry.getValue().net()))
                .thenComparing(entry -> entry.getKey().toString()))
            .limit(MAX_RESOURCES)
            .toList();
    }

    public FlowSummary withStored(final ToLongFunction<PlatformResourceKey> stored) {
        return new FlowSummary(this.recording, this.window, this.recordedTicks, this.newestTicks,
            this.types.stream().map(type -> type.withStored(stored)).toList());
    }

    public int frames() {
        return this.recordedTicks == 0
            ? 0
            : 1 + Math.ceilDiv(this.recordedTicks - this.newestTicks, this.window.getFrameTicks());
    }

    /**
     * @param frame the index of a frame, where 0 is the oldest one
     * @return the ticks that the frame covers, only the oldest and the newest one can be incomplete
     */
    public int ticksOf(final int frame) {
        final int newest = this.frames() - 1;
        if (frame == newest) {
            return this.newestTicks;
        }
        return Math.min(this.window.getFrameTicks(), this.recordedTicks - this.newestTicks - (newest - 1 - frame) * this.window.getFrameTicks());
    }

    /**
     * @param example any resource of the type, used to find out how to show the type and its amounts
     * @param total   the flow of all resources of the type
     * @param gaining the resources with the highest net inflow
     * @param losing  the resources with the highest net outflow
     */
    public record TypeFlow(PlatformResourceKey example, Series total, List<ResourceFlow> gaining, List<ResourceFlow> losing) {
        private static final StreamCodec<RegistryFriendlyByteBuf, TypeFlow> STREAM_CODEC = StreamCodec.composite(
            ResourceCodecs.STREAM_CODEC, TypeFlow::example,
            Series.STREAM_CODEC, TypeFlow::total,
            ResourceFlow.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_RESOURCES)), TypeFlow::gaining,
            ResourceFlow.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_RESOURCES)), TypeFlow::losing,
            TypeFlow::new
        );

        private TypeFlow withStored(final ToLongFunction<PlatformResourceKey> stored) {
            final Function<ResourceFlow, ResourceFlow> fill =
                flow -> new ResourceFlow(flow.resource(), flow.series(), stored.applyAsLong(flow.resource()));
            return new TypeFlow(this.example, this.total, this.gaining.stream().map(fill).toList(), this.losing.stream().map(fill).toList());
        }
    }

    public record ResourceFlow(PlatformResourceKey resource, Series series, long stored) {
        private static final StreamCodec<RegistryFriendlyByteBuf, ResourceFlow> STREAM_CODEC = StreamCodec.composite(
            ResourceCodecs.STREAM_CODEC, ResourceFlow::resource,
            Series.STREAM_CODEC, ResourceFlow::series,
            ByteBufCodecs.VAR_LONG, ResourceFlow::stored,
            ResourceFlow::new
        );
    }

    /**
     * The positive amounts that entered and left storage in each frame, from old to new.
     */
    public record Series(List<Long> inflow, List<Long> outflow) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Series> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(FlowWindow.FRAMES)), Series::inflow,
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(FlowWindow.FRAMES)), Series::outflow,
            Series::new
        );

        public long totalInflow() {
            return this.inflow.stream().reduce(0L, LongMath::saturatedAdd);
        }

        public long totalOutflow() {
            return this.outflow.stream().reduce(0L, LongMath::saturatedAdd);
        }

        public long net() {
            return this.totalInflow() - this.totalOutflow();
        }
    }

    private static final class Totals {
        private final long[] inflow;
        private final long[] outflow;

        private Totals(final int frames) {
            this.inflow = new long[frames];
            this.outflow = new long[frames];
        }

        private void add(final int frame, final short sign, final long amount) {
            final long[] target = sign > 0 ? this.inflow : this.outflow;
            target[frame] = LongMath.saturatedAdd(target[frame], Math.abs(Math.max(amount, -Long.MAX_VALUE)));
        }

        private long net() {
            return this.inflow[0] - this.outflow[0];
        }

        private Series toSeries() {
            return new Series(Arrays.stream(this.inflow).boxed().toList(), Arrays.stream(this.outflow).boxed().toList());
        }
    }
}
