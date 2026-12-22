package com.meumod.itensdinamicos;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Posicao (em pixels do Blockbench), rotacao (graus) e escala de cada modelo. */
public final class Ajustes {
    public record Ajuste(float px, float py, float pz, float rx, float ry, float rz, float escala) {}

    public static final Ajuste PADRAO = new Ajuste(0, 0, 0, 0, 0, 0, 1);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, Ajuste> MAPA = new HashMap<>();

    public static Ajuste obter(String nome) {
        return MAPA.getOrDefault(nome, PADRAO);
    }

    /** Muda so em memoria; use salvar() para gravar. */
    public static void definir(String nome, Ajuste ajuste) {
        MAPA.put(nome, ajuste);
    }

    public static void carregar(Path pasta) throws IOException {
        MAPA.clear();
        Path arquivo = pasta.resolve("ajustes.json");
        if (!Files.exists(arquivo)) return;
        Map<String, Ajuste> lido = GSON.fromJson(Files.readString(arquivo),
                new TypeToken<Map<String, Ajuste>>() {}.getType());
        if (lido != null) MAPA.putAll(lido);
    }

    public static void salvar(Path pasta) throws IOException {
        Files.createDirectories(pasta);
        Files.writeString(pasta.resolve("ajustes.json"), GSON.toJson(MAPA));
    }
}
