package com.meumod.itensdinamicos.client;

import com.meumod.itensdinamicos.Ajustes;
import com.meumod.itensdinamicos.Ajustes.Ajuste;
import com.meumod.itensdinamicos.ItensDinamicos;
import com.meumod.itensdinamicos.MalhaRenderer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/** Previa 3D com setas (mover e tamanho) e aneis (girar) arrastaveis. */
public final class EditorScreen extends Screen {
    private enum Modo { MOVER, GIRAR, TAMANHO }

    private static final int[] CORES = {0xFFFF3040, 0xFF30E040, 0xFF3060FF};
    private static final float SETA = 55, ANEL = 48;

    private final Screen anterior;
    private final String nome;
    private final Ajuste salvo;
    private Ajuste ajuste;
    private boolean gravado;
    private MalhaRenderer malha;

    private Modo modo = Modo.MOVER;
    private float giroCamera = 135, inclinacao = 30, zoom = 70;
    private int x0, y0, x1, y1;
    /** -1 nada, 0..2 eixo arrastado, 3 girando a camera. */
    private int arrasto = -1;
    private String aviso = "";
    private final Button[] modos = new Button[3];

    public EditorScreen(Screen anterior, String nome) {
        super(Component.literal("Ajustar: " + nome.replace('_', ' ')));
        this.anterior = anterior;
        this.nome = nome;
        this.salvo = Ajustes.obter(nome);
        this.ajuste = salvo;
    }

    @Override
    protected void init() {
        if (malha == null) malha = MalhaRenderer.carregar(nome);
        x0 = 10;
        y0 = 20;
        x1 = width - 10;
        y1 = height - 46;

        String[] textos = {"Mover", "Girar", "Tamanho", "Resetar", "Salvar", "Voltar"};
        int largura = Math.min(70, (width - 20) / textos.length);
        int x = (width - largura * textos.length) / 2;
        for (int i = 0; i < textos.length; i++) {
            int n = i;
            Button b = addRenderableWidget(Button.builder(Component.literal(textos[i]), clicado -> botao(n))
                    .bounds(x + i * largura, height - 24, largura - 2, 20).build());
            if (n < 3) {
                modos[n] = b;
                b.active = n != modo.ordinal();
            }
        }
    }

    private void botao(int n) {
        if (n < 3) {
            modo = Modo.values()[n];
            for (int i = 0; i < 3; i++) modos[i].active = i != n;
        } else if (n == 3) mudar(Ajustes.PADRAO);
        else if (n == 4) salvar();
        else onClose();
    }

    private void salvar() {
        try {
            Ajustes.salvar(ItensDinamicos.pasta());
            gravado = true;
            aviso = "Salvo!";
        } catch (Exception e) {
            LogUtils.getLogger().error("Falha ao salvar os ajustes", e);
            aviso = "Erro ao salvar (veja o log)";
        }
    }

    private void mudar(Ajuste novo) {
        ajuste = novo;
        gravado = false;
        aviso = "";
        Ajustes.definir(nome, novo);
    }

    /** Sair sem salvar desfaz as mudancas. */
    @Override
    public void removed() {
        if (!gravado) Ajustes.definir(nome, salvo);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(anterior);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- projecao ----

    private Quaternionf camera() {
        return new Quaternionf().rotationX((float) Math.toRadians(inclinacao))
                .rotateY((float) Math.toRadians(giroCamera));
    }

    /** Ponto do espaco do modelo (blocos) para {x, y} na tela e profundidade. */
    private float[] tela(float x, float y, float z) {
        Vector3f v = camera().transform(new Vector3f(x - 0.5F, y - 0.5F, z - 0.5F));
        return new float[]{(x0 + x1) / 2F + v.x * zoom, (y0 + y1) / 2F - v.y * zoom, v.z};
    }

    /** Centro do modelo ja movido: e onde fica o gizmo. */
    private float[] centro() {
        return tela(0.5F + ajuste.px() / 16, 0.5F + ajuste.py() / 16, 0.5F + ajuste.pz() / 16);
    }

    /** Ponto a "pixels" de distancia do centro, na direcao dada. */
    private float[] doCentro(Vector3f direcao, float pixels) {
        float d = pixels / zoom;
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

    // ---- desenho ----

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        super.render(g, mouseX, mouseY, parcial);
        g.drawCenteredString(font, title, width / 2, 6, 0xFFFFFFFF);
        g.fill(x0, y0, x1, y1, 0xFF808080);

        ScreenRectangle area = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
        g.guiRenderState.submitPicturesInPictureState(new PreviaEstado(projetar(), x0, y0, x1, y1, area,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, area)));
        g.nextStratum();

        g.enableScissor(x0, y0, x1, y1);
        desenharBloco(g);
        desenharSelecao(g);
        desenharGizmo(g, mouseX, mouseY);
        g.disableScissor();

        g.drawString(font, String.format(Locale.ROOT, "Posicao %.1f %.1f %.1f  Rotacao %.0f %.0f %.0f  Tamanho %.2fx",
                ajuste.px(), ajuste.py(), ajuste.pz(), ajuste.rx(), ajuste.ry(), ajuste.rz(), ajuste.escala()),
                x0, y1 + 3, 0xFFFFFFFF);
        g.drawString(font, malha.partes().isEmpty() ? "Sem previa: ajuste disponivel so para modelos .bbmodel"
                : aviso.isEmpty() ? "Arraste o gizmo. Fundo: girar camera. Roda: zoom." : aviso,
                x0, y1 + 13, 0xFFCCCCCC);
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
                    v[i] = camera().transform(p);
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
        return saida;
    }

    /** Contorno de um bloco, como referencia de tamanho e posicao. */
    private void desenharBloco(GuiGraphics g) {
        for (int a = 0; a < 8; a++)
            for (int bit = 1; bit < 8; bit <<= 1)
                if ((a & bit) == 0)
                    linha(g, tela(a & 1, a >> 1 & 1, a >> 2 & 1),
                            tela((a | bit) & 1, (a | bit) >> 1 & 1, (a | bit) >> 2 & 1), 0x60FFFFFF);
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
        Arrays.sort(ordem, Comparator.comparingDouble(i -> camera().transform(eixo(i)).z));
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
        boolean deFrente = camera().transform(eixo(i)).z >= 0;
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

    // ---- mouse ----

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean duplo) {
        if (super.mouseClicked(e, duplo)) return true;
        if (e.x() < x0 || e.x() > x1 || e.y() < y0 || e.y() > y1) return false;
        arrasto = e.button() == 0 ? eixoSob(e.x(), e.y()) : -1;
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
            if (camera().transform(eixo(arrasto)).z < 0) delta = -delta;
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
                float passo = (float) (andou * SETA / zoom / n * 16);
                Vector3f d = eixo(arrasto).mul(passo);
                mudar(new Ajuste(a.px() + d.x, a.py() + d.y, a.pz() + d.z, a.rx(), a.ry(), a.rz(), a.escala()));
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        arrasto = -1;
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        zoom = (float) Math.max(3, Math.min(600, zoom * Math.pow(1.15, vertical)));
        return true;
    }
}
