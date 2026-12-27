package com.aleks.ancientsmod.client.map;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.TextureSetup;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.Nullable;

/**
 * One textured shape in the GUI with free texture coordinates and its own texture filter.
 *
 * @param verts x, y, u, v per corner, four corners a quad, anticlockwise on screen like vanilla's
 */
record MapQuads(TextureSetup textureSetup, Matrix3x2f pose, float[] verts,
                @Nullable ScreenRect scissorArea, @Nullable ScreenRect bounds) implements SimpleGuiElementRenderState {

    private static final int SEGMENTS = 64;
    private static final float[] COS = new float[SEGMENTS + 1], SIN = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            COS[i] = (float) Math.cos(i * 2 * Math.PI / SEGMENTS);
            SIN[i] = (float) Math.sin(i * 2 * Math.PI / SEGMENTS);
        }
    }

    @Override public RenderPipeline pipeline() { return RenderPipelines.GUI_TEXTURED; }

    @Override public void setupVertices(VertexConsumer out) {
        for (int i = 0; i < verts.length; i += 4)
            out.vertex(pose, verts[i], verts[i + 1]).texture(verts[i + 2], verts[i + 3]).color(-1);
    }

    private static void add(DrawContext ctx, AbstractTexture tex, boolean smooth, boolean repeat, float[] verts,
                            int x, int y, int w, int h) {
        AddressMode mode = repeat ? AddressMode.REPEAT : AddressMode.CLAMP_TO_EDGE;
        FilterMode filter = smooth ? FilterMode.LINEAR : FilterMode.NEAREST;
        TextureSetup setup = TextureSetup.of(tex.getGlTextureView(),
                RenderSystem.getSamplerCache().get(mode, mode, filter, filter, false));
        Matrix3x2f pose = new Matrix3x2f(ctx.getMatrices());
        ScreenRect scissor = ctx.scissorStack.peekLast();
        ScreenRect box = new ScreenRect(x, y, w, h).transformEachVertex(pose);
        ctx.state.addSimpleElement(new MapQuads(setup, pose, verts, scissor,
                scissor != null ? scissor.intersection(box) : box));
    }

    /**
     * A disc of radius {@code r} around (c, c) in a c * 2 wide widget. (u, v) is the texture coordinate at
     * its centre, {@code scale} the texture coordinates per GUI px, (cos, sin) the map's turn.
     */
    static void disc(DrawContext ctx, AbstractTexture tex, boolean smooth, boolean repeat, float c, float r,
                     float u, float v, float scale, float cos, float sin) {
        add(ctx, tex, smooth, repeat, discVerts(c, r, u, v, scale, cos, sin), 0, 0, (int) Math.ceil(c * 2), (int) Math.ceil(c * 2));
    }

    static float[] discVerts(float c, float r, float u, float v, float scale, float cos, float sin) {
        float[] out = new float[SEGMENTS / 2 * 16];
        int at = 0;
        for (int i = 0; i < SEGMENTS; i += 2) {
            for (int p = -1; p <= 2; p++) {
                float dx = p < 0 ? 0 : COS[i + p] * r, dy = p < 0 ? 0 : -SIN[i + p] * r;
                out[at++] = c + dx;
                out[at++] = c + dy;
                out[at++] = u + scale * (cos * dx + sin * dy);
                out[at++] = v + scale * (-sin * dx + cos * dy);
            }
        }
        return out;
    }

    /** Cell {@code index} of a one-row atlas of {@code cells}, {@code size} GUI px wide, centred on (x, y) and turned. */
    static void sprite(DrawContext ctx, AbstractTexture atlas, int index, int cells, float x, float y, float size, float turn) {
        float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn), h = size / 2;
        float u0 = index / (float) cells, u1 = (index + 1) / (float) cells;
        float[][] corners = {{-h, -h, u0, 0}, {-h, h, u0, 1}, {h, h, u1, 1}, {h, -h, u1, 0}};
        float[] verts = new float[16];
        for (int i = 0; i < 4; i++) {
            float[] p = corners[i];
            verts[i * 4] = x + p[0] * cos - p[1] * sin;
            verts[i * 4 + 1] = y + p[0] * sin + p[1] * cos;
            verts[i * 4 + 2] = p[2];
            verts[i * 4 + 3] = p[3];
        }
        int box = (int) Math.ceil(h * 1.4143f) + 1;
        add(ctx, atlas, true, false, verts, (int) Math.floor(x) - box, (int) Math.floor(y) - box, box * 2 + 1, box * 2 + 1);
    }
}
