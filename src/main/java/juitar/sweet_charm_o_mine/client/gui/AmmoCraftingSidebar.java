package juitar.sweet_charm_o_mine.client.gui;

import juitar.sweet_charm_o_mine.client.ClientConfig;
import juitar.sweet_charm_o_mine.items.AmmoCrafting;
import juitar.sweet_charm_o_mine.items.AmmoCrafting.Formula;
import juitar.sweet_charm_o_mine.items.AmmoCrafting.Material;
import juitar.sweet_charm_o_mine.items.PocketContainer;
import juitar.sweet_charm_o_mine.items.PocketType;
import juitar.sweet_charm_o_mine.network.CraftAmmoPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

final class AmmoCraftingSidebar {
    static final int WIDTH = 124;
    private static final int ROW = 19;
    private static final String KEY = "screen.sweet_charm_o_mine.craft.";
    private static final ItemStack BENCH = new ItemStack(Items.CRAFTING_TABLE);
    private final PocketContainer menu;
    private final Minecraft mc = Minecraft.getInstance();
    private final Font font = mc.font;
    private final int accent;
    private final Set<String> favorites = ClientConfig.getConfigData().favoriteAmmoRecipes;
    private final List<Formula> recipes = new ArrayList<>();
    private final Set<ResourceLocation> ready = new HashSet<>();
    private List<ItemStack> previous = List.of();
    private Formula selected;
    private int x, y, height, rows, offset, maximum;
    private boolean full, interacted, dragging;

    AmmoCraftingSidebar(PocketContainer menu) {
        this.menu = menu;
        accent = menu.getPocketType() == PocketType.DIAMOND ? 0xFF6CE1DB : 0xFFFFBD57;
    }

    void init(int x, int y, int height) {
        this.x = x;
        this.y = y;
        this.height = height;
        rows = menu.getPocketType().getRows() + 1;
        reload();
    }

    void reload() {
        if (mc.level == null) return;
        var old = selected == null ? null : selected.id();
        recipes.clear();
        recipes.addAll(AmmoCrafting.recipes(mc.level));
        selected = null;
        previous = List.of();
        update();
        if (interacted) {
            sort();
            selected = recipes.stream().filter(r -> r.id().equals(old)).findFirst()
                    .orElse(recipes.isEmpty() ? null : recipes.get(0));
        }
        offset = Mth.clamp(offset, 0, Math.max(0, recipes.size() - rows));
        preview();
    }

    private void sort() {
        recipes.sort(Comparator.comparing((Formula f) -> !favorite(f))
                .thenComparing(f -> !ready.contains(f.id()))
                .thenComparing(f -> f.output().getHoverName().getString())
                .thenComparing(Formula::id));
    }

    void update() {
        var supplies = menu.supplies();
        if (previous.size() == supplies.size()) {
            int i = 0;
            while (i < supplies.size() && ItemStack.matches(previous.get(i), supplies.get(i))) i++;
            if (i == supplies.size()) return;
        }
        previous = supplies.stream().map(ItemStack::copy).toList();
        ready.clear();
        for (Formula recipe : recipes) {
            if (AmmoCrafting.plan(recipe, previous, menu.pocketSize(), false).batches() > 0) ready.add(recipe.id());
        }
        // The first menu slot packet usually arrives after Screen.init().
        if (!interacted) {
            sort();
            selected = recipes.isEmpty() ? null : recipes.get(0);
        }
        preview();
    }

    private void preview() {
        if (selected == null) return;
        var plan = AmmoCrafting.plan(selected, previous, menu.pocketSize(), true);
        maximum = plan.batches() * selected.output().getCount();
        full = plan.full() && maximum == 0;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private boolean favorite(Formula formula) {
        return favorites.contains(formula.id().toString());
    }

    private int available(Material material) {
        int count = 0;
        for (var stack : previous) if (material.ingredient().test(stack)) count += stack.getCount();
        return count;
    }

    private ItemStack example(Material material) {
        for (var stack : previous) if (material.ingredient().test(stack)) return stack;
        var choices = material.ingredient().getItems();
        return choices[(int) ((net.minecraft.Util.getMillis() / 1200) % choices.length)];
    }

    private void label(GuiGraphics g, Component text, int left, int top, int width, int color) {
        float scale = Math.min(1F, width / (float) Math.max(1, font.width(text)));
        scale = Math.max(0.78F, scale);
        g.pose().pushPose();
        g.pose().translate(left, top + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        String name = text.getString();
        if (font.width(name) * scale > width) name = font.plainSubstrByWidth(name, (int) (width / scale) - 6) + "…";
        g.drawString(font, name, 0, 0, color, false);
        g.pose().popPose();
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h, int light, int face, int dark) {
        g.fill(x, y, x + w, y + h, dark);
        g.fill(x, y, x + w - 1, y + h - 1, light);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
    }

    private int detailY() {
        return y + 22 + ROW * rows;
    }

    private int buttonY() {
        return y + height - 25;
    }

    private record RecipeLayout(int left, int top, int columns, int step, int resultX, int centerY) {
        int ingredientX(int i) { return left + (i % columns) * step; }
        int ingredientY(int i) { return top + (i / columns) * 19; }
    }

    private RecipeLayout layout() {
        int count = selected.materials().size();
        int columns = count <= 4 ? count : (count + 1) / 2;
        int center = (detailY() + buttonY()) / 2;
        int step = columns == 5 ? 17 : 20;
        int span = (columns - 1) * step + 18;
        int gap = columns == 5 ? 11 : 17;
        int left = x + (WIDTH - span - gap - 20) / 2;
        return new RecipeLayout(left, center - (count > columns ? 18 : 9), columns, step,
                left + span + gap, center);
    }

    void draw(GuiGraphics g, int mx, int my) {
        int right = x + WIDTH;
        int bottom = y + height;
        g.fill(x + 2, y, right - 2, bottom, 0xFF1B1212);
        g.fill(x, y + 2, right, bottom - 2, 0xFF1B1212);
        bevel(g, x + 1, y + 1, WIDTH - 2, height - 2, accent, 0xFF4C291C, 0xFF281816);
        g.fill(x + 3, y + 3, right - 3, y + 19, 0xFF603622);
        g.renderItem(BENCH, x + 6, y + 2);
        label(g, tr("title"), x + 26, y + 6, 77, 0xFFFFEBD1);
        bevel(g, right - 19, y + 5, 13, 11, 0xFFE2AB72, onCollapse(mx, my) ? 0xFFA56B3D : 0xFF774630, 0xFF29180F);
        g.fill(right - 16, y + 9, right - 9, y + 11, 0xFFFFE5B5);

        int hover = rowAt(mx, my);
        for (int row = 0; row < rows; row++) {
            int index = offset + row;
            int top = y + 20 + ROW * row;
            Formula f = index < recipes.size() ? recipes.get(index) : null;
            boolean chosen = f != null && selected == f;
            boolean enabled = f != null && ready.contains(f.id());
            int face = index == hover ? 0xFF855136 : chosen ? 0xFF70412B : 0xFF492719;
            bevel(g, x + 5, top, WIDTH - 16, ROW - 1, chosen ? accent : 0xFF916045, face, chosen ? accent : 0xFF231514);
            if (f == null) continue;
            g.renderItem(f.output(), x + 8, top + 1);
            if (!enabled) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 180);
                g.fill(x + 7, top + 1, x + 25, top + 17, 0x79553123);
                g.pose().popPose();
            }
            if (favorite(f)) g.fill(x + 5, top + 1, x + 7, top + ROW - 2, 0xFFFFD35F);
            int color = enabled ? 0xFFFFF1D5 : 0xFFBCA392;
            String amount = "×" + f.output().getCount();
            int amountX = right - 15 - font.width(amount);
            label(g, f.output().getHoverName(), x + 27, top + 5, amountX - x - 29, color);
            g.drawString(font, amount, amountX, top + 5, enabled ? accent : color, false);
        }
        int track = ROW * rows - 1;
        g.fill(right - 9, y + 20, right - 5, y + 20 + track, 0xFF2B1914);
        int thumb = Math.max(9, track * rows / Math.max(rows, recipes.size()));
        int pos = y + 20 + (track - thumb) * offset / Math.max(1, recipes.size() - rows);
        g.fill(right - 9, pos, right - 5, pos + thumb, accent);

        int detail = detailY();
        bevel(g, x + 4, detail, WIDTH - 8, bottom - detail - 4, 0xFFF4E7CF, 0xFFCABDA9, 0xFF766154);
        if (selected == null) {
            label(g, tr("none"), x + 10, detail + 9, WIDTH - 20, 0xFF413131);
            return;
        }
        var layout = layout();
        for (int i = 0; i < selected.materials().size(); i++) {
            var material = selected.materials().get(i);
            int left = layout.ingredientX(i);
            int top = layout.ingredientY(i);
            boolean enough = available(material) >= material.needed();
            bevel(g, left, top, 18, 18, 0xFF564338, enough ? 0xFF907F6F : 0xFF9A5449, 0xFFFFECD5);
            var icon = example(material);
            g.renderItem(icon, left + 1, top + 1);
            if (material.needed() > 1) g.renderItemDecorations(font, icon, left + 1, top + 1, String.valueOf(material.needed()));
        }
        int result = layout.resultX(), mid = layout.centerY();
        int arrow = result - (layout.columns() == 5 ? 2 : 4);
        g.fill(arrow - 8, mid - 1, arrow - 2, mid + 2, 0xFF74583F);
        for (int i = 0; i < 4; i++) g.fill(arrow - i, mid - i, arrow - i + 1, mid + i + 1, 0xFF74583F);
        bevel(g, result, mid - 10, 20, 20, 0xFF564338, 0xFF806D59, 0xFFFFECD5);
        g.renderItem(selected.output(), result + 2, mid - 8);
        boolean enabled = maximum > 0 && menu.getCarried().isEmpty();
        boolean hoverButton = onButton(mx, my);
        int top = buttonY();
        bevel(g, x + 8, top, WIDTH - 16, 18, enabled ? 0xFFAFDE91 : 0xFFC4B8AC,
                enabled ? (hoverButton ? 0xFF538546 : 0xFF396234) : 0xFF81746B, 0xFF33291F);
        if (enabled) {
            int amount = Screen.hasShiftDown() ? maximum : selected.output().getCount();
            var action = tr("make", amount);
            label(g, action, x + (WIDTH - Math.min(98, font.width(action))) / 2, top + 5, 98, 0xFFFFFFFF);
        } else {
            var reason = tr(!menu.getCarried().isEmpty() ? "cursor" : full ? "full" : "missing");
            label(g, reason, x + (WIDTH - Math.min(98, font.width(reason))) / 2, top + 5, 98, 0xFFFFE8D7);
        }
    }

    void tooltip(GuiGraphics g, int mx, int my) {
        int i = rowAt(mx, my);
        if (i >= 0) {
            var recipe = recipes.get(i);
            var lines = new ArrayList<Component>();
            lines.add(recipe.output().getHoverName().copy().append(" ×" + recipe.output().getCount()));
            for (var m : recipe.materials()) lines.add(costLine(m));
            lines.add(tr(favorite(recipe) ? "unpin" : "pin").copy().withStyle(ChatFormatting.YELLOW));
            g.renderComponentTooltip(font, lines, mx, my);
        } else if (selected != null && onButton(mx, my)) {
            g.renderTooltip(font, tr("bulk"), mx, my);
        } else if (onCollapse(mx, my)) {
            g.renderTooltip(font, tr("collapse"), mx, my);
        } else if (selected != null) {
            var layout = layout();
            if (inside(mx, my, layout.resultX(), layout.centerY() - 10, 20, 20)) {
                g.renderTooltip(font, selected.output(), mx, my);
                return;
            }
            for (int j = 0; j < selected.materials().size(); j++) {
                if (inside(mx, my, layout.ingredientX(j), layout.ingredientY(j), 18, 18)) {
                    var m = selected.materials().get(j);
                    g.renderComponentTooltip(font, List.of(costLine(m), tr("original", m.original())), mx, my);
                    return;
                }
            }
        }
    }

    private Component costLine(Material m) {
        int have = available(m);
        return Component.literal(have + "/" + m.needed() + " ").append(example(m).getHoverName())
                .withStyle(have >= m.needed() ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private static boolean inside(double mx, double my, int left, int top, int w, int h) {
        return mx >= left && my >= top && mx < left + w && my < top + h;
    }

    private int rowAt(double mx, double my) {
        if (!inside(mx, my, x + 5, y + 20, WIDTH - 16, rows * ROW)) return -1;
        int index = offset + (int) (my - y - 20) / ROW;
        return index < recipes.size() ? index : -1;
    }

    boolean onCollapse(double mx, double my) {
        return inside(mx, my, x + WIDTH - 20, y + 3, 16, 14);
    }

    private boolean onButton(double mx, double my) {
        return inside(mx, my, x + 8, buttonY(), WIDTH - 16, 18);
    }

    boolean scroll(double mx, double my, double delta) {
        if (!inside(mx, my, x, y, WIDTH, height)) return false;
        interacted = true;
        offset = Mth.clamp(offset - (int) Math.signum(delta), 0, Math.max(0, recipes.size() - rows));
        return true;
    }

    boolean drag(double my) {
        if (!dragging) return false;
        int track = rows * ROW - 1;
        int thumb = Math.max(9, track * rows / Math.max(rows, recipes.size()));
        double position = (my - y - 20 - thumb * 0.5) / Math.max(1, track - thumb);
        offset = (int) Math.round(Mth.clamp(position, 0, 1) * Math.max(0, recipes.size() - rows));
        return true;
    }

    void release() {
        dragging = false;
    }

    boolean click(double mx, double my, int button) {
        if (!inside(mx, my, x, y, WIDTH, height)) return false;
        interacted = true;
        int index = rowAt(mx, my);
        if (index >= 0 && (button == 0 || button == 1)) {
            selected = recipes.get(index);
            if (button == 1) {
                String id = selected.id().toString();
                if (!favorites.remove(id)) favorites.add(id);
                ClientConfig.save();
                sort();
                offset = Math.min(recipes.indexOf(selected), Math.max(0, recipes.size() - rows));
            }
            preview();
        } else if (button == 0 && inside(mx, my, x + WIDTH - 10, y + 20, 8, rows * ROW)) {
            dragging = true;
            drag(my);
        } else if (button == 0 && selected != null && onButton(mx, my) && maximum > 0 && menu.getCarried().isEmpty()) {
            SweetCharmNetwork.CHANNEL.sendToServer(new CraftAmmoPacket(menu.containerId, selected.id(), Screen.hasShiftDown()));
        } else return true;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1F));
        return true;
    }
}
