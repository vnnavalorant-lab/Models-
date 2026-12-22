package com.meumod.itensdinamicos.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.meumod.itensdinamicos.Ajustes;
import com.meumod.itensdinamicos.Ajustes.Ajuste;
import com.meumod.itensdinamicos.Conversor;
import com.meumod.itensdinamicos.ItensDinamicos;
import com.meumod.itensdinamicos.MalhaRenderer;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Painel: propriedades a esquerda, previa com a mao e gizmo no meio, lista de itens a direita. */
public final class PainelScreen extends Screen {
    private enum Modo { MOVER, GIRAR, TAMANHO }

    private static final int[] CORES = {0xFFFF3040, 0xFF30E040, 0xFF3060FF};
    private static final float SETA = 45, ANEL = 40;
    private static final int FUNDO = 0xE0101418, BORDA = 0xFF4A525C, AZUL = 0xFF3FB8FF, TEXTO = 0xFFC8CDD4;
    private static final int LINHA = 34, BARRA = 24;

    private record Area(int x, int y, int l, int a, Runnable acao) {
        boolean tem(double mx, double my) {
            return mx >= x && mx < x + l && my >= y && my < y + a;
        }
    }

    private final List<Area> areas = new ArrayList<>();
    /** Valores de antes das mudancas ainda nao salvas, por item. */
    private final Map<String, Ajuste> originais = new HashMap<>();
    /** Valores de antes de uma mudanca; null significa "segue a terceira pessoa". */
    private record Passo(String nome, int situacao, Map<String, Ajuste> antes) {}

    private static final String[] SITUACOES = {"3ª pessoa", "1ª pessoa", "Inventário", "Chão"};
    /** Ajustes copiados; continua valendo depois de fechar o painel. */
    private static Ajustes.Conjunto copiado;
    private int situacao = Ajustes.TERCEIRA;

    private final Deque<Passo> desfeitos = new ArrayDeque<>(), refeitos = new ArrayDeque<>();
    /** Um arrasto inteiro conta como um unico passo no desfazer. */
    private boolean gesto;
    private final EditBox[] campos = new EditBox[7];
    private EditBox busca;
    private List<String> nomes = List.of();
    private String nome, filtro = "", aviso = "";
    private Ajuste ajuste = Ajustes.PADRAO;
    private MalhaRenderer malha;

    private boolean preenchendo;
    /** Leva o espaco do modelo para o espaco do jogador (identidade sem previa). */
    private Matrix4f mao = new Matrix4f();
    private float escalaMao = 1;
    private Modo modo = Modo.MOVER;
    private float giroCamera = 225, inclinacao = 15, zoom = 130;
    private int x0, y0, x1, y1, esq, dir, rolagem;
    /** -1 nada, 0..2 eixo arrastado, 3 girando a camera, 4..7 barras deslizantes. */
    private int arrasto = -1;

    public PainelScreen() {
        super(Component.literal("Itens Dinâmicos"));
    }

    @Override
    protected void init() {
        esq = Math.max(130, Math.min(180, width * 3 / 10));
        dir = Math.max(70, Math.min(96, width * 16 / 100));
        x0 = esq;
        y0 = 0;
        x1 = width - dir;
        y1 = height - BARRA;

        busca = caixa(width - dir + 7, 8, dir - 14);
        busca.setHint(Component.literal("Buscar..."));
        busca.setValue(filtro);
        busca.setResponder(t -> {
            filtro = t;
            rolagem = 0;
            listar();
        });

        int largura = (esq - 30) / 3;
        for (int i = 0; i < 7; i++) {
            int n = i;
            // 0..2 posicao (lado a lado), 3..5 rotacao (uma por linha), 6 tamanho.
            campos[i] = i < 3 ? caixa(10 + i * (largura + 6), 56, largura - 2)
                    : caixa(20, i < 6 ? 88 + (i - 3) * 15 : 147, 30);
            campos[i].setResponder(t -> digitado(n, t));
        }

        listar();
        if (nome == null && !nomes.isEmpty()) escolher(nomes.get(0));
        else if (nome != null) escolher(nome);
        else preencher();
    }

    private EditBox caixa(int x, int y, int l) {
        EditBox c = new EditBox(font, x, y, l, 10, Component.empty());
        c.setBordered(false);
        return addRenderableWidget(c);
    }

    private void listar() {
        String procura = filtro.toLowerCase(Locale.ROOT).replace(' ', '_');
        nomes = Conversor.listar(ItensDinamicos.pasta()).keySet().stream()
                .filter(n -> !n.equals("item") && n.contains(procura))
                .toList();
    }

    private void escolher(String novo) {
        nome = novo;
        ajuste = Ajustes.obter(novo, situacao);
        boolean modelo3d = Conversor.listar(ItensDinamicos.pasta()).containsKey(novo)
                && Conversor.listar(ItensDinamicos.pasta()).get(novo).toString().toLowerCase(Locale.ROOT)
                .endsWith(".bbmodel");
        malha = modelo3d ? MalhaRenderer.carregar(novo) : null;
        calcularMao();
        preencher();
    }

    private boolean temPrevia() {
        return malha != null && !malha.partes().isEmpty();
    }

    // ---- mao do jogador (terceira pessoa, mao direita) ----

    private static Matrix4f braco() {
        // Inverte os eixos do modelo do jogador e inclina o braco como ao segurar um item.
        return new Matrix4f().scale(-1, -1, 1).rotateX((float) -Math.PI / 10);
    }

    /** Mesma sequencia de transformacoes que o jogo usa, conforme a situacao. */
    private void calcularMao() {
        mao = new Matrix4f();
        escalaMao = 1;
        if (!temPrevia()) return;
        // Padroes de "minecraft:block/block"; a aba Display do modelo tem prioridade.
        String[] chaves = {"thirdperson_righthand", "firstperson_righthand", "gui", "ground"};
        float[][] giros = {{75, 45, 0}, {0, 45, 0}, {30, 225, 0}, {0, 0, 0}};
        float[][] movimentos = {{0, 2.5F, 0}, {0, 0, 0}, {0, 0, 0}, {0, 3, 0}};
        float[] tamanhos = {0.375F, 0.4F, 0.625F, 0.25F};
        float[] giro = giros[situacao], mover = movimentos[situacao];
        float[] escala = {tamanhos[situacao], tamanhos[situacao], tamanhos[situacao]};
        try {
            JsonObject modelo = JsonParser.parseString(Files.readString(FabricLoader.getInstance().getGameDir()
                    .resolve("itens_dinamicos_gerado/assets/" + ItensDinamicos.ID + "/models/item/" + nome
                            + ".json"))).getAsJsonObject();
            if (modelo.has("display") && modelo.getAsJsonObject("display").has(chaves[situacao])) {
                JsonObject t = modelo.getAsJsonObject("display").getAsJsonObject(chaves[situacao]);
                giro = vetor(t, "rotation", 0);
                mover = vetor(t, "translation", 0);
                escala = vetor(t, "scale", 1);
            }
        } catch (Exception e) {
            LogUtils.getLogger().warn("Sem aba Display para {}", nome, e);
        }
        if (situacao == Ajustes.TERCEIRA)
            mao = braco().rotateX((float) -Math.PI / 2).rotateY((float) Math.PI)
                    .translate(1 / 16F, 2 / 16F, -10 / 16F);
        mao.translate(mover[0] / 16, mover[1] / 16, mover[2] / 16)
                .rotateXYZ((float) Math.toRadians(giro[0]), (float) Math.toRadians(giro[1]),
                        (float) Math.toRadians(giro[2]))
                .scale(escala[0], escala[1], escala[2])
                .translate(-0.5F, -0.5F, -0.5F);
        escalaMao = Math.max(0.01F, (Math.abs(escala[0]) + Math.abs(escala[1]) + Math.abs(escala[2])) / 3);
    }

    private void verSituacao(int nova) {
        situacao = nova;
        giroCamera = nova == Ajustes.TERCEIRA ? 225 : 0;
        inclinacao = nova == Ajustes.TERCEIRA ? 15 : nova == Ajustes.CHAO ? 20 : 0;
        zoom = nova == Ajustes.TERCEIRA ? 130 : 160;
        if (nome != null) escolher(nome);
    }

    private static float[] vetor(JsonObject o, String chave, float padrao) {
        float[] v = {padrao, padrao, padrao};
        if (o.has(chave)) for (int i = 0; i < 3; i++) v[i] = o.getAsJsonArray(chave).get(i).getAsFloat();
        return v;
    }

    /** Braco direito com a skin do jogador (e a manga por cima). */
    private void desenharBraco(Map<Identifier, List<float[]>> saida, float cx, float cy) {
        if (minecraft.player == null) return;
        var skin = minecraft.player.getSkin();
        int w = skin.model().name().equals("SLIM") ? 3 : 4;
        List<float[]> lista = saida.computeIfAbsent(skin.body().texturePath(), k -> new ArrayList<>());
        for (int camada = 0; camada < 2; camada++) {
            float g = camada * 0.25F;
            float x = (w == 3 ? -2 : -3) - g, X = 1 + g, y = -2 - g, Y = 10 + g, z = -2 - g, Z = 2 + g;
            int u = 40, v = 16 + camada * 16;
            // cantos (cima-esq, baixo-esq, baixo-dir, cima-dir) e recorte na skin: u, v, largura, altura
            face(lista, cx, cy, new float[][]{{x, y, z}, {x, Y, z}, {X, Y, z}, {X, y, z}}, u + 4, v + 4, w, 12, 0.8F);
            face(lista, cx, cy, new float[][]{{X, y, Z}, {X, Y, Z}, {x, Y, Z}, {x, y, Z}}, u + 8 + w, v + 4, w, 12, 0.8F);
            face(lista, cx, cy, new float[][]{{x, y, Z}, {x, Y, Z}, {x, Y, z}, {x, y, z}}, u, v + 4, 4, 12, 0.65F);
            face(lista, cx, cy, new float[][]{{X, y, z}, {X, Y, z}, {X, Y, Z}, {X, y, Z}}, u + 4 + w, v + 4, 4, 12, 0.65F);
            face(lista, cx, cy, new float[][]{{x, y, Z}, {x, y, z}, {X, y, z}, {X, y, Z}}, u + 4, v, w, 4, 1);
            face(lista, cx, cy, new float[][]{{x, Y, Z}, {x, Y, z}, {X, Y, z}, {X, Y, Z}}, u + 4 + w, v, w, 4, 0.5F);
        }
    }

    private void face(List<float[]> lista, float cx, float cy, float[][] cantos, int u, int v, int l, int a,
                      float sombra) {
        float[][] uv = {{u, v}, {u, v + a}, {u + l, v + a}, {u + l, v}};
        float[] r = new float[24];
        for (int i = 0; i < 4; i++) {
            Vector3f p = braco().transformPosition(
                    new Vector3f(cantos[i][0] / 16, cantos[i][1] / 16, cantos[i][2] / 16));
            float[] t = projetado(p);
            r[i * 6] = t[0] - cx;
            r[i * 6 + 1] = t[1] - cy;
            r[i * 6 + 2] = -t[2] * zoom * 0.1F;
            r[i * 6 + 3] = uv[i][0] / 64;
            r[i * 6 + 4] = uv[i][1] / 64;
            r[i * 6 + 5] = sombra;
        }
        lista.add(r);
    }

    // ---- ajustes ----

    private String chave() {
        return Ajustes.chave(nome, situacao);
    }

    private static Map<String, Ajuste> fotografar(Iterable<String> chaves) {
        Map<String, Ajuste> foto = new HashMap<>();
        for (String c : chaves) foto.put(c, Ajustes.proprio(c));
        return foto;
    }

    /** Guarda o que estava salvo antes, para "Fechar sem salvar" poder voltar. */
    private void lembrar(String c) {
        if (!originais.containsKey(c)) originais.put(c, Ajustes.proprio(c));
    }

    private void registrar(Iterable<String> chaves) {
        desfeitos.push(new Passo(nome, situacao, fotografar(chaves)));
        refeitos.clear();
    }

    private void mudar(Ajuste novo) {
        if (nome == null) return;
        lembrar(chave());
        if (!gesto) {
            registrar(List.of(chave()));
            gesto = true;
        }
        ajuste = novo;
        aviso = "";
        Ajustes.definir(chave(), novo);
        preencher();
    }

    /** Na terceira pessoa volta ao original; nas outras volta a seguir a terceira. */
    private void resetar() {
        if (nome == null) return;
        lembrar(chave());
        registrar(List.of(chave()));
        Ajustes.definir(chave(), situacao == Ajustes.TERCEIRA ? Ajustes.PADRAO : null);
        escolher(nome);
    }

    private void copiar() {
        if (nome == null) return;
        copiado = Ajustes.conjunto(nome);
        aviso = "Ajustes de " + nome.replace('_', ' ') + " copiados";
    }

    /** Cola as quatro situacoes de uma vez no item escolhido. */
    private void colar() {
        if (nome == null || copiado == null) return;
        Ajuste[] novos = {copiado.terceira(), copiado.primeira(), copiado.inventario(), copiado.chao()};
        List<String> chaves = new ArrayList<>();
        for (int i = 0; i < 4; i++) chaves.add(Ajustes.chave(nome, i));
        chaves.forEach(this::lembrar);
        registrar(chaves);
        for (int i = 0; i < 4; i++) Ajustes.definir(chaves.get(i), novos[i]);
        escolher(nome);
        aviso = "Colado! Clique em Salvar";
    }

    /** Volta (ou refaz) um passo, trocando de item e de situacao se for preciso. */
    private void historico(Deque<Passo> de, Deque<Passo> para) {
        Passo p = de.poll();
        if (p == null) return;
        para.push(new Passo(p.nome(), p.situacao(), fotografar(p.antes().keySet())));
        p.antes().forEach((c, a) -> {
            lembrar(c);
            Ajustes.definir(c, a);
        });
        nome = p.nome();
        verSituacao(p.situacao());
    }

    /** Arquivos .bbmodel e .png soltos na janela entram na pasta de itens. */
    @Override
    public void onFilesDrop(List<Path> arquivos) {
        int copiados = 0, existentes = 0, falhas = 0;
        String ultimo = null;
        for (Path origem : arquivos) {
            String arquivo = origem.getFileName().toString();
            String baixo = arquivo.toLowerCase(Locale.ROOT);
            if (!baixo.endsWith(".bbmodel") && !baixo.endsWith(".png")) continue;
            try {
                // Sem REPLACE_EXISTING: um arquivo que ja esta na pasta nunca e apagado.
                Files.copy(origem, ItensDinamicos.pasta().resolve(arquivo));
                ultimo = baixo.substring(0, baixo.lastIndexOf('.')).replaceAll("[^a-z0-9_]", "_");
                copiados++;
            } catch (FileAlreadyExistsException e) {
                existentes++;
            } catch (Exception e) {
                LogUtils.getLogger().error("Falha ao importar {}", origem, e);
                falhas++;
            }
        }
        String resultado = copiados + existentes + falhas == 0 ? "Solte arquivos .bbmodel ou .png"
                : copiados + " importado(s)" + (existentes > 0 ? ", " + existentes + " já existia(m)" : "")
                + (falhas > 0 ? ", " + falhas + " com erro" : "");
        aviso = resultado;
        if (copiados == 0) return;
        // Recarregar rele o ajustes.json: guarda o que ainda nao foi salvo para reaplicar.
        Map<String, Ajuste> pendentes = fotografar(originais.keySet());
        String novo = ultimo;
        minecraft.reloadResourcePacks().thenRun(() -> minecraft.execute(() -> {
            pendentes.forEach(Ajustes::definir);
            busca.setValue("");
            listar();
            escolher(novo);
            aviso = resultado;
        }));
    }

    private static float[] valores(Ajuste a) {
        return new float[]{a.px(), a.py(), a.pz(), a.rx(), a.ry(), a.rz(), a.escala()};
    }

    private void definirValor(int i, float valor) {
        float[] v = valores(ajuste);
        v[i] = i == 6 ? Math.max(0.01F, valor) : valor;
        mudar(new Ajuste(v[0], v[1], v[2], v[3], v[4], v[5], v[6]));
    }

    /** Atualiza as caixas de texto, menos a que esta sendo digitada. */
    private void preencher() {
        preenchendo = true;
        float[] v = valores(ajuste);
        for (int i = 0; i < 7; i++)
            if (campos[i] != null && !campos[i].isFocused())
                campos[i].setValue(String.format(Locale.ROOT, i < 3 || i == 6 ? "%.2f" : "%.0f", v[i]));
        preenchendo = false;
    }

    private void digitado(int i, String texto) {
        if (preenchendo) return;
        try {
            float valor = Float.parseFloat(texto.replace(',', '.'));
            if (Float.isFinite(valor)) definirValor(i, valor);
        } catch (NumberFormatException e) {
            // ainda digitando
        }
    }

    private void salvar() {
        try {
            Ajustes.salvar(ItensDinamicos.pasta());
            originais.clear();
            aviso = "Salvo!";
        } catch (Exception e) {
            LogUtils.getLogger().error("Falha ao salvar os ajustes", e);
            aviso = "Erro ao salvar (veja o log)";
        }
    }

    private void desfazer() {
        originais.forEach(Ajustes::definir);
        originais.clear();
    }

    /** Sair sem salvar desfaz as mudancas. */
    @Override
    public void removed() {
        desfazer();
        if (nome != null) ajuste = Ajustes.obter(nome, situacao);
    }

    private void recarregar() {
        desfazer();
        desfeitos.clear();
        refeitos.clear();
        minecraft.reloadResourcePacks().thenRun(() -> minecraft.execute(() -> {
            listar();
            if (nome != null) escolher(nome);
        }));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Sem o desfoque padrao, para o painel ficar nitido sobre o mundo. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float parcial) {
    }

    // ---- projecao ----

    private Quaternionf camera() {
        return new Quaternionf().rotationX((float) Math.toRadians(inclinacao))
                .rotateY((float) Math.toRadians(giroCamera));
    }

    private Vector3f centroDaVista() {
        // Fora da mao, o centro e o do espaco do jogo (o meio do slot, no inventario).
        return situacao != Ajustes.TERCEIRA && temPrevia() ? new Vector3f() : mao.transformPosition(new Vector3f(0.5F, 0.5F, 0.5F));
    }

    /** Ponto no espaco do jogador para {x, y} na tela e profundidade. */
    private float[] projetado(Vector3f p) {
        Vector3f v = camera().transform(new Vector3f(p).sub(centroDaVista()));
        return new float[]{(x0 + x1) / 2F + v.x * zoom, (y0 + y1) / 2F - v.y * zoom, v.z};
    }

    /** Ponto do espaco do modelo (blocos) para a tela. */
    private float[] tela(float x, float y, float z) {
        return projetado(mao.transformPosition(new Vector3f(x, y, z)));
    }

    /** Direcao em relacao a camera (z positivo vem na direcao de quem olha). */
    private Vector3f direcao(Vector3f d) {
        Vector3f origem = mao.transformPosition(new Vector3f());
        return camera().transform(mao.transformPosition(new Vector3f(d)).sub(origem));
    }

    private float[] centro() {
        return tela(0.5F + ajuste.px() / 16, 0.5F + ajuste.py() / 16, 0.5F + ajuste.pz() / 16);
    }

    /** Ponto a "pixels" de distancia do centro, na direcao dada. */
    private float[] doCentro(Vector3f direcao, float pixels) {
        float d = pixels / (zoom * escalaMao);
        return tela(0.5F + ajuste.px() / 16 + direcao.x * d, 0.5F + ajuste.py() / 16 + direcao.y * d,
                0.5F + ajuste.pz() / 16 + direcao.z * d);
    }

    private static Vector3f eixo(int i) {
        return new Vector3f(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0);
    }

    private float[] pontoDoAnel(int eixo, int passo) {
        double a = Math.PI * 2 * passo / 48;
        Vector3f d = eixo((eixo + 1) % 3).mul((float) Math.cos(a))
                .add(eixo((eixo + 2) % 3).mul((float) Math.sin(a)));
        return doCentro(d, ANEL);
    }

    private Map<Identifier, List<float[]>> projetar() {
        Map<Identifier, List<float[]>> saida = new LinkedHashMap<>();
        float cx = (x0 + x1) / 2F, cy = (y0 + y1) / 2F;
        malha.partes().forEach((textura, quads) -> {
            List<float[]> lista = new ArrayList<>();
            for (float[] q : quads) {
                float[] r = new float[24];
                Vector3f[] v = new Vector3f[4];
                for (int i = 0; i < 4; i++) {
                    Vector3f p = MalhaRenderer.aplicar(ajuste, q[i * 5], q[i * 5 + 1], q[i * 5 + 2]);
                    float[] t = tela(p.x, p.y, p.z);
                    v[i] = direcao(mao.transformPosition(new Vector3f(p)));
                    r[i * 6] = t[0] - cx;
                    r[i * 6 + 1] = t[1] - cy;
                    r[i * 6 + 2] = -t[2] * zoom * 0.1F; // so para ordenar as faces
                    r[i * 6 + 3] = q[i * 5 + 3];
                    r[i * 6 + 4] = q[i * 5 + 4];
                }
                Vector3f n = new Vector3f(v[2]).sub(v[0]).cross(new Vector3f(v[3]).sub(v[1]));
                if (n.lengthSquared() > 0) n.normalize();
                float sombra = 0.6F + 0.4F * Math.abs(n.z);
                for (int i = 0; i < 4; i++) r[i * 6 + 5] = sombra;
                lista.add(r);
            }
            saida.put(textura, lista);
        });
        if (situacao == Ajustes.TERCEIRA && !malha.partes().isEmpty()) desenharBraco(saida, cx, cy);
        return saida;
    }

    /** Contorno do espaco de um slot do inventario. */
    private void desenharSlot(GuiGraphics g) {
        float m = 0.5F;
        float[][] c = {projetado(new Vector3f(-m, -m, 0)), projetado(new Vector3f(m, -m, 0)),
                projetado(new Vector3f(m, m, 0)), projetado(new Vector3f(-m, m, 0))};
        for (int i = 0; i < 4; i++) linha(g, c[i], c[(i + 1) % 4], 0xFFFFFFFF);
    }

    /** Contorno azul em volta do modelo, ja com os ajustes. */
    private void desenharSelecao(GuiGraphics g) {
        if (malha.partes().isEmpty()) return;
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        for (List<float[]> quads : malha.partes().values())
            for (float[] q : quads)
                for (int i = 0; i < 20; i += 5) {
                    Vector3f p = new Vector3f(q[i], q[i + 1], q[i + 2]);
                    min.min(p);
                    max.max(p);
                }
        float[][] cantos = new float[8][];
        for (int a = 0; a < 8; a++) {
            Vector3f p = MalhaRenderer.aplicar(ajuste, (a & 1) == 0 ? min.x : max.x,
                    (a & 2) == 0 ? min.y : max.y, (a & 4) == 0 ? min.z : max.z);
            cantos[a] = tela(p.x, p.y, p.z);
        }
        for (int a = 0; a < 8; a++)
            for (int bit = 1; bit < 8; bit <<= 1)
                if ((a & bit) == 0) linha(g, cantos[a], cantos[a | bit], 0xFF4C8DFF);
    }

    private void desenharGizmo(GuiGraphics g, int mouseX, int mouseY) {
        int ativo = arrasto >= 0 ? arrasto : eixoSob(mouseX, mouseY);
        // Os eixos mais distantes primeiro, para os da frente ficarem por cima.
        Integer[] ordem = {0, 1, 2};
        Arrays.sort(ordem, Comparator.comparingDouble(i -> direcao(eixo(i)).z));
        float[] c = centro();
        for (int i : ordem) {
            int cor = i == ativo ? 0xFFFFE030 : CORES[i];
            if (modo == Modo.GIRAR) {
                for (int p = 0; p < 48; p++) linha(g, pontoDoAnel(i, p), pontoDoAnel(i, p + 1), cor);
                continue;
            }
            linha(g, doCentro(eixo(i), -SETA * 0.35F), doCentro(eixo(i), -SETA * 0.65F), cor);
            linha(g, c, doCentro(eixo(i), SETA), cor);
            if (modo == Modo.MOVER) seta(g, i, cor);
            else {
                float[] p = doCentro(eixo(i), SETA);
                poligono(g, cor, new float[]{p[0] - 4, p[1] - 4}, new float[]{p[0] + 4, p[1] - 4},
                        new float[]{p[0] + 4, p[1] + 4}, new float[]{p[0] - 4, p[1] + 4});
            }
        }
    }

    private void linha(GuiGraphics g, float[] a, float[] b, int cor) {
        float dx = b[0] - a[0], dy = b[1] - a[1], n = (float) Math.hypot(dx, dy);
        if (n < 0.01F) return;
        float x = -dy / n * 0.75F, y = dx / n * 0.75F;
        poligono(g, cor, new float[]{a[0] + x, a[1] + y}, new float[]{b[0] + x, b[1] + y},
                new float[]{b[0] - x, b[1] - y}, new float[]{a[0] - x, a[1] - y});
    }

    /** Cone 3D na ponta do eixo, com as faces sombreadas. */
    private void seta(GuiGraphics g, int i, int cor) {
        int lados = 16;
        float[][] base = new float[lados][];
        for (int p = 0; p < lados; p++) {
            double a = Math.PI * 2 * p / lados;
            Vector3f d = eixo(i).mul(SETA)
                    .add(eixo((i + 1) % 3).mul((float) Math.cos(a) * 6))
                    .add(eixo((i + 2) % 3).mul((float) Math.sin(a) * 6));
            float n = d.length();
            base[p] = doCentro(d.div(n), n);
        }
        float[] ponta = doCentro(eixo(i), SETA + 14);
        Integer[] faces = new Integer[lados];
        for (int p = 0; p < lados; p++) faces[p] = p;
        Arrays.sort(faces, Comparator.comparingDouble(p -> base[p][2] + base[(p + 1) % lados][2]));
        boolean deFrente = direcao(eixo(i)).z >= 0;
        if (deFrente) poligono(g, escurecer(cor, 0.65F), base);
        for (int p : faces)
            poligono(g, escurecer(cor, 0.8F + 0.2F * p / lados), ponta, base[p], base[(p + 1) % lados]);
        if (!deFrente) poligono(g, escurecer(cor, 0.65F), base);
    }

    private static int escurecer(int cor, float f) {
        return cor & 0xFF000000 | (int) ((cor >> 16 & 255) * f) << 16
                | (int) ((cor >> 8 & 255) * f) << 8 | (int) ((cor & 255) * f);
    }

    /** Preenche um poligono convexo na resolucao real da tela, para nao ficar serrilhado. */
    private void poligono(GuiGraphics g, int cor, float[]... pontos) {
        float s = (float) minecraft.getWindow().getGuiScale();
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float[] p : pontos) {
            min = Math.min(min, p[1] * s);
            max = Math.max(max, p[1] * s);
        }
        min = Math.max(min, y0 * s);
        max = Math.min(max, y1 * s);
        g.pose().pushMatrix();
        g.pose().scale(1 / s, 1 / s);
        for (int y = (int) Math.floor(min); y < max; y++) {
            float meio = y + 0.5F, esq = Float.MAX_VALUE, dir = -Float.MAX_VALUE;
            for (int i = 0; i < pontos.length; i++) {
                float[] a = pontos[i], b = pontos[(i + 1) % pontos.length];
                float ay = a[1] * s, by = b[1] * s;
                if ((ay <= meio) == (by <= meio)) continue;
                float x = a[0] * s + (b[0] - a[0]) * s * (meio - ay) / (by - ay);
                esq = Math.min(esq, x);
                dir = Math.max(dir, x);
            }
            if (dir >= esq) g.fill(Math.round(esq), y, Math.max(Math.round(esq) + 1, Math.round(dir)), y + 1, cor);
        }
        g.pose().popMatrix();
    }

    // ---- paineis ----

    private void caixaDesenho(GuiGraphics g, int x, int y, int l, int a, int borda) {
        g.fill(x, y, x + l, y + a, borda);
        g.fill(x + 1, y + 1, x + l - 1, y + a - 1, 0xFF0C1014);
    }

    private void botao(GuiGraphics g, int mx, int my, int x, int y, int l, String texto, boolean marcado,
                       Runnable acao) {
        Area area = new Area(x, y, l, 14, acao);
        areas.add(area);
        caixaDesenho(g, x, y, l, 14, marcado ? AZUL : area.tem(mx, my) ? 0xFFFFFFFF : BORDA);
        g.drawCenteredString(font, font.plainSubstrByWidth(texto, l - 4), x + l / 2, y + 3,
                marcado ? AZUL : TEXTO);
    }

    private void titulo(GuiGraphics g, String texto, int y) {
        g.drawString(font, texto, 6, y, AZUL);
        g.fill(6, y + 10, esq - 6, y + 11, 0x603FB8FF);
    }

    /** Barra deslizante; o arrasto e tratado em deslizar(). */
    private void barra(GuiGraphics g, int i, int x, int y, int l) {
        float t = i < 6 ? (valores(ajuste)[i] + 180) / 360
                : (float) (Math.log(ajuste.escala() / 0.1) / Math.log(100));
        t = Math.max(0, Math.min(1, t));
        caixaDesenho(g, x, y, l, 13, BORDA);
        g.fill(x + 4, y + 6, x + l - 4, y + 7, 0xFF2A6E9E);
        int p = x + 4 + Math.round(t * (l - 10));
        g.fill(p, y + 3, p + 3, y + 10, AZUL);
    }

    private void deslizar(double mx) {
        int i = arrasto - 1; // 4..7 vira 3..6
        int x = 56, l = esq - x - (i < 6 ? 22 : 8);
        float t = (float) Math.max(0, Math.min(1, (mx - x - 5) / (l - 10)));
        definirValor(i, i < 6 ? Math.round(t * 360 - 180) : (float) (0.1 * Math.pow(100, t)));
    }

    private void desenharPainel(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, esq, y1, FUNDO);
        g.fill(esq - 1, 0, esq, y1, BORDA);
        String rotulo = nome == null ? "Nenhum item" : nome.replace('_', ' ');
        g.drawString(font, font.plainSubstrByWidth(rotulo, esq - 56), 6, 7, 0xFFFFFFFF);
        if (nome != null) botao(g, mx, my, esq - 46, 4, 40, "Pegar", false, () -> {
            if (minecraft.player != null) minecraft.player.connection.sendCommand("itens pegar " + nome);
        });

        titulo(g, "Transformar", 26);
        g.drawString(font, "Posição  X / Y / Z", 6, 42, TEXTO);
        int largura = (esq - 30) / 3;
        for (int i = 0; i < 3; i++) {
            int x = 6 + i * (largura + 6);
            caixaDesenho(g, x, 53, largura + 3, 14, CORES[i]);
        }
        g.drawString(font, "Rotação", 6, 76, TEXTO);
        for (int i = 3; i < 6; i++) {
            int n = i, y = 85 + (i - 3) * 15;
            g.drawString(font, "XYZ".substring(i - 3, i - 2), 8, y + 3, CORES[i - 3]);
            caixaDesenho(g, 16, y, 36, 14, BORDA);
            barra(g, i, 56, y, esq - 78);
            botao(g, mx, my, esq - 18, y, 14, "↺", false, () -> definirValor(n, 0));
        }
        g.drawString(font, "Tam.", 6, 134, TEXTO);
        caixaDesenho(g, 16, 144, 36, 14, BORDA);
        barra(g, 6, 56, 144, esq - 64);

        int meio = (esq - 16) / 2;
        if (temPrevia()) {
            titulo(g, "Entre itens", 162);
            botao(g, mx, my, 6, 176, meio, "Copiar", false, this::copiar);
            botao(g, mx, my, 10 + meio, 176, meio, "Colar", false, this::colar);
        }
        botao(g, mx, my, 6, y1 - 17, meio, "Recarregar", false, this::recarregar);
        botao(g, mx, my, 10 + meio, y1 - 17, meio, "Pasta", false,
                () -> Util.getPlatform().openPath(ItensDinamicos.pasta()));
    }

    private void desenharLista(GuiGraphics g, int mx, int my) {
        int x = width - dir;
        g.fill(x, 0, width, y1, FUNDO);
        g.fill(x, 0, x + 1, y1, BORDA);
        caixaDesenho(g, x + 4, 4, dir - 8, 16, BORDA);
        int visiveis = Math.max(1, (y1 - 24) / LINHA);
        rolagem = Math.max(0, Math.min(rolagem, nomes.size() - visiveis));
        for (int i = 0; i < visiveis && rolagem + i < nomes.size(); i++) {
            String n = nomes.get(rolagem + i);
            int y = 24 + i * LINHA;
            Area area = new Area(x + 4, y, dir - 8, LINHA - 2, () -> escolher(n));
            areas.add(area);
            caixaDesenho(g, x + 4, y, dir - 8, LINHA - 2,
                    n.equals(nome) ? 0xFF30E0E0 : area.tem(mx, my) ? 0xFFFFFFFF : BORDA);
            ItemStack pilha = new ItemStack(ItensDinamicos.ITEM);
            pilha.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ItensDinamicos.ID, n));
            g.enableScissor(x + 5, y + 1, width - 5, y + 20);
            g.renderItem(pilha, x + dir / 2 - 8, y + 3);
            g.disableScissor();
            g.drawCenteredString(font, font.plainSubstrByWidth(n.replace('_', ' '), dir - 12),
                    x + dir / 2, y + 22, TEXTO);
        }
    }

    private void desenharBarra(GuiGraphics g, int mx, int my) {
        g.fill(0, y1, width, height, 0xF0101418);
        g.fill(0, y1, width, y1 + 1, BORDA);
        String[] modos = {"Mover", "Girar", "Tamanho"};
        for (int i = 0; i < 3; i++) {
            Modo m = Modo.values()[i];
            botao(g, mx, my, 4 + i * 52, y1 + 5, 50, modos[i], modo == m, () -> modo = m);
        }
        if (width >= 440) {
            botao(g, mx, my, 164, y1 + 5, 16, "↶", false, () -> historico(desfeitos, refeitos));
            botao(g, mx, my, 182, y1 + 5, 16, "↷", false, () -> historico(refeitos, desfeitos));
        }
        botao(g, mx, my, width - 156, y1 + 5, 50, "Resetar", false, this::resetar);
        botao(g, mx, my, width - 104, y1 + 5, 50, "Salvar", !originais.isEmpty(), this::salvar);
        botao(g, mx, my, width - 52, y1 + 5, 48, "Fechar", false, this::onClose);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        areas.clear();
        desenharPainel(g, mouseX, mouseY);
        desenharLista(g, mouseX, mouseY);
        desenharBarra(g, mouseX, mouseY);

        g.fill(x0, y0, x1, y1, 0x90303840);
        if (temPrevia()) {
            ScreenRectangle area = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
            g.guiRenderState.submitPicturesInPictureState(new PreviaEstado(projetar(), x0, y0, x1, y1, area,
                    PictureInPictureRenderState.getBounds(x0, y0, x1, y1, area)));
            g.nextStratum();
            g.enableScissor(x0, y0, x1, y1);
            if (situacao == Ajustes.INVENTARIO) desenharSlot(g);
            desenharSelecao(g);
            desenharGizmo(g, mouseX, mouseY);
            g.disableScissor();
        } else {
            g.drawCenteredString(font, nome == null ? "Coloque arquivos na pasta" : "Sem prévia 3D (só .bbmodel)",
                    (x0 + x1) / 2, (y0 + y1) / 2, TEXTO);
        }
        if (temPrevia()) {
            int largura = Math.min(64, (x1 - x0 - 8) / 4);
            for (int i = 0; i < 4; i++) {
                int n = i;
                botao(g, mouseX, mouseY, x0 + 4 + i * largura, 4, largura - 2, SITUACOES[i], situacao == i,
                        () -> verSituacao(n));
            }
            if (situacao != Ajustes.TERCEIRA && Ajustes.proprio(chave()) == null)
                g.drawCenteredString(font, "Seguindo a 3ª pessoa", (x0 + x1) / 2, 22, TEXTO);
        }
        if (!aviso.isEmpty()) g.drawCenteredString(font, aviso, (x0 + x1) / 2, y1 - 12, 0xFF30E0E0);
        super.render(g, mouseX, mouseY, parcial);
    }

    // ---- teclado ----

    /** Ctrl+Z desfaz; Ctrl+Y ou Ctrl+Shift+Z refaz (Cmd no Mac). */
    @Override
    public boolean keyPressed(KeyEvent e) {
        boolean ctrl = (e.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0;
        if (ctrl && (e.key() == GLFW.GLFW_KEY_Z || e.key() == GLFW.GLFW_KEY_Y)) {
            boolean refazer = e.key() == GLFW.GLFW_KEY_Y || (e.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
            // Tira o cursor da caixa de texto para ela mostrar o valor restaurado.
            setFocused(null);
            gesto = false;
            arrasto = -1;
            if (refazer) historico(refeitos, desfeitos);
            else historico(desfeitos, refeitos);
            return true;
        }
        return super.keyPressed(e);
    }

    // ---- mouse ----

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean duplo) {
        gesto = false;
        if (super.mouseClicked(e, duplo)) return true;
        setFocused(null);
        preencher();
        if (e.button() == 0) {
            for (Area a : List.copyOf(areas))
                if (a.tem(e.x(), e.y())) {
                    a.acao().run();
                    return true;
                }
            if (e.x() >= 56 && e.x() < esq - 8) {
                if (e.y() >= 85 && e.y() < 130) arrasto = 4 + (int) (e.y() - 85) / 15;
                else if (e.y() >= 144 && e.y() < 157) arrasto = 7;
                if (arrasto >= 4) {
                    deslizar(e.x());
                    return true;
                }
            }
        }
        if (e.x() < x0 || e.x() > x1 || e.y() < y0 || e.y() > y1) return false;
        arrasto = e.button() == 0 && temPrevia() ? eixoSob(e.x(), e.y()) : -1;
        if (arrasto < 0) arrasto = 3;
        return true;
    }

    private int eixoSob(double mx, double my) {
        int melhor = -1;
        double menor = 7;
        for (int i = 0; i < 3; i++) {
            int amostras = modo == Modo.GIRAR ? 48 : 20;
            // As setas comecam um pouco longe do centro, onde os tres eixos se juntam.
            for (int p = modo == Modo.GIRAR ? 0 : 5; p <= amostras + (modo == Modo.GIRAR ? 0 : 5); p++) {
                float[] q = modo == Modo.GIRAR ? pontoDoAnel(i, p) : doCentro(eixo(i), SETA * p / amostras);
                double d = Math.hypot(q[0] - mx, q[1] - my);
                if (d < menor) {
                    menor = d;
                    melhor = i;
                }
            }
        }
        return melhor;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (arrasto < 0) return super.mouseDragged(e, dx, dy);
        if (arrasto >= 4) {
            deslizar(e.x());
            return true;
        }
        if (arrasto == 3) {
            giroCamera += (float) dx;
            inclinacao = Math.max(-89, Math.min(89, inclinacao + (float) dy));
            return true;
        }
        Ajuste a = ajuste;
        float[] c = centro();
        if (modo == Modo.GIRAR) {
            double agora = Math.atan2(c[1] - e.y(), e.x() - c[0]);
            double antes = Math.atan2(c[1] - (e.y() - dy), (e.x() - dx) - c[0]);
            double delta = Math.atan2(Math.sin(agora - antes), Math.cos(agora - antes));
            if (direcao(eixo(arrasto)).z < 0) delta = -delta;
            Vector3f eixo = eixo(arrasto);
            Vector3f ang = new Quaternionf().rotationAxis((float) delta, eixo.x, eixo.y, eixo.z)
                    .mul(MalhaRenderer.rotacao(a)).getEulerAnglesZYX(new Vector3f());
            mudar(new Ajuste(a.px(), a.py(), a.pz(), (float) Math.toDegrees(ang.x),
                    (float) Math.toDegrees(ang.y), (float) Math.toDegrees(ang.z), a.escala()));
        } else {
            float[] p = doCentro(eixo(arrasto), SETA);
            double ex = p[0] - c[0], ey = p[1] - c[1], n = Math.hypot(ex, ey);
            if (n < 4) return true; // eixo apontando para a camera: gire a camera
            double andou = (dx * ex + dy * ey) / n; // pixels ao longo da seta
            if (modo == Modo.TAMANHO) {
                float escala = (float) Math.max(0.01, a.escala() * Math.exp(andou / 80));
                mudar(new Ajuste(a.px(), a.py(), a.pz(), a.rx(), a.ry(), a.rz(), escala));
            } else {
                // A seta mede SETA/zoom blocos e aparece com n pixels; 1 bloco = 16 pixels do modelo.
                float passo = (float) (andou * SETA / (zoom * escalaMao) / n * 16);
                Vector3f d = eixo(arrasto).mul(passo);
                mudar(new Ajuste(a.px() + d.x, a.py() + d.y, a.pz() + d.z, a.rx(), a.ry(), a.rz(), a.escala()));
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        arrasto = -1;
        gesto = false;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        for (int i = 0; i < 7; i++) {
            EditBox c = campos[i];
            // Roda sobre um valor: ajuste fino.
            if (x >= c.getX() - 4 && x < c.getX() + c.getWidth() + 4 && y >= c.getY() - 3 && y < c.getY() + 11) {
                gesto = false;
                setFocused(null);
                c.setFocused(false);
                float passo = i < 3 ? 0.5F : i < 6 ? 5 : 0.05F;
                definirValor(i, valores(ajuste)[i] + passo * (float) Math.signum(vertical));
                return true;
            }
        }
        if (x >= width - dir) {
            rolagem -= (int) Math.signum(vertical);
            return true;
        }
        zoom = (float) Math.max(3, Math.min(600, zoom * Math.pow(1.15, vertical)));
        return true;
    }
}
