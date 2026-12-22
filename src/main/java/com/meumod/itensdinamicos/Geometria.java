package com.meumod.itensdinamicos;

import com.google.gson.*;

import java.util.*;

/** Converte os elementos de um .bbmodel (qualquer formato) em quadrilateros. Java puro. */
final class Geometria {
    /** Cada vertice: x, y, z (em blocos), u, v (0 a 1). */
    record Quad(int textura, double[][] v) {}

    private final Map<String, JsonObject> grupos = new HashMap<>();
    /** uuid do elemento -> grupos que o contem, do mais interno ao mais externo. */
    private final Map<String, List<JsonObject>> pais = new HashMap<>();
    private final Set<String> ocultos = new HashSet<>();
    private final List<double[]> uvs;
    private final double desloca;
    final List<Quad> quads = new ArrayList<>();

    /** uvs: por textura, {largura uv, altura uv total}. */
    Geometria(JsonObject bb, List<double[]> uvs, double desloca, Set<String> ignorados) {
        this.uvs = uvs;
        this.desloca = desloca;
        if (bb.has("groups")) for (JsonElement g : bb.getAsJsonArray("groups")) {
            JsonObject o = g.getAsJsonObject();
            grupos.put(o.get("uuid").getAsString(), o);
        }
        if (bb.has("outliner")) percorrer(bb.getAsJsonArray("outliner"), new ArrayList<>(), false);
        for (JsonElement el : bb.getAsJsonArray("elements")) {
            JsonObject c = el.getAsJsonObject();
            String id = c.has("uuid") ? c.get("uuid").getAsString() : "";
            if (falso(c, "export") || ocultos.contains(id)) continue;
            String tipo = c.has("type") ? c.get("type").getAsString() : "cube";
            if (tipo.equals("cube")) cubo(c, id);
            else if (tipo.equals("mesh")) malha(c, id);
            else ignorados.add(tipo);
        }
    }

    private void percorrer(JsonArray nos, List<JsonObject> acima, boolean oculto) {
        for (JsonElement no : nos) {
            if (no.isJsonPrimitive()) {
                pais.put(no.getAsString(), acima);
                if (oculto) ocultos.add(no.getAsString());
                continue;
            }
            JsonObject o = no.getAsJsonObject();
            // Blockbench 5 guarda os dados do grupo em "groups"; versoes antigas, no proprio outliner.
            JsonObject g = new JsonObject();
            JsonObject extra = o.has("uuid") ? grupos.get(o.get("uuid").getAsString()) : null;
            if (extra != null) extra.entrySet().forEach(e -> g.add(e.getKey(), e.getValue()));
            o.entrySet().forEach(e -> g.add(e.getKey(), e.getValue()));
            List<JsonObject> cadeia = new ArrayList<>();
            cadeia.add(g);
            cadeia.addAll(acima);
            if (g.has("children")) percorrer(g.getAsJsonArray("children"), cadeia, oculto || falso(g, "export"));
        }
    }

    private void cubo(JsonObject c, String id) {
        JsonObject faces = c.getAsJsonObject("faces");
        if (faces == null) return;
        double inflar = c.has("inflate") ? c.get("inflate").getAsDouble() : 0;
        double[] a = vetor(c, "from", 0), b = vetor(c, "to", 0), estica = vetor(c, "stretch", 1);
        for (int i = 0; i < 3; i++) {
            double centro = (a[i] + b[i]) / 2, meio = ((b[i] - a[i]) / 2 + inflar) * estica[i];
            a[i] = centro - meio;
            b[i] = centro + meio;
        }
        double x = a[0], y = a[1], z = a[2], X = b[0], Y = b[1], Z = b[2];
        // Ordem: cima-esquerda, baixo-esquerda, baixo-direita, cima-direita (vistos de fora).
        Map<String, double[][]> cantos = Map.of(
                "north", new double[][]{{X, Y, z}, {X, y, z}, {x, y, z}, {x, Y, z}},
                "south", new double[][]{{x, Y, Z}, {x, y, Z}, {X, y, Z}, {X, Y, Z}},
                "east", new double[][]{{X, Y, Z}, {X, y, Z}, {X, y, z}, {X, Y, z}},
                "west", new double[][]{{x, Y, z}, {x, y, z}, {x, y, Z}, {x, Y, Z}},
                "up", new double[][]{{x, Y, z}, {x, Y, Z}, {X, Y, Z}, {X, Y, z}},
                "down", new double[][]{{x, y, Z}, {x, y, z}, {X, y, z}, {X, y, Z}});
        double[] origem = vetor(c, "origin", 0), rot = vetor(c, "rotation", 0);
        for (String lado : new String[]{"north", "south", "east", "west", "up", "down"}) {
            if (!faces.has(lado)) continue;
            JsonObject f = faces.getAsJsonObject(lado);
            int t = textura(f);
            if (t < 0 || !f.has("uv")) continue;
            JsonArray u = f.getAsJsonArray("uv");
            double u1 = u.get(0).getAsDouble(), v1 = u.get(1).getAsDouble();
            double u2 = u.get(2).getAsDouble(), v2 = u.get(3).getAsDouble();
            double[][] uv = {{u1, v1}, {u1, v2}, {u2, v2}, {u2, v1}};
            int giro = f.has("rotation") ? f.get("rotation").getAsInt() / 90 : 0;
            double[][] v = new double[4][];
            for (int i = 0; i < 4; i++) {
                double[] p = cantos.get(lado)[i].clone();
                if (!falso(c, "rescale") && c.has("rescale")) reescalar(p, origem, rot);
                p = girar(p, origem, rot);
                v[i] = vertice(p, id, uv[(i + giro) % 4], t);
            }
            quads.add(new Quad(t, v));
        }
    }

    private void malha(JsonObject c, String id) {
        JsonObject vertices = c.getAsJsonObject("vertices"), faces = c.getAsJsonObject("faces");
        if (vertices == null || faces == null) return;
        double[] origem = vetor(c, "origin", 0), rot = vetor(c, "rotation", 0);
        for (var entrada : faces.entrySet()) {
            JsonObject f = entrada.getValue().getAsJsonObject();
            int t = textura(f);
            JsonArray chaves = f.getAsJsonArray("vertices");
            if (t < 0 || chaves == null || chaves.size() < 3) continue;
            List<double[]> pos = new ArrayList<>(), uv = new ArrayList<>();
            for (JsonElement chave : chaves) {
                String k = chave.getAsString();
                JsonArray p = vertices.getAsJsonArray(k);
                double[] q = new double[3];
                for (int i = 0; i < 3; i++) q[i] = origem[i] + p.get(i).getAsDouble();
                pos.add(girar(q, origem, rot));
                JsonObject mapa = f.getAsJsonObject("uv");
                JsonArray u = mapa == null ? null : mapa.getAsJsonArray(k);
                uv.add(u == null ? new double[]{0, 0} : new double[]{u.get(0).getAsDouble(), u.get(1).getAsDouble()});
            }
            if (pos.size() == 4) {
                // O Blockbench nao garante a ordem dos 4 vertices; evita a face "cruzada".
                int[] ordem = foraDaLinha(pos.get(1), pos.get(2), pos.get(0), pos.get(3)) ? new int[]{2, 0, 1, 3}
                        : foraDaLinha(pos.get(0), pos.get(1), pos.get(2), pos.get(3)) ? new int[]{0, 2, 1, 3}
                        : new int[]{0, 1, 2, 3};
                adicionar(t, id, pos, uv, ordem);
            } else {
                for (int i = 1; i + 1 < pos.size(); i++) adicionar(t, id, pos, uv, new int[]{0, i, i + 1, i + 1});
            }
        }
    }

    private void adicionar(int t, String id, List<double[]> pos, List<double[]> uv, int[] ordem) {
        double[][] v = new double[4][];
        for (int i = 0; i < 4; i++) v[i] = vertice(pos.get(ordem[i]), id, uv.get(ordem[i]), t);
        quads.add(new Quad(t, v));
    }

    /** "ponto" esta do lado oposto a "topo" em relacao a linha a-b? */
    private static boolean foraDaLinha(double[] a, double[] b, double[] topo, double[] ponto) {
        double[] l = new double[3], w = new double[3];
        double ll = 0, lw = 0, r = 0;
        for (int i = 0; i < 3; i++) {
            l[i] = b[i] - a[i];
            w[i] = topo[i] - a[i];
            ll += l[i] * l[i];
            lw += l[i] * w[i];
        }
        if (ll == 0) return false;
        for (int i = 0; i < 3; i++) r += (w[i] - l[i] * lw / ll) * (ponto[i] - a[i]);
        return r < -1e-9;
    }

    private double[] vertice(double[] p, String id, double[] uv, int t) {
        for (JsonObject g : pais.getOrDefault(id, List.of()))
            p = girar(p, vetor(g, "origin", 0), vetor(g, "rotation", 0));
        double[] tam = uvs.get(t);
        return new double[]{(p[0] + desloca) / 16, p[1] / 16, (p[2] + desloca) / 16,
                uv[0] / tam[0], uv[1] / tam[1]};
    }

    /** Rotacao na ordem ZYX do Blockbench (aplica X, depois Y, depois Z). */
    private static double[] girar(double[] p, double[] origem, double[] graus) {
        double x = p[0] - origem[0], y = p[1] - origem[1], z = p[2] - origem[2], s, c, t;
        s = Math.sin(Math.toRadians(graus[0])); c = Math.cos(Math.toRadians(graus[0]));
        t = y * c - z * s; z = y * s + z * c; y = t;
        s = Math.sin(Math.toRadians(graus[1])); c = Math.cos(Math.toRadians(graus[1]));
        t = x * c + z * s; z = -x * s + z * c; x = t;
        s = Math.sin(Math.toRadians(graus[2])); c = Math.cos(Math.toRadians(graus[2]));
        t = x * c - y * s; y = x * s + y * c; x = t;
        return new double[]{x + origem[0], y + origem[1], z + origem[2]};
    }

    /** Opcao "rescale" do Java Block, para cubos girados em um eixo. */
    private static void reescalar(double[] p, double[] origem, double[] rot) {
        int eixo = -1, n = 0;
        for (int i = 0; i < 3; i++) if (rot[i] != 0) { eixo = i; n++; }
        if (n != 1) return;
        double r = Math.toRadians(rot[eixo]);
        double fator = 1 / Math.max(Math.abs(Math.cos(r)), Math.abs(Math.sin(r)));
        for (int i = 0; i < 3; i++) if (i != eixo) p[i] = origem[i] + (p[i] - origem[i]) * fator;
    }

    private int textura(JsonObject face) {
        JsonElement t = face.get("texture");
        if (t == null || !t.isJsonPrimitive() || !t.getAsJsonPrimitive().isNumber()) return -1;
        int i = t.getAsInt();
        return i >= 0 && i < uvs.size() ? i : -1;
    }

    private static boolean falso(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() && !o.get(k).getAsBoolean();
    }

    private static double[] vetor(JsonObject o, String k, double padrao) {
        double[] v = {padrao, padrao, padrao};
        if (o.has(k)) for (int i = 0; i < 3; i++) v[i] = o.getAsJsonArray(k).get(i).getAsDouble();
        return v;
    }
}
