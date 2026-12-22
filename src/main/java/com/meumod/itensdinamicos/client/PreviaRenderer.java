package com.meumod.itensdinamicos.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Desenha a previa 3D do editor. */
public final class PreviaRenderer extends PictureInPictureRenderer<PreviaEstado> {
    public PreviaRenderer(MultiBufferSource.BufferSource buffers) {
        super(buffers);
    }

    @Override
    public Class<PreviaEstado> getRenderStateClass() {
        return PreviaEstado.class;
    }

    @Override
    protected float getTranslateY(int altura, int escalaGui) {
        return altura / 2F;
    }

    @Override
    protected void renderToTexture(PreviaEstado estado, PoseStack pose) {
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_FLAT);
        FeatureRenderDispatcher desenho = mc.gameRenderer.getFeatureRenderDispatcher();
        estado.partes().forEach((textura, quads) -> desenho.getSubmitNodeStorage().submitCustomGeometry(
                pose, RenderTypes.entityCutoutNoCull(textura), (p, saida) -> {
                    for (float[] q : quads) {
                        for (int i = 0; i < 24; i += 6) {
                            int cinza = (int) (255 * q[i + 5]);
                            saida.addVertex(p, q[i], q[i + 1], q[i + 2])
                                    .setColor(0xFF000000 | cinza << 16 | cinza << 8 | cinza)
                                    .setUv(q[i + 3], q[i + 4])
                                    .setOverlay(OverlayTexture.NO_OVERLAY)
                                    .setLight(LightTexture.FULL_BRIGHT)
                                    .setNormal(p, 0, -1, 0);
                        }
                    }
                }));
        desenho.renderAllFeatures();
    }

    @Override
    protected String getTextureLabel() {
        return "itensdinamicos previa";
    }
}
