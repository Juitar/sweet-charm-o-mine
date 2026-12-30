package juitar.sweet_charm_o_mine.client.gui;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.client.ClientConfig;
import juitar.sweet_charm_o_mine.items.PocketContainer;
import juitar.sweet_charm_o_mine.items.PocketType;
import juitar.sweet_charm_o_mine.network.SwitchPocketPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;

public class PocketScreen extends AbstractContainerScreen<PocketContainer> {
    private static final ResourceLocation WIDGETS = SweetCharm.resource("textures/gui/pocket_widgets.png");
    private final ResourceLocation background;
    private final ResourceLocation halfOpen;
    private final ResourceLocation open;
    private final long openedAt = Util.getMillis();
    private final AmmoCraftingSidebar crafting;
    private final ItemStack bench = new ItemStack(Items.CRAFTING_TABLE);

    public PocketScreen(PocketContainer container, Inventory playerInventory, Component title) {
        super(container, playerInventory, title);
        var type = container.getPocketType();
        crafting = type.canCraftAmmo() ? new AmmoCraftingSidebar(container) : null;
        String metal = type.name().toLowerCase(Locale.ROOT);
        background = SweetCharm.resource("textures/gui/" + metal + "_pocket.png");
        String icon = "textures/item/bullet_pocket_" + metal;
        halfOpen = SweetCharm.resource(icon + "_half.png");
        open = SweetCharm.resource(icon + "_open.png");
        imageWidth = 176;
        imageHeight = 114 + type.getRows() * 18;
        inventoryLabelY = 22 + type.getRows() * 18;
    }

    @Override
    protected void init() {
        imageWidth = expanded() ? 180 + AmmoCraftingSidebar.WIDTH : 176;
        super.init();
        if (crafting != null) crafting.init(leftPos + 180, topPos, imageHeight);
        if (menu.hasSwitcher()) {
            int u = menu.getPocketType() == PocketType.NETHERITE ? 28 : 0;
            addRenderableWidget(new SwitchButton(leftPos + 137, topPos + 4, -1, u));
            addRenderableWidget(new SwitchButton(leftPos + 154, topPos + 4, 1, u + 14));
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(background, leftPos, topPos, 0, 0, 176, imageHeight);
        if (expanded()) crafting.draw(graphics, mouseX, mouseY);
        else if (crafting != null) graphics.renderItem(bench, toggleX(), topPos + 2);
        ResourceLocation icon = Util.getMillis() - openedAt < 125L ? halfOpen : open;
        graphics.blit(icon, leftPos + 7, topPos + 2, 0, 0, 16, 16, 16, 16);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (expanded()) crafting.tooltip(graphics, mouseX, mouseY);
        else if (onToggle(mouseX, mouseY)) graphics.renderTooltip(font, Component.translatable("screen.sweet_charm_o_mine.craft.title"), mouseX, mouseY);
    }

    private boolean expanded() {
        return crafting != null && ClientConfig.getConfigData().ammoCraftingOpen;
    }

    private int toggleX() {
        return leftPos + (menu.hasSwitcher() ? 117 : 152);
    }

    private boolean onToggle(double x, double y) {
        return crafting != null && !expanded() && x >= toggleX() && x < toggleX() + 16 && y >= topPos + 2 && y < topPos + 18;
    }

    public void reloadRecipes() {
        if (crafting != null) crafting.reload();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (expanded()) crafting.update();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && (onToggle(x, y) || expanded() && crafting.onCollapse(x, y))) {
            ClientConfig.getConfigData().ammoCraftingOpen = !expanded();
            ClientConfig.save();
            rebuildWidgets();
            return true;
        }
        if (expanded() && crafting.click(x, y, button)) return true;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        return expanded() && crafting.scroll(x, y, delta) || super.mouseScrolled(x, y, delta);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return expanded() && crafting.drag(y) || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (crafting != null) crafting.release();
        return super.mouseReleased(x, y, button);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int available = menu.hasSwitcher() ? 108 : 142;
        if (crafting != null && !expanded()) available -= 20;
        float scale = Math.max(0.8F, Math.min(1F, available / (float) Math.max(1, font.width(title))));
        var label = Language.getInstance().getVisualOrder(font.substrByWidth(title, (int) Math.ceil(available / scale)));
        graphics.pose().pushPose();
        graphics.pose().translate(26, scale < 0.9F ? 7 : 6, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, label, 0, 0, 0xFFF7E4, false);
        graphics.pose().popPose();
        graphics.drawString(font, playerInventoryTitle, 8, inventoryLabelY, 0x363744, false);
    }

    private static final class SwitchButton extends Button {
        private final int u;

        SwitchButton(int x, int y, int direction, int u) {
            super(x, y, 14, 12, Component.translatable(direction < 0 ? "spectatorMenu.previous_page"
                    : "spectatorMenu.next_page"),
                    button -> SweetCharmNetwork.CHANNEL.sendToServer(new SwitchPocketPacket(direction)),
                    DEFAULT_NARRATION);
            this.u = u;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.blit(WIDGETS, getX(), getY(), u, isHoveredOrFocused() ? 48 : 34, 14, 12, 128, 64);
        }
    }
}
