package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.platform.NativeImage;
import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor.ABGR32;

import java.io.IOException;

/** Pack-derived variants of the active heart sheet. The source texture is never altered. */
public final class ArpeggioHearts extends SimpleTexture {
    enum Sheet {
        VANILLA("minecraft", "textures/gui/icons.png", new int[]{52, 88, 124, 178}, 0, 45),
        COLORFUL("colorfulhearts", "textures/health.png", new int[]{0, 18, 36, 54}, 0, 36),
        OVERFLOW("overflowingbars", "textures/gui/icons.png", new int[]{0}, 27, 36);

        final ResourceLocation source, marked;
        final int[] columns, rows;

        Sheet(String namespace, String path, int[] columns, int... rows) {
            source = ResourceLocation.fromNamespaceAndPath(namespace, path);
            marked = SweetCharm.resource("dynamic/held_hearts_" + namespace);
            this.columns = columns;
            this.rows = rows;
        }
    }

    // The lower part of each private copy holds a right-only, transparent overlay for stacked hearts.
    static final int RIGHT_V = 90;
    private static final ResourceLocation RIGHT = SweetCharm.resource("dynamic/held_right_hearts");
    private final Sheet sheet;
    private final boolean rightOnly;

    private ArpeggioHearts(Sheet sheet, boolean rightOnly) {
        super(sheet.source);
        this.sheet = sheet;
        this.rightOnly = rightOnly;
    }

    public static ResourceLocation mark(ResourceLocation original, boolean rightOnly) {
        return Sheet.VANILLA.source.equals(original) ? texture(Sheet.VANILLA, rightOnly) : original;
    }

    static ResourceLocation texture(Sheet sheet, boolean rightOnly) {
        var manager = Minecraft.getInstance().getTextureManager();
        ResourceLocation id = rightOnly ? RIGHT : sheet.marked;
        if (manager.getTexture(id, null) == null) manager.register(id, new ArpeggioHearts(sheet, rightOnly));
        return manager.getTexture(id, null) instanceof ArpeggioHearts ? id : sheet.source;
    }

    // SimpleTexture reopens the current resource pack on F3+T, including its blur/clamp metadata.
    @Override
    protected TextureImage getTextureImage(ResourceManager resources) {
        TextureImage source = super.getTextureImage(resources);
        try {
            NativeImage image = source.getImage();
            for (int v : sheet.rows) {
                for (int u : sheet.columns) stripe(image, u, v);
            }
        } catch (IOException ignored) {
            // SimpleTexture.load reports the original error to TextureManager.
        }
        return source;
    }

    private void stripe(NativeImage image, int u, int v) {
        int width = image.getWidth(), height = image.getHeight();
        int left = u * width / 256, right = (u + 9) * width / 256;
        int top = v * height / 256, bottom = (v + 9) * height / 256;
        int halfOffset = right - left;
        int overlayY = (v + RIGHT_V) * height / 256;
        boolean cutout = hasHalfMask(image, left, top, right, bottom);
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int pixel = image.getPixelRGBA(x, y);
                int half = image.getPixelRGBA(x + halfOffset, y);
                boolean onRight = cutout ? ABGR32.alpha(half) * 2 < ABGR32.alpha(pixel)
                        : x >= (left + right + 1) / 2;
                int column = (x - left) * 256 / width, row = (y - top) * 256 / height;
                boolean stripe = (column + row) % 4 == 2;
                int marked = tint(pixel, stripe);
                if (rightOnly) {
                    if (onRight) image.setPixelRGBA(x, y, marked);
                } else {
                    image.setPixelRGBA(x, y, marked);
                    image.setPixelRGBA(x + halfOffset, y, cutout ? tint(half, stripe) : onRight ? 0 : marked);
                    image.setPixelRGBA(x, overlayY + y - top, onRight ? marked : 0);
                }
            }
        }
    }

    private static boolean hasHalfMask(NativeImage image, int left, int top, int right, int bottom) {
        int filled = 0, missing = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int alpha = ABGR32.alpha(image.getPixelRGBA(x, y));
                if (alpha == 0) continue;
                filled++;
                if (ABGR32.alpha(image.getPixelRGBA(x + right - left, y)) * 2 < alpha) missing++;
            }
        }
        return missing * 4 >= filled && missing * 4 <= filled * 3;
    }

    private int tint(int pixel, boolean stripe) {
        if (ABGR32.alpha(pixel) == 0) return 0;
        // Colorful Hearts supplies a white alpha mask and applies the layer color at draw time.
        if (sheet == Sheet.COLORFUL) return ABGR32.color(ABGR32.alpha(pixel), stripe ? 0xFFD6EF : 0xE86AAD);
        int r = ABGR32.red(pixel), g = ABGR32.green(pixel), b = ABGR32.blue(pixel);
        float light = Math.max(r, Math.max(g, b)) / 255f;
        float luma = (.25f * r + .55f * g + .20f * b) / 255f;
        float value = Math.max(.48f, Math.min(1, .35f + .43f * light + .33f * luma));
        float shine = Math.max(0, luma - .64f) * 145;
        return ABGR32.color(ABGR32.alpha(pixel),
                channel(b, stripe ? 255 : 238, value, shine),
                channel(g, stripe ? 218 : 103, value, shine),
                channel(r, stripe ? 232 : 153, value, shine));
    }

    private static int channel(int original, int purple, float value, float shine) {
        return Math.min(255, Math.round((purple * value + shine) * .95f + original * .05f));
    }
}
