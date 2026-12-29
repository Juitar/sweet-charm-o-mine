package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.resources.ResourceLocation;

/** Shared atlas reference and non-overlapping HUD positions. */
public final class CharmHudLayout {
    public static final ResourceLocation ATLAS = SweetCharm.resource("textures/gui/charm_huds.png");
    public static final int ATLAS_W = 256;
    public static final int ATLAS_H = 128;

    private CharmHudLayout() {}

    /** Place Cowboy Hat reserves to the right of the vanilla hotbar so the crosshair stays clear. */
    public static int cowboyX(int guiWidth, int totalWidth) {
        return Math.min(guiWidth / 2 + 98, guiWidth - totalWidth - 6);
    }

    public static int cowboyBottomY(int guiHeight) {
        return guiHeight - 17;
    }
}
