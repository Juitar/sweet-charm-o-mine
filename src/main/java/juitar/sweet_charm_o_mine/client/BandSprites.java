package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Matrix4f;

/** All musical accessory HUD sprites share one nearest-filtered pixel atlas and one draw call. */
final class BandSprites implements AutoCloseable {
    static final ResourceLocation ATLAS = SweetCharm.resource("textures/gui/band_hud.png");
    static final float ATLAS_W = 128.0F;
    static final float ATLAS_H = 128.0F;

    private final BufferBuilder vertices = Tesselator.getInstance().getBuilder();
    private final GuiGraphics graphics;

    BandSprites(ForgeGui gui, GuiGraphics graphics) {
        this.graphics = graphics;
        graphics.flush();
        gui.setupOverlayRenderState(true, false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, ATLAS);
        vertices.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    void at(float x, float y, float scale) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
    }

    void endPart() {
        graphics.pose().popPose();
    }

    void draw(float x, float y, float u, float v, float width, float height) {
        draw(x, y, u, v, width, height, false, 1.0F);
    }

    void draw(float x, float y, float u, float v, float width, float height, boolean mirror, float alpha) {
        drawTinted(x, y, u, v, width, height, mirror, 0xFFFFFF, alpha);
    }

    void drawTinted(float x, float y, float u, float v, float width, float height, int rgb, float alpha) {
        drawTinted(x, y, u, v, width, height, false, rgb, alpha);
    }

    void drawTinted(float x, float y, float u, float v, float width, float height,
                    boolean mirror, int rgb, float alpha) {
        if (width <= 0.0F || height <= 0.0F || alpha <= 0.004F) return;
        float u0 = (mirror ? u + width : u) / ATLAS_W;
        float u1 = (mirror ? u : u + width) / ATLAS_W;
        float v0 = v / ATLAS_H;
        float v1 = (v + height) / ATLAS_H;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp(Math.round(255.0F * alpha), 0, 255);
        Matrix4f matrix = graphics.pose().last().pose();
        vertices.vertex(matrix, x, y + height, 0).uv(u0, v1).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x + width, y + height, 0).uv(u1, v1).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x + width, y, 0).uv(u1, v0).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x, y, 0).uv(u0, v0).color(r, g, b, a).endVertex();
    }

    /** Draw a sprite scaled cleanly around its center (cx, cy) without moving the parent anchor. */
    void drawCentered(float cx, float cy, float u, float v, float width, float height,
                      float scale, int rgb, float alpha) {
        if (scale <= 0.0F || alpha <= 0.004F) return;
        float dw = width * scale;
        float dh = height * scale;
        float x = cx - dw * 0.5F;
        float y = cy - dh * 0.5F;
        float u0 = u / ATLAS_W;
        float u1 = (u + width) / ATLAS_W;
        float v0 = v / ATLAS_H;
        float v1 = (v + height) / ATLAS_H;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp(Math.round(255.0F * alpha), 0, 255);
        Matrix4f matrix = graphics.pose().last().pose();
        vertices.vertex(matrix, x, y + dh, 0).uv(u0, v1).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x + dw, y + dh, 0).uv(u1, v1).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x + dw, y, 0).uv(u1, v0).color(r, g, b, a).endVertex();
        vertices.vertex(matrix, x, y, 0).uv(u0, v0).color(r, g, b, a).endVertex();
    }

    @Override
    public void close() {
        BufferUploader.drawWithShader(vertices.end());
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }
}
