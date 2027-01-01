package com.framewright.client;

import java.util.List;

import com.framewright.CoverEntity;
import com.framewright.Flags;
import com.framewright.Net;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

/** Sixteen pictures for a flag or banner, and the colour to paint them in. Every click shows on the flag at once. */
public class PictureScreen extends Screen {
    private static final int WIDE = 232;
    private static final int TALL = 212;
    private static final int CELL = 26;
    private static final int PICTURES_Y = 24;
    private static final int COLOURS_Y = 104;
    private static final int GOLD = 0xFFFFD83D;
    private static final int LINE = 0xFF8A7A5C;

    private final CoverEntity flag;
    private int picture;
    private int ink;

    private PictureScreen(CoverEntity flag) {
        super(Component.translatable("gui.framewright.picture"));
        this.flag = flag;
        picture = Math.min(flag.look().picture(), Flags.Pictured.PICTURES.size());
        ink = flag.look().ink();
    }

    public static void open(CoverEntity flag) {
        Minecraft.getInstance().setScreen(new PictureScreen(flag));
    }

    private int left() {
        return (width - WIDE) / 2;
    }

    private int top() {
        return Math.max(0, (height - TALL) / 2);
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.translatable("gui.framewright.picture.none"), b -> choose(0, ink)).bounds(left() + 12, top() + 186, 100, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(left() + WIDE - 112, top() + 186, 100, 20).build());
    }

    private void choose(int newPicture, int newInk) {
        picture = newPicture;
        ink = newInk;
        Net.send(new Net.Painted(flag.getBlockPos(), picture, ink));
    }

    @Override
    public void tick() {
        if (flag.isRemoved() || minecraft.player == null || !minecraft.player.isAlive()) {
            onClose();
        }
    }

    /** The cell of a block of eight by two, or -1. */
    private int at(double x, double y, int from) {
        int dx = (int) Math.floor((x - left() - 12) / CELL);
        int dy = (int) Math.floor((y - top() - from) / CELL);
        return dx >= 0 && dx < 8 && dy >= 0 && dy < 2 ? dy * 8 + dx : -1;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int one = at(x, y, PICTURES_Y);
        int colour = at(x, y, COLOURS_Y);
        if (one >= 0) {
            choose(one + 1, ink);
        } else if (colour >= 0) {
            choose(picture, colour);
        } else {
            return super.mouseClicked(x, y, button);
        }
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
        return true;
    }

    /** What an ink looks like on cloth of the flag's own colour. */
    private int cloth() {
        int dye = flag.look().dye();
        float[] by = dye < 0 ? new float[] {0.93F, 0.92F, 0.88F} : DyeColor.byId(dye).getTextureDiffuseColors();
        return solid(by);
    }

    private static int solid(float[] by) {
        return 0xFF000000 | (int) (by[0] * 255) << 16 | (int) (by[1] * 255) << 8 | (int) (by[2] * 255);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        int x = left();
        int y = top();
        g.fill(x, y, x + WIDE, y + TALL, LINE);
        g.fill(x + 1, y + 1, x + WIDE - 1, y + TALL - 1, 0xFF16130F);
        g.drawCenteredString(font, title, width / 2, y + 9, GOLD);
        g.drawString(font, Component.translatable("gui.framewright.picture.colour"), x + 12, y + COLOURS_Y - 13, 0xFFFFFFFF, false);
        g.drawString(font, Component.translatable("gui.framewright.picture.hint"), x + 12, y + 163, 0xFFD8CFBC, false);
        List<String> names = Flags.Pictured.PICTURES;
        int over = at(mouseX, mouseY, PICTURES_Y);
        int overColour = at(mouseX, mouseY, COLOURS_Y);
        float[] by = DyeColor.byId(ink).getTextureDiffuseColors();
        for (int i = 0; i < 16; i++) {
            int cx = x + 12 + i % 8 * CELL;
            int cy = y + PICTURES_Y + i / 8 * CELL;
            int thick = i + 1 == picture ? 2 : 1;
            g.fill(cx, cy, cx + CELL - 2, cy + CELL - 2, i + 1 == picture ? GOLD : i == over ? 0xFFFFFFFF : LINE);
            g.fill(cx + thick, cy + thick, cx + CELL - 2 - thick, cy + CELL - 2 - thick, cloth());
            g.blit(cx + 4, cy + 4, 0, 16, 16, CoverModel.sprite("picture/" + names.get(i)), by[0], by[1], by[2], 1);
            cy = y + COLOURS_Y + i / 8 * CELL;
            thick = i == ink ? 3 : 1;
            g.fill(cx, cy, cx + CELL - 2, cy + CELL - 2, i == ink ? GOLD : i == overColour ? 0xFFFFFFFF : LINE);
            g.fill(cx + thick, cy + thick, cx + CELL - 2 - thick, cy + CELL - 2 - thick, solid(DyeColor.byId(i).getTextureDiffuseColors()));
        }
        super.render(g, mouseX, mouseY, partial);
        if (over >= 0) {
            g.renderTooltip(font, Component.translatable("gui.framewright.picture." + names.get(over)), mouseX, mouseY);
        } else if (overColour >= 0) {
            g.renderTooltip(font, Component.translatable("color.minecraft." + DyeColor.byId(overColour).getName()), mouseX, mouseY);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
