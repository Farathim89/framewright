package com.framewright.client;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Net;
import com.framewright.SignEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;

/** Four lines to write, and the colour of the text. Closing it in any way keeps what was written. */
public class SignScreen extends Screen {
    private static final int WIDE = 232;
    private static final int TALL = 178;
    private static final int CELL = 26;

    private final SignEntity sign;
    private final boolean back;
    private final List<EditBox> boxes = new ArrayList<>();
    private final List<String> lines;
    private DyeColor ink;

    private SignScreen(SignEntity sign, boolean back) {
        super(Component.translatable("gui.framewright.sign." + (back ? "back" : "front")));
        this.sign = sign;
        this.back = back;
        lines = new ArrayList<>(sign.text(back));
        ink = sign.ink(back);
    }

    public static void open(SignEntity sign, boolean back) {
        Minecraft.getInstance().setScreen(new SignScreen(sign, back));
    }

    private int left() {
        return (width - WIDE) / 2;
    }

    private int top() {
        return Math.max(0, (height - TALL) / 2);
    }

    @Override
    protected void init() {
        boxes.clear();
        for (int i = 0; i < SignEntity.LINES; i++) {
            int n = i;
            EditBox box = new EditBox(font, left() + 12, top() + 22 + i * 20, WIDE - 24, 17, Component.translatable("gui.framewright.sign.line", i + 1));
            box.setMaxLength(SignEntity.LONGEST);
            box.setValue(lines.get(i));
            box.setResponder(text -> lines.set(n, text));
            boxes.add(addRenderableWidget(box));
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(left() + WIDE / 2 - 50, top() + 153, 100, 20).build());
        setInitialFocus(boxes.get(0));
    }

    @Override
    public void tick() {
        boxes.forEach(EditBox::tick);
        if (sign.isRemoved() || minecraft.player == null || !minecraft.player.isAlive()) {
            onClose();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int now = boxes.indexOf(getFocused());
        int step = key == 264 || key == 257 || key == 335 ? 1 : key == 265 ? -1 : 0; // down, enter, enter of the number pad, up
        if (now >= 0 && step != 0) {
            setFocused(boxes.get(Math.floorMod(now + step, boxes.size())));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private DyeColor at(double x, double y) {
        int dx = (int) Math.floor((x - left() - 12) / CELL);
        int dy = (int) Math.floor((y - top() - 105) / 22);
        return dx >= 0 && dx < 8 && dy >= 0 && dy < 2 ? DyeColor.byId(dy * 8 + dx) : null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        DyeColor one = at(x, y);
        if (one != null) {
            ink = one;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        int x = left();
        int y = top();
        g.fill(x, y, x + WIDE, y + TALL, 0xFF8A7A5C);
        g.fill(x + 1, y + 1, x + WIDE - 1, y + TALL - 1, 0xFF16130F);
        g.drawCenteredString(font, title, width / 2, y + 8, 0xFFFFD83D);
        DyeColor over = at(mouseX, mouseY);
        for (DyeColor one : DyeColor.values()) {
            int cx = x + 12 + one.getId() % 8 * CELL;
            int cy = y + 105 + one.getId() / 8 * 22;
            int line = one == ink ? 0xFFFFD83D : one == over ? 0xFFFFFFFF : 0xFF8A7A5C;
            g.fill(cx, cy, cx + CELL - 2, cy + 20, line);
            int thick = one == ink ? 3 : 1;
            g.fill(cx + thick, cy + thick, cx + CELL - 2 - thick, cy + 20 - thick, 0xFF000000 | one.getTextColor());
        }
        super.render(g, mouseX, mouseY, partial);
        if (over != null) {
            g.renderTooltip(font, Component.translatable("color.minecraft." + over.getName()), mouseX, mouseY);
        }
    }

    @Override
    public void removed() {
        if (minecraft.getConnection() != null && !sign.isRemoved()) {
            Net.send(new Net.Written(sign.getBlockPos(), back, List.copyOf(lines), ink.getId()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
