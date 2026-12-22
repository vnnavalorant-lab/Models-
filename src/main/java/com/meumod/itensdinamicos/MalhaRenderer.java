package com.meumod.itensdinamicos;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** Desenha a malha gerada pelo Conversor, sem as restricoes dos modelos de item do jogo. */
public final class MalhaRenderer implements NoDataSpecialModelRenderer {
    /** Por textura: lista de quads com 4 vertices de (x, y, z, u, v). */
    private final Map<Identifier, List<float[]>> partes;

    private MalhaRenderer(Map<Identifier, List<float[]>> partes) {
        this.partes = partes;
    }

    @Override
    public void submit(ItemDisplayContext contexto, PoseStack pose, SubmitNodeCollector coletor,
                       int luz, int overlay, boolean brilho, int contorno) {
        partes.forEach((textura, quads) -> coletor.submitCustomGeometry(pose,
                RenderTypes.entityCutoutNoCull(textura), (p, saida) -> {
                    for (float[] q : quads) {
                        Vector3f n = new Vector3f(q[10] - q[0], q[11] - q[1], q[12] - q[2])
                                .cross(q[15] - q[5], q[16] - q[6], q[17] - q[7]);
                        if (n.lengthSquared() > 0) n.normalize();
                        for (int i = 0; i < 20; i += 5) {
                            saida.addVertex(p, q[i], q[i + 1], q[i + 2])
                                    .setColor(-1)
                                    .setUv(q[i + 3], q[i + 4])
                                    .setOverlay(overlay)
                                    .setLight(luz)
                                    .setNormal(p, n.x, n.y, n.z);
                        }
                    }
                }));
    }

    @Override
    public void getExtents(Consumer<Vector3fc> saida) {
        for (List<float[]> quads : partes.values())
            for (float[] q : quads)
                for (int i = 0; i < 20; i += 5) saida.accept(new Vector3f(q[i], q[i + 1], q[i + 2]));
    }

    private static MalhaRenderer carregar(String nome) {
        Map<Identifier, List<float[]>> partes = new LinkedHashMap<>();
        Path arquivo = FabricLoader.getInstance().getGameDir()
                .resolve("itens_dinamicos_gerado/assets/" + ItensDinamicos.ID + "/malhas/" + nome + ".json");
        try {
            JsonObject malha = JsonParser.parseString(Files.readString(arquivo)).getAsJsonObject();
            JsonArray texturas = malha.getAsJsonArray("texturas");
            for (var elemento : malha.getAsJsonArray("quads")) {
                JsonArray a = elemento.getAsJsonArray();
                float[] q = new float[20];
                for (int i = 0; i < 20; i++) q[i] = a.get(i + 1).getAsFloat();
                Identifier textura = Identifier.parse(texturas.get(a.get(0).getAsInt()).getAsString());
                partes.computeIfAbsent(textura, k -> new ArrayList<>()).add(q);
            }
        } catch (Exception e) {
            LogUtils.getLogger().error("Falha ao carregar a malha {}", nome, e);
        }
        return new MalhaRenderer(partes);
    }

    public record Unbaked(String nome) implements SpecialModelRenderer.Unbaked {
        public static final MapCodec<Unbaked> CODEC =
                Codec.STRING.fieldOf("nome").xmap(Unbaked::new, Unbaked::nome);

        @Override
        public SpecialModelRenderer<?> bake(SpecialModelRenderer.BakingContext contexto) {
            return carregar(nome);
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }
}
