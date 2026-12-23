package com.ultramega.refinedflowanalytics.block.network;

import com.ultramega.refinedflowanalytics.Platform;
import com.ultramega.refinedflowanalytics.network.FlowHistoryNode;
import com.ultramega.refinedflowanalytics.registry.ModNetworkNodeTypes;

public class FlowMonitorNetworkNode extends FlowHistoryNode {
    public FlowMonitorNetworkNode() {
        super(ModNetworkNodeTypes.FLOW_MONITOR, Platform.getServerConfig().getFlowMonitorEnergyUsage());
    }
}
