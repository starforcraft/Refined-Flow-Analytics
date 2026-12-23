package com.ultramega.refinedflowanalytics.network;

import com.ultramega.refinedflowanalytics.container.FlowGridContainerMenu;
import com.ultramega.refinedflowanalytics.data.FlowSummary;
import com.ultramega.refinedflowanalytics.data.FlowWindow;
import com.ultramega.refinedflowanalytics.service.SnapshotService;

import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.common.Platform;
import com.refinedmods.refinedstorage.common.api.networking.NetworkMonitorMenu;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import com.mojang.logging.LogUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import static com.ultramega.refinedflowanalytics.util.RefinedFlowAnalyticsIdentifierUtil.createFlowAnalyticsIdentifier;

public record MenuStateUpdateMessage(int containerId, long requestId, MenuState state) implements CustomPacketPayload {
    public static final Type<MenuStateUpdateMessage> TYPE = new Type<>(createFlowAnalyticsIdentifier("guistate_update"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MenuStateUpdateMessage> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, MenuStateUpdateMessage::containerId,
        ByteBufCodecs.VAR_LONG, MenuStateUpdateMessage::requestId,
        MenuState.STREAM_CODEC, MenuStateUpdateMessage::state,
        MenuStateUpdateMessage::new
    );

    private static final Logger LOGGER = LogUtils.getLogger();

    public MenuStateUpdateMessage {
        Objects.requireNonNull(state);
    }

    public void handleServer(final ServerPlayer player) {
        if (player.containerMenu.containerId != this.containerId || !player.containerMenu.stillValid(player)) {
            return;
        }
        if (this.state instanceof MenuState.SummaryRequest(var window)) {
            if (player.containerMenu instanceof NetworkMonitorMenu menu) {
                this.sendSummary(player, menu, window);
            }
            return;
        }
        if (!(player.containerMenu instanceof FlowGridContainerMenu menu)) {
            return;
        }
        switch (this.state) {
            case MenuState.SnapshotRequest request -> SnapshotService.execute(
                player.level(), menu.getX(), menu.getY(), menu.getZ(), player,
                this.requestId, request.granularity(), request.allStored());
            case MenuState.DetailedRequest request -> SnapshotService.executeDetailed(
                player.level(), menu.getX(), menu.getY(), menu.getZ(), player,
                this.requestId, request.resource(), request.granularity());
            default -> {
                // Responses are only accepted by the client
            }
        }
    }

    private void sendSummary(final ServerPlayer player, final NetworkMonitorMenu menu, final FlowWindow window) {
        menu.getNetwork()
            .map(network -> network.getComponent(FlowHistoryNetworkComponent.class).getSummary(window))
            .orElseGet(() -> CompletableFuture.completedFuture(FlowSummary.notRecording(window)))
            // Always reply, the client only sends the next request after a response
            .exceptionally(e -> {
                LOGGER.error("Could not summarize the flow of a network", e);
                return FlowSummary.notRecording(window);
            })
            .thenAcceptAsync(summary -> {
                if (player.containerMenu == menu) {
                    Platform.INSTANCE.sendPacketToClient(player,
                        new MenuStateUpdateMessage(this.containerId, this.requestId, new MenuState.Summary(addStored(summary, menu))));
                }
            }, player.level().getServer());
    }

    private static FlowSummary addStored(final FlowSummary summary, final NetworkMonitorMenu menu) {
        return menu.getNetwork()
            .map(network -> summary.withStored(network.getComponent(StorageNetworkComponent.class)::get))
            .orElse(summary);
    }

    @Override
    public Type<MenuStateUpdateMessage> type() {
        return TYPE;
    }
}
