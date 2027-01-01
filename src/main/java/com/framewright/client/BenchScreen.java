package com.framewright.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import com.framewright.BenchMenu;
import com.framewright.BenchRecipe;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Tabs on top, the blocks of the chosen tab on the left, and what the chosen block costs on the right. */
public class BenchScreen extends AbstractContainerScreen<BenchMenu> {
    private static final int WIDE = 5;
    private static final int ROWS = 3;
    private static final int CELL = 24;
    private static final int GRID_X = 8;
    private static final int GRID_Y = 48;
    private static final int TAB = 20;
    private static final int TAB_Y = 20;
    private static final int SIDE_X = 138;
    private static final int BACK = 0xFF16130F;
    private static final int LINE = 0xFF8A7A5C;
    private static final int WELL = 0xFF2C261E;
    private static final int CAN = 0xFF2F5B2A;
    private static final int GOLD = 0xFFFFD83D;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREEN = 0xFF7DFF6B;
    private static final int RED = 0xFFFF7B6B;

    /** Stay as they were when the bench is opened again. */
    private static String tab = "";
    private static net.minecraft.resources.ResourceLocation chosen;

    private final List<String> tabs;
    private final Inventory inventory;
    private int scroll;
    private EditBox search;
    private Button one;
    private Button many;

    public BenchScreen(BenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.inventory = inventory;
        imageWidth = 248;
        imageHeight = 222;
        LinkedHashSet<String> all = new LinkedHashSet<>();
        menu.recipes.forEach(r -> all.add(r.group()));
        tabs = List.copyOf(all);
        if (!tabs.contains(tab)) {
            tab = tabs.isEmpty() ? "" : tabs.get(0);
        }
    }

    @Override
    protected void init() {
        super.init();
        String typed = search == null ? "" : search.getValue();
        int from = GRID_X + tabs.size() * TAB + 4;
        search = new EditBox(font, leftPos + from, topPos + TAB_Y + 3, imageWidth - from - 9, 18, Component.translatable("gui.framewright.search"));
        search.setHint(Component.translatable("gui.framewright.search").withStyle(net.minecraft.ChatFormatting.GRAY));
        search.setMaxLength(30);
        search.setValue(typed);
        search.setResponder(text -> scroll = 0);
        addRenderableWidget(search);
        one = addRenderableWidget(Button.builder(Component.empty(), b -> make(false)).bounds(leftPos + SIDE_X, topPos + 114, 49, 18).build());
        addRenderableWidget(Button.builder(Component.literal("?"), b -> GuideScreen.open(this, chosen() == null ? null : chosen().result())).bounds(leftPos + 5, topPos + 3, 15, 15)
            .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.framewright.explain"))).build());
        many = addRenderableWidget(Button.builder(Component.empty(), b -> make(true)).bounds(leftPos + SIDE_X + 53, topPos + 114, 49, 18).build());
        refresh();
    }

    private List<BenchRecipe> shown() {
        String words = searched();
        if (words.isEmpty()) {
            return menu.recipes.stream().filter(r -> r.group().equals(tab)).toList();
        }
        return menu.recipes.stream().filter(r -> {
            String name = r.result().getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
            return java.util.Arrays.stream(words.split(" +")).allMatch(name::contains);
        }).toList();
    }

    /** What is looked for, in all tabs at once, or nothing. */
    private String searched() {
        return search == null ? "" : search.getValue().trim().toLowerCase(java.util.Locale.ROOT);
    }

    private BenchRecipe chosen() {
        List<BenchRecipe> list = shown();
        return list.stream().filter(r -> r.id().equals(chosen)).findFirst().orElse(list.isEmpty() ? null : list.get(0));
    }

    private void make(boolean stack) {
        BenchRecipe recipe = chosen();
        if (recipe != null && recipe.times(inventory) > 0) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, BenchMenu.button(menu.recipes.indexOf(recipe), stack));
        }
    }

    /** Says on the buttons how many come out. */
    private void refresh() {
        BenchRecipe recipe = chosen();
        int times = recipe == null ? 0 : recipe.times(inventory);
        int count = recipe == null ? 0 : recipe.result().getCount();
        int most = recipe == null ? 0 : times > 1 ? Math.min(times, recipe.stack()) : recipe.stack();
        one.setMessage(Component.translatable("gui.framewright.make", count));
        many.setMessage(Component.translatable("gui.framewright.make", count * most));
        one.active = times > 0;
        many.active = times > 1 && most > 1;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        search.tick();
        refresh();
    }

    private static boolean in(double x, double y, int x0, int y0, int wide, int tall) {
        return x >= x0 && y >= y0 && x < x0 + wide && y < y0 + tall;
    }

    private BenchRecipe at(double x, double y) {
        double dx = x - leftPos - GRID_X;
        double dy = y - topPos - GRID_Y;
        if (!in(dx, dy, 0, 0, WIDE * CELL, ROWS * CELL)) {
            return null;
        }
        int i = ((int) dy / CELL + scroll) * WIDE + (int) dx / CELL;
        List<BenchRecipe> list = shown();
        return i < list.size() ? list.get(i) : null;
    }

    private int tabAt(double x, double y) {
        double dx = x - leftPos - GRID_X;
        return in(dx, y - topPos, 0, TAB_Y, tabs.size() * TAB, 24) ? (int) dx / TAB : -1;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int t = tabAt(x, y);
        BenchRecipe recipe = at(x, y);
        if (t >= 0) {
            tab = tabs.get(t);
            scroll = 0;
            search.setValue("");
            search.setFocused(false);
        } else if (recipe != null) {
            chosen = recipe.id();
            if (hasShiftDown()) {
                make(true);
            }
        } else {
            return super.mouseClicked(x, y, button);
        }
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        refresh();
        return true;
    }

    /** While typing, letters are letters and not shortcuts that close the window. */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (search.isFocused() && key != 256) { // escape
            search.keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double by) {
        int rows = (shown().size() + WIDE - 1) / WIDE;
        if (tabs.size() > 1 && in(x - leftPos, y - topPos, 0, 0, imageWidth, GRID_Y)) {
            search.setValue("");
            tab = tabs.get(Math.floorMod(tabs.indexOf(tab) - (int) Math.signum(by), tabs.size()));
            scroll = 0;
        } else {
            scroll = Math.max(0, Math.min(Math.max(0, rows - ROWS), scroll - (int) Math.signum(by)));
        }
        refresh();
        return true;
    }

    private static void frame(GuiGraphics g, int x, int y, int wide, int tall, int line, int fill) {
        g.fill(x, y, x + wide, y + tall, line);
        g.fill(x + 1, y + 1, x + wide - 1, y + tall - 1, fill);
    }

    private ItemStack icon(String group) {
        return menu.recipes.stream().filter(r -> r.group().equals(group)).findFirst().map(BenchRecipe::result).orElse(ItemStack.EMPTY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        frame(g, x, y, imageWidth, imageHeight, LINE, BACK);
        for (int i = 0; i < tabs.size(); i++) {
            boolean on = tabs.get(i).equals(tab) && searched().isEmpty();
            frame(g, x + GRID_X + i * TAB, y + TAB_Y, TAB - 2, 24, on ? GOLD : tabAt(mouseX, mouseY) == i ? WHITE : LINE, on ? 0xFF4A3E22 : WELL);
            g.renderFakeItem(icon(tabs.get(i)).copyWithCount(1), x + GRID_X + i * TAB + 1, y + TAB_Y + 4);
        }
        List<BenchRecipe> list = shown();
        BenchRecipe now = chosen();
        BenchRecipe over = at(mouseX, mouseY);
        for (int i = 0; i < WIDE * ROWS; i++) {
            int n = i + scroll * WIDE;
            int cx = x + GRID_X + i % WIDE * CELL;
            int cy = y + GRID_Y + i / WIDE * CELL;
            if (n >= list.size()) {
                g.fill(cx, cy, cx + CELL - 2, cy + CELL - 2, 0xFF1E1A15);
                continue;
            }
            BenchRecipe recipe = list.get(n);
            frame(g, cx, cy, CELL - 2, CELL - 2, recipe == now ? GOLD : recipe == over ? WHITE : LINE, recipe.times(inventory) > 0 ? CAN : WELL);
            g.renderFakeItem(recipe.result().copyWithCount(1), cx + 3, cy + 3);
            g.renderItemDecorations(font, recipe.result().copyWithCount(1), cx + 3, cy + 3);
        }
        int rows = (list.size() + WIDE - 1) / WIDE;
        if (rows > ROWS) {
            int tall = ROWS * CELL - 2;
            g.fill(x + GRID_X + WIDE * CELL, y + GRID_Y, x + GRID_X + WIDE * CELL + 3, y + GRID_Y + tall, WELL);
            g.fill(x + GRID_X + WIDE * CELL, y + GRID_Y + tall * scroll / rows, x + GRID_X + WIDE * CELL + 3, y + GRID_Y + tall * (scroll + ROWS) / rows, GOLD);
        }
        for (Slot slot : menu.slots) {
            frame(g, x + slot.x - 1, y + slot.y - 1, 18, 18, LINE, WELL);
        }
        if (now == null) {
            return;
        }
        g.renderFakeItem(now.result().copyWithCount(1), x + SIDE_X, y + GRID_Y + 2);
        int line = y + GRID_Y;
        List<FormattedCharSequence> name = font.split(now.result().getHoverName(), 82);
        for (FormattedCharSequence part : name.subList(0, Math.min(3, name.size()))) {
            g.drawString(font, part, x + SIDE_X + 20, line, WHITE, false);
            line += 9;
        }
        for (int i = 0; i < now.costs().size(); i++) {
            BenchRecipe.Cost cost = now.costs().get(i);
            int cx = x + SIDE_X + i % 2 * 53;
            int cy = y + GRID_Y + 29 + i / 2 * 18;
            int have = cost.have(inventory);
            g.renderFakeItem(pick(cost), cx, cy);
            g.drawString(font, Math.min(have, 99) + "/" + cost.count(), cx + 18, cy + 5, have >= cost.count() ? GREEN : RED, false);
        }
    }

    /** One after another, everything that will do. */
    private static ItemStack pick(BenchRecipe.Cost cost) {
        ItemStack[] all = cost.what().getItems();
        return all.length == 0 ? ItemStack.EMPTY : all[(int) (net.minecraft.Util.getMillis() / 1000 % all.length)];
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // in the middle, as other mods put buttons in the corner of the screen
        Component text = title.copy().append(": ").append(Component.translatable(searched().isEmpty() ? "gui.framewright.tab." + tab : "gui.framewright.search"));
        if (font.width(text) > imageWidth - 48) { // would run into the "?" button
            text = text.getSiblings().get(1);
        }
        g.drawString(font, text, (imageWidth - font.width(text)) / 2, 7, GOLD, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
        int t = tabAt(mouseX, mouseY);
        BenchRecipe over = at(mouseX, mouseY);
        if (t >= 0) {
            g.renderTooltip(font, Component.translatable("gui.framewright.tab." + tabs.get(t)), mouseX, mouseY);
        } else if (over != null) {
            List<Component> lines = new ArrayList<>(getTooltipFromItem(minecraft, over.result().copyWithCount(1)));
            lines.add(Component.translatable("gui.framewright.shift").withStyle(net.minecraft.ChatFormatting.YELLOW));
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        } else if (chosen() != null) {
            BenchRecipe now = chosen();
            for (int i = 0; i < now.costs().size(); i++) {
                if (in(mouseX - leftPos, mouseY - topPos, SIDE_X + i % 2 * 53, GRID_Y + 29 + i / 2 * 18, 50, 17)) {
                    g.renderTooltip(font, pick(now.costs().get(i)), mouseX, mouseY);
                }
            }
        }
    }
}
