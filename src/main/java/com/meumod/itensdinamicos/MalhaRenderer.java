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
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** Desenha a malha gerada pelo Conversor, sem as restricoes dos modelos de item do jogo. */
public final class MalhaRenderer implements SpecialModelRenderer<Ajustes.Conjunto> {
    /** Por textura: lista de quads com 4 vertices de (x, y, z, u, v). */
    private final Map<Identifier, List<float[]>> partes;

    private final String nome;

    private MalhaRenderer(String nome, Map<Identifier, List<float[]>> partes) {
        this.nome = nome;
        this.partes = partes;
    }

    public Map<Identifier, List<float[]>> partes() {
        return partes;
    }

    /** O valor faz parte da chave do cache de icones, entao mudancas aparecem na hora. */
    @Override
    public Ajustes.Conjunto extractArgument(ItemStack pilha) {
        return Ajustes.conjunto(nome);
    }

    public static Quaternionf rotacao(Ajustes.Ajuste a) {
        return new Quaternionf().rotationZYX((float) Math.toRadians(a.rz()),
                (float) Math.toRadians(a.ry()), (float) Math.toRadians(a.rx()));
    }

    /** Escala e gira em torno do centro do bloco e depois move. */
    public static Vector3f aplicar(Ajustes.Ajuste a, float x, float y, float z) {
        return rotacao(a).transform(new Vector3f(x - 0.5F, y - 0.5F, z - 0.5F).mul(a.escala()))
                .add(0.5F + a.px() / 16, 0.5F + a.py() / 16, 0.5F + a.pz() / 16);
    }

    @Override
    public void submit(Ajustes.Conjunto c, ItemDisplayContext contexto, PoseStack pose, SubmitNodeCollector coletor,
                       int luz, int overlay, boolean brilho, int contorno) {
        Ajustes.Ajuste a = c == null ? Ajustes.PADRAO
                : contexto.firstPerson() ? c.primeira()
                : contexto == ItemDisplayContext.GUI ? c.inventario()
                : contexto == ItemDisplayContext.GROUND ? c.chao()
                : c.terceira();
        pose.pushPose();
        pose.translate(0.5F + a.px() / 16, 0.5F + a.py() / 16, 0.5F + a.pz() / 16);
        pose.mulPose(rotacao(a));
        pose.scale(a.escala(), a.escala(), a.escala());
        pose.translate(-0.5F, -0.5F, -0.5F);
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
        pose.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> saida) {
        for (int situacao = 0; situacao < 4; situacao++) {
            Ajustes.Ajuste a = Ajustes.obter(nome, situacao);
            for (List<float[]> quads : partes.values())
                for (float[] q : quads)
                    for (int i = 0; i < 20; i += 5) saida.accept(aplicar(a, q[i], q[i + 1], q[i + 2]));
        }
    }

    public static MalhaRenderer carregar(String nome) {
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
        return new MalhaRenderer(nome, partes);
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
