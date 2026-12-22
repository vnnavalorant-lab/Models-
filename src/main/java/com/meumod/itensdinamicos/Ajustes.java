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

    /** Situacoes com ajuste proprio. A terceira pessoa e o padrao das outras. */
    public static final int TERCEIRA = 0, PRIMEIRA = 1, INVENTARIO = 2, CHAO = 3;
    private static final String[] SUFIXOS = {"", "#primeira", "#inventario", "#chao"};

    public record Conjunto(Ajuste terceira, Ajuste primeira, Ajuste inventario, Ajuste chao) {}

    public static String chave(String nome, int situacao) {
        return nome + SUFIXOS[situacao];
    }

    public static Ajuste obter(String nome, int situacao) {
        Ajuste proprio = MAPA.get(chave(nome, situacao));
        return proprio != null ? proprio : obter(nome);
    }

    public static Conjunto conjunto(String nome) {
        return new Conjunto(obter(nome), obter(nome, PRIMEIRA), obter(nome, INVENTARIO), obter(nome, CHAO));
    }

    /** O valor gravado nessa chave, ou null se ela segue o padrao. */
    public static Ajuste proprio(String chave) {
        return MAPA.get(chave);
    }

    public static Ajuste obter(String nome) {
        return MAPA.getOrDefault(nome, PADRAO);
    }

    /** Muda so em memoria; use salvar() para gravar. */
    public static void definir(String nome, Ajuste ajuste) {
        if (ajuste == null) MAPA.remove(nome);
        else MAPA.put(nome, ajuste);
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
