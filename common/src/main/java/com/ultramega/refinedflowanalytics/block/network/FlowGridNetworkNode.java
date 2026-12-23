package com.ultramega.refinedflowanalytics.block.network;

import com.ultramega.refinedflowanalytics.Platform;
import com.ultramega.refinedflowanalytics.network.FlowHistoryNode;
import com.ultramega.refinedflowanalytics.registry.ModNetworkNodeTypes;

public class FlowGridNetworkNode extends FlowHistoryNode {
    public FlowGridNetworkNode() {
        super(ModNetworkNodeTypes.FLOW_GRID, Platform.getServerConfig().getFlowGridEnergyUsage());
    }
}
