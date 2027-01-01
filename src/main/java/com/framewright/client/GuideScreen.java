package com.framewright.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.joml.Matrix4f;

import com.framewright.BenchRecipe;
import com.framewright.Framewright;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/** Tabs on top, the names of the chosen tab on the left, and the page of the chosen block on the right. */
public class GuideScreen extends Screen {
    private static final int WIDE = 324;
    private static final int TALL = 226;
    private static final int TAB = 24;
    private static final int LIST_Y = 50;
    private static final int LIST_WIDE = 128;
    private static final int ROW = 13;
    private static final int ROWS = 13;
    private static final int PAGE_X = 142;
    private static final int PAGE_WIDE = WIDE - PAGE_X - 12;
    private static final int TEXT_Y = 112;
    private static final int LINES = 10;
    private static final int BACK = 0xFF16130F;
    private static final int LINE = 0xFF8A7A5C;
    private static final int WELL = 0xFF2C261E;
    private static final int GOLD = 0xFFFFD83D;
    private static final int WHITE = 0xFFFFFFFF;

    /** One page. The first ones are about no block that the bench makes, so they have no recipe. */
    private record Page(String name, ItemStack icon, BenchRecipe recipe) {
        Component title() {
            return name.equals("start") || name.equals("colony") ? Component.translatable("guide.framewright." + name + ".title") : icon.getHoverName();
        }
    }

    /** Stay as they were when the book is opened again. */
    private static String tab = "start";
    private static String chosen = "start";

    private final Screen before;
    private final Map<String, List<Page>> pages = new LinkedHashMap<>();
    private EditBox search;
    private int scroll;
    private int textScroll;

    private GuideScreen(Screen before) {
        super(Component.translatable("item.framewright.guide"));
        this.before = before;
        List<Page> first = new ArrayList<>();
        first.add(new Page("start", new ItemStack(Framewright.BLOCK.get()), null));
        first.add(new Page("bench", new ItemStack(Framewright.BENCH_ITEM.get()), null));
        first.add(new Page("hammer", new ItemStack(Framewright.HAMMER.get()), null));
        first.add(new Page("chisel", new ItemStack(Framewright.CHISEL.get()), null));
        first.add(new Page("stencil", new ItemStack(Framewright.STENCIL.get()), null));
        first.add(new Page("colony", new ItemStack(Items.FILLED_MAP), null));
        pages.put("start", first);
        for (BenchRecipe recipe : BenchRecipe.all(Minecraft.getInstance().level)) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(recipe.result().getItem());
            if (id != null && id.getNamespace().equals(Framewright.ID)) {
                pages.computeIfAbsent(recipe.group(), k -> new ArrayList<>()).add(new Page(id.getPath(), recipe.result().copyWithCount(1), recipe));
            }
        }
    }

    /** Opens it where it was left, or at the page of a block. Closing goes back to the screen given. */
    public static void open(Screen before, ItemStack about) {
        GuideScreen screen = new GuideScreen(before);
        if (about != null) {
            screen.pages.forEach((group, list) -> list.stream().filter(p -> ItemStack.isSameItem(p.icon, about)).findFirst().ifPresent(p -> {
                tab = group;
                chosen = p.name;
            }));
        }
        if (!screen.pages.containsKey(tab)) {
            tab = "start";
        }
        Minecraft.getInstance().setScreen(screen);
    }

    private int left() {
        return (width - WIDE) / 2;
    }

    private int top() {
        return Math.max(0, (height - TALL) / 2);
    }

    @Override
    protected void init() {
        String typed = search == null ? "" : search.getValue();
        int from = 8 + pages.size() * TAB + 4;
        search = new EditBox(font, left() + from, top() + 23, WIDE - from - 9, 18, Component.translatable("gui.framewright.search"));
        search.setHint(Component.translatable("gui.framewright.search").withStyle(net.minecraft.ChatFormatting.GRAY));
        search.setMaxLength(30);
        search.setValue(typed);
        search.setResponder(text -> {
            scroll = 0;
            textScroll = 0;
        });
        addRenderableWidget(search);
        int at = shown().indexOf(chosen());
        scroll = Math.max(0, Math.min(Math.max(0, shown().size() - ROWS), at - ROWS / 2));
    }

    private static String text(Page page) {
        return Component.translatable("guide.framewright." + page.name).getString();
    }

    /** What is looked for is found in names first, then in the texts. */
    private List<Page> shown() {
        String words = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (words.isEmpty()) {
            return pages.get(tab);
        }
        List<Page> names = new ArrayList<>();
        List<Page> texts = new ArrayList<>();
        for (List<Page> list : pages.values()) {
            for (Page page : list) {
                String name = page.title().getString().toLowerCase(Locale.ROOT);
                String all = name + " " + text(page).toLowerCase(Locale.ROOT);
                if (java.util.Arrays.stream(words.split(" +")).allMatch(name::contains)) {
                    names.add(page);
                } else if (java.util.Arrays.stream(words.split(" +")).allMatch(all::contains)) {
                    texts.add(page);
                }
            }
        }
        names.addAll(texts);
        return names;
    }

    private Page chosen() {
        List<Page> list = shown();
        return list.stream().filter(p -> p.name.equals(chosen)).findFirst().orElse(list.isEmpty() ? null : list.get(0));
    }

    private List<FormattedCharSequence> lines() {
        Page page = chosen();
        List<FormattedCharSequence> out = new ArrayList<>();
        if (page != null) {
            for (String part : text(page).split("\n")) {
                out.addAll(font.split(Component.literal(part), PAGE_WIDE));
            }
        }
        return out;
    }

    private static boolean in(double x, double y, int x0, int y0, int wide, int tall) {
        return x >= x0 && y >= y0 && x < x0 + wide && y < y0 + tall;
    }

    private int tabAt(double x, double y) {
        return in(x - left() - 8, y - top(), 0, 20, pages.size() * TAB, 24) ? (int) (x - left() - 8) / TAB : -1;
    }

    private Page at(double x, double y) {
        if (!in(x - left(), y - top(), 8, LIST_Y, LIST_WIDE, ROWS * ROW)) {
            return null;
        }
        int i = (int) (y - top() - LIST_Y) / ROW + scroll;
        List<Page> list = shown();
        return i < list.size() ? list.get(i) : null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int t = tabAt(x, y);
        Page page = at(x, y);
        if (t >= 0) {
            search.setValue("");
            search.setFocused(false);
            tab = List.copyOf(pages.keySet()).get(t);
            chosen = pages.get(tab).get(0).name;
            scroll = 0;
        } else if (page != null) {
            chosen = page.name;
        } else {
            return super.mouseClicked(x, y, button);
        }
        textScroll = 0;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double by) {
        if (x - left() < PAGE_X) {
            scroll = Math.max(0, Math.min(Math.max(0, shown().size() - ROWS), scroll - (int) Math.signum(by)));
        } else {
            textScroll = Math.max(0, Math.min(Math.max(0, lines().size() - LINES), textScroll - (int) Math.signum(by)));
        }
        return true;
    }

    /** Arrow keys go through the pages. */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int step = key == 264 ? 1 : key == 265 ? -1 : 0;
        List<Page> list = shown();
        if (step != 0 && !list.isEmpty()) {
            int to = Math.max(0, Math.min(list.size() - 1, list.indexOf(chosen()) + step));
            chosen = list.get(to).name;
            textScroll = 0;
            scroll = Math.max(Math.min(scroll, to), to - ROWS + 1);
            return true;
        }
        if (!search.isFocused() && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void tick() {
        search.tick();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(before);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void frame(GuiGraphics g, int x, int y, int wide, int tall, int line, int fill) {
        g.fill(x, y, x + wide, y + tall, line);
        g.fill(x + 1, y + 1, x + wide - 1, y + tall - 1, fill);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        int x = left();
        int y = top();
        frame(g, x, y, WIDE, TALL, LINE, BACK);
        g.drawString(font, title, x + (WIDE - font.width(title)) / 2, y + 7, GOLD, false);
        int i = 0;
        boolean searching = !search.getValue().isBlank();
        for (Map.Entry<String, List<Page>> one : pages.entrySet()) {
            boolean on = one.getKey().equals(tab) && !searching;
            frame(g, x + 8 + i * TAB, y + 20, TAB - 2, 24, on ? GOLD : tabAt(mouseX, mouseY) == i ? WHITE : LINE, on ? 0xFF4A3E22 : WELL);
            g.renderFakeItem(one.getValue().get(0).icon, x + 8 + i * TAB + 3, y + 24);
            i++;
        }
        List<Page> list = shown();
        Page now = chosen();
        Page over = at(mouseX, mouseY);
        frame(g, x + 7, y + LIST_Y - 1, LIST_WIDE + 2, ROWS * ROW + 2, LINE, WELL);
        for (i = 0; i < ROWS && i + scroll < list.size(); i++) {
            Page page = list.get(i + scroll);
            int ry = y + LIST_Y + i * ROW;
            if (page == now) {
                g.fill(x + 8, ry, x + 8 + LIST_WIDE, ry + ROW, 0xFF5A4A24);
            }
            // every name starts with the name of the mod, which says nothing here
            String name = page.title().getString().replaceFirst("^Framewright ", "");
            g.drawString(font, font.plainSubstrByWidth(name, LIST_WIDE - 8), x + 12, ry + 3, page == now ? GOLD : page == over ? 0xFFFFF3B0 : WHITE, false);
        }
        if (list.size() > ROWS) {
            int tall = ROWS * ROW;
            g.fill(x + 5 + LIST_WIDE, y + LIST_Y + tall * scroll / list.size(), x + 8 + LIST_WIDE, y + LIST_Y + tall * (scroll + ROWS) / list.size(), GOLD);
        }
        super.render(g, mouseX, mouseY, partial);
        ItemStack tip = ItemStack.EMPTY;
        if (now != null) {
            tip = page(g, now, x + PAGE_X, y, mouseX, mouseY);
        } else {
            g.drawString(font, Component.translatable("gui.framewright.nothing"), x + PAGE_X, y + LIST_Y + 4, WHITE, false);
        }
        int t = tabAt(mouseX, mouseY);
        if (t >= 0) {
            g.renderTooltip(font, Component.translatable("gui.framewright.tab." + List.copyOf(pages.keySet()).get(t)), mouseX, mouseY);
        } else if (!tip.isEmpty()) {
            g.renderTooltip(font, tip, mouseX, mouseY);
        }
    }

    /** Returns what the mouse is on, of the things it costs. */
    private ItemStack page(GuiGraphics g, Page page, int x, int y, int mouseX, int mouseY) {
        ItemStack tip = ItemStack.EMPTY;
        frame(g, x, y + LIST_Y - 1, 56, 56, LINE, WELL);
        picture(g, page.icon, x + 28, y + LIST_Y + 27);
        int line = y + LIST_Y + 1;
        for (FormattedCharSequence part : font.split(page.title(), PAGE_WIDE - 62)) {
            g.drawString(font, part, x + 62, line, GOLD, false);
            line += 10;
        }
        if (page.recipe != null) {
            int count = page.recipe.result().getCount();
            g.drawString(font, Component.translatable("gui.framewright.costs", count), x + 62, y + LIST_Y + 24, WHITE, false);
            for (int i = 0; i < page.recipe.costs().size(); i++) {
                BenchRecipe.Cost cost = page.recipe.costs().get(i);
                ItemStack[] all = cost.what().getItems();
                if (all.length > 0) {
                    ItemStack one = all[(int) (Util.getMillis() / 1000 % all.length)].copyWithCount(cost.count());
                    int cx = x + 62 + i * 22;
                    g.renderFakeItem(one, cx, y + LIST_Y + 36);
                    g.renderItemDecorations(font, one, cx, y + LIST_Y + 36);
                    if (in(mouseX, mouseY, cx, y + LIST_Y + 36, 18, 18)) {
                        tip = one;
                    }
                }
            }
        }
        List<FormattedCharSequence> lines = lines();
        for (int i = 0; i < LINES && i + textScroll < lines.size(); i++) {
            g.drawString(font, lines.get(i + textScroll), x, y + TEXT_Y + i * 11, WHITE, false);
        }
        if (lines.size() > LINES) {
            int tall = LINES * 11;
            g.fill(x + PAGE_WIDE + 3, y + TEXT_Y, x + PAGE_WIDE + 6, y + TEXT_Y + tall, WELL);
            g.fill(x + PAGE_WIDE + 3, y + TEXT_Y + tall * textScroll / lines.size(), x + PAGE_WIDE + 6, y + TEXT_Y + tall * (textScroll + LINES) / lines.size(), GOLD);
        }
        return tip;
    }

    /** Blocks turn slowly; things that are only a flat picture do not. */
    private void picture(GuiGraphics g, ItemStack stack, int x, int y) {
        boolean solid = minecraft.getItemRenderer().getModel(stack, minecraft.level, null, 0).isGui3d();
        g.pose().pushPose();
        if (solid) {
            g.pose().translate(x, y, 150);
            g.pose().mulPoseMatrix(new Matrix4f().scaling(1, -1, 1));
            g.pose().scale(28, 28, 28);
            g.pose().mulPose(Axis.XP.rotationDegrees(25));
            g.pose().mulPose(Axis.YP.rotationDegrees(Util.getMillis() / 30 % 360));
            Lighting.setupFor3DItems();
            minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, g.pose(), g.bufferSource(), minecraft.level, 0);
            g.flush();
        } else {
            g.pose().translate(x - 24, y - 24, 0);
            g.pose().scale(3, 3, 1);
            g.renderFakeItem(stack, 0, 0);
        }
        g.pose().popPose();
    }
}
