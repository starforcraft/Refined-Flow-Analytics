package com.ultramega.refinedflowanalytics.screen.components;

import com.refinedmods.refinedstorage.common.api.networking.NetworkNodeDetailsViewport;

import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A button on a page of the Network Monitor, which scrolls along with the page.
 */
public abstract class AbstractFlowPageButton extends AbstractButton implements FlowPageElement {
    @Nullable
    private NetworkNodeDetailsViewport viewport;

    protected AbstractFlowPageButton(final int width, final int height, final Component message) {
        super(0, 0, width, height, message);
        this.visible = false;
    }

    @Override
    public void place(final NetworkNodeDetailsViewport newViewport, final int x, final int y) {
        this.viewport = newViewport;
        this.setPosition(x, y);
        this.visible = newViewport.isVisible(y, this.getHeight());
    }

    @Override
    public boolean isMouseOver(final double mouseX, final double mouseY) {
        // The part that is scrolled out of view must not be clickable
        return this.viewport != null && mouseY >= this.viewport.top() && mouseY < this.viewport.bottom() && super.isMouseOver(mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(final KeyEvent event) {
        // The Network Monitor passes keys to all widgets of the page, not just to the focused one
        // TODO Remove once https://github.com/refinedmods/refinedstorage2/commit/4ad1cc62f44da37f9f31d70a7a7f0729da0bf696 is released
        return this.isFocused() && super.keyPressed(event);
    }

    @Override
    protected void updateWidgetNarration(final NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
