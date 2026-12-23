package com.ultramega.refinedflowanalytics.screen.components;

import com.refinedmods.refinedstorage.common.api.networking.NetworkNodeDetailsViewport;

/**
 * A widget on a page of the Network Monitor.
 */
public interface FlowPageElement {
    /**
     * Moves the widget, and hides it if that puts it outside the viewport.
     */
    void place(NetworkNodeDetailsViewport viewport, int x, int y);
}
