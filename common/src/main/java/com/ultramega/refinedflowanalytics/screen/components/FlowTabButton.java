package com.ultramega.refinedflowanalytics.screen.components;

import com.refinedmods.refinedstorage.common.support.tooltip.SmallText;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

public class FlowTabButton extends AbstractFlowPageButton {
    private static final int TEXT_COLOR = 0xffffffff;
    private static final int PADDING = 4;

    private final Runnable onSelected;

    public FlowTabButton(final Component text, final Runnable onSelected) {
        super(getTextWidth(text) + PADDING * 2, getButtonHeight(), text);
        this.onSelected = onSelected;
    }

    public static int getButtonHeight() {
        return SmallText.isSmall() ? 12 : 15;
    }

    private static int getTextWidth(final Component text) {
        return (int) Math.ceil(Minecraft.getInstance().font.width(text) * SmallText.correctScale(SmallText.DEFAULT_SCALE));
    }

    public void setSelected(final boolean selected) {
        this.active = !selected;
    }

    @Override
    public Component getMessage() {
        return this.message;
    }

    @Override
    public void onPress(final InputWithModifiers input) {
        this.onSelected.run();
    }

    @Override
    protected void extractContents(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTicks) {
        this.extractDefaultSprite(graphics);
        final Font font = Minecraft.getInstance().font;
        final int textX = this.getX() + (this.getWidth() - getTextWidth(this.message)) / 2;
        final int textY = this.getY() + (SmallText.isSmall() ? 3 : 2);
        SmallText.render(graphics, font, this.message.getVisualOrderText(), textX, textY, TEXT_COLOR, true, SmallText.DEFAULT_SCALE);
    }
}
