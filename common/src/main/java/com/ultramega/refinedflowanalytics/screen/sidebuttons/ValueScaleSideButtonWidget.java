package com.ultramega.refinedflowanalytics.screen.sidebuttons;

import com.ultramega.refinedflowanalytics.container.FlowGridContainerMenu;

import com.refinedmods.refinedstorage.common.support.containermenu.ClientProperty;

import static com.ultramega.refinedflowanalytics.block.entity.FlowMonitorBlockEntity.VALUE_SCALE_TAG;

public final class ValueScaleSideButtonWidget extends FlowSideButtonWidget<ValueScale> {
    public ValueScaleSideButtonWidget(final ClientProperty<ValueScale> property) {
        super(VALUE_SCALE_TAG, property::getValue, property::setValue, ValueScale::next, null, ValueScale::getSprite);
    }

    public ValueScaleSideButtonWidget(final FlowGridContainerMenu menu) {
        super(VALUE_SCALE_TAG, menu::getValueScale, menu::setValueScale, ValueScale::next, null, ValueScale::getSprite);
    }
}
