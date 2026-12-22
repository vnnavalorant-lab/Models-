package com.meumod.itensdinamicos;

import com.google.gson.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Transforma .png e .bbmodel em um resource pack. Java puro (sem classes do Minecraft). */
public final class Conversor {
    private static final String NS = "itensdinamicos";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** nome do item -> arquivo. Se houver x.bbmodel e x.png, vale o bbmodel. */
    public static SortedMap<String, Path> listar(Path pasta) {
        SortedMap<String, Path> itens = new TreeMap<>();
        if (!Files.isDirectory(pasta)) return itens;
        try (Stream<Path> s = Files.list(pasta)) {
            s.filter(Files::isRegularFile).sorted().forEach(p -> {
                String f = p.getFileName().toString();
                String baixo = f.toLowerCase(Locale.ROOT);
                if (!baixo.endsWith(".png") && !baixo.endsWith(".bbmodel")) return;
                String nome = baixo.substring(0, baixo.lastIndexOf('.')).replaceAll("[^a-z0-9_]", "_");
                if (baixo.endsWith(".bbmodel") || !itens.containsKey(nome)) itens.put(nome, p);
            });
        } catch (IOException e) {
            return itens;
        }
        return itens;
    }

    public static List<String> gerar(Path pasta, Path saida) throws IOException {
        List<String> avisos = new ArrayList<>();
        Files.createDirectories(pasta);
        Path assets = saida.resolve("assets").resolve(NS);
        apagar(assets);
        Files.createDirectories(assets);
        escrever(saida.resolve("pack.mcmeta"),
                "{\"pack\":{\"description\":\"Itens Dinamicos\",\"min_format\":75,\"max_format\":75}}");

        // Modelo do item "cru" (sem componente item_model).
        escrever(assets.resolve("items/item.json"), definicao("minecraft:item/paper"));

        for (var entrada : listar(pasta).entrySet()) {
            String nome = entrada.getKey();
            Path arquivo = entrada.getValue();
            if (nome.equals("item")) {
                avisos.add("O nome 'item' e reservado; renomeie o arquivo.");
                continue;
            }
            try {
                if (arquivo.toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
                    Path destino = assets.resolve("textures/item/" + nome + ".png");
                    Files.createDirectories(destino.getParent());
                    Files.copy(arquivo, destino, StandardCopyOption.REPLACE_EXISTING);
                    JsonObject modelo = new JsonObject();
                    modelo.addProperty("parent", "minecraft:item/generated");
                    JsonObject tex = new JsonObject();
                    tex.addProperty("layer0", NS + ":item/" + nome);
                    modelo.add("textures", tex);
                    escrever(assets.resolve("models/item/" + nome + ".json"), GSON.toJson(modelo));
                } else {
                    converter(nome, arquivo, assets, avisos);
                    escrever(assets.resolve("items/" + nome + ".json"), definicaoMalha(nome));
                    continue;
                }
                escrever(assets.resolve("items/" + nome + ".json"), definicao(NS + ":item/" + nome));
            } catch (Exception e) {
                avisos.add(arquivo.getFileName() + ": nao foi possivel converter (" + e + ")");
            }
        }
        return avisos;
    }

    private static void converter(String nome, Path arquivo, Path assets, List<String> avisos) throws IOException {
        JsonObject bb = JsonParser.parseString(Files.readString(arquivo)).getAsJsonObject();
        JsonObject res = bb.has("resolution") ? bb.getAsJsonObject("resolution") : new JsonObject();
        double largura = num(res, "width", 16), altura = num(res, "height", 16);

        // Texturas embutidas no bbmodel.
        List<double[]> uvs = new ArrayList<>();
        JsonArray nomes = new JsonArray();
        String particula = null;
        JsonArray lista = bb.has("textures") ? bb.getAsJsonArray("textures") : new JsonArray();
        for (int i = 0; i < lista.size(); i++) {
            JsonObject t = lista.get(i).getAsJsonObject();
            double uvL = num(t, "uv_width", largura), uvA = num(t, "uv_height", altura);
            // Textura animada (quadros empilhados): mostra o primeiro quadro.
            double quadros = Math.max(1, Math.floor(num(t, "height", uvA) / num(t, "width", uvL) / (uvA / uvL)));
            uvs.add(new double[]{uvL, uvA * quadros});
            String src = t.has("source") ? t.get("source").getAsString() : "";
            String id = NS + ":textures/item/" + nome + "_" + i + ".png";
            nomes.add(id);
            if (!src.startsWith("data:image/png;base64,")) {
                avisos.add(nome + ": textura " + i + " nao esta embutida no .bbmodel");
                continue;
            }
            Path png = assets.resolve("textures/item/" + nome + "_" + i + ".png");
            Files.createDirectories(png.getParent());
            Files.write(png, Base64.getDecoder().decode(src.substring(src.indexOf(',') + 1)));
            if (particula == null) particula = NS + ":item/" + nome + "_" + i;
        }
        if (particula == null) throw new IOException("modelo sem textura embutida");

        // Java Block usa o canto do bloco como zero; os outros formatos usam o centro.
        String formato = bb.has("meta") && bb.getAsJsonObject("meta").has("model_format")
                ? bb.getAsJsonObject("meta").get("model_format").getAsString() : "java_block";
        Set<String> ignorados = new TreeSet<>();
        Geometria geo = new Geometria(bb, uvs, formato.equals("java_block") ? 0 : 8, ignorados);
        for (String tipo : ignorados) avisos.add(nome + ": elemento '" + tipo + "' nao e desenhado");
        if (geo.quads.isEmpty()) throw new IOException("modelo sem faces com textura");

        JsonObject malha = new JsonObject();
        malha.add("texturas", nomes);
        JsonArray quads = new JsonArray();
        for (Geometria.Quad q : geo.quads) {
            JsonArray a = new JsonArray();
            a.add(q.textura());
            for (double[] v : q.v()) for (double d : v) a.add((float) d);
            quads.add(a);
        }
        malha.add("quads", quads);
        escrever(assets.resolve("malhas/" + nome + ".json"), malha.toString());

        // Modelo base: fornece so a aba Display e a textura das particulas.
        JsonObject modelo = new JsonObject();
        modelo.addProperty("parent", "minecraft:block/block");
        JsonObject tex = new JsonObject();
        tex.addProperty("particle", particula);
        modelo.add("textures", tex);
        if (bb.has("display")) modelo.add("display", bb.get("display"));
        escrever(assets.resolve("models/item/" + nome + ".json"), GSON.toJson(modelo));
    }

    private static String definicaoMalha(String nome) {
        return "{\"model\":{\"type\":\"minecraft:special\",\"base\":\"" + NS + ":item/" + nome + "\","
                + "\"model\":{\"type\":\"" + NS + ":malha\",\"nome\":\"" + nome + "\"}},"
                // Sem isto o inventario corta o que passa do espaco do slot.
                + "\"oversized_in_gui\":true}";
    }

    private static String definicao(String modelo) {
        return "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + modelo + "\"}}";
    }

    private static double num(JsonObject o, String k, double padrao) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsDouble() : padrao;
    }

    private static void escrever(Path p, String texto) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, texto, StandardCharsets.UTF_8);
    }

    private static void apagar(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            for (Path x : s.sorted(Comparator.reverseOrder()).toList()) Files.delete(x);
        }
    }
}
