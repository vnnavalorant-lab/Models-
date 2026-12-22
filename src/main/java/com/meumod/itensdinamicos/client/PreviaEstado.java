package com.meumod.itensdinamicos.client;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Map;

/** Vertices ja projetados: (x, y, profundidade, u, v, sombra) x 4, em pixels a partir do centro. */
public record PreviaEstado(Map<Identifier, List<float[]>> partes, int x0, int y0, int x1, int y1,
                           ScreenRectangle scissorArea, ScreenRectangle bounds)
        implements PictureInPictureRenderState {
    @Override
    public float scale() {
        return 1;
    }
}
