package com.meumod.itensdinamicos.client;

import com.meumod.itensdinamicos.Conversor;
import com.meumod.itensdinamicos.ItensDinamicos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Painel com busca e grade dos itens; clicar em um item o entrega ao jogador. */
public final class PainelScreen extends Screen {
    private static final int CELULA = 36, COLUNAS = 7, LINHAS = 4;
    private static final int LARGURA = CELULA * COLUNAS, POR_PAGINA = COLUNAS * LINHAS;

    private final List<Button> celulas = new ArrayList<>();
    private List<String> nomes = List.of();
    private EditBox busca;
    private Button anterior, proxima;
    private String filtro = "";
    private int pagina, esquerda, topo;
    private boolean editar;

    public PainelScreen() {
        super(Component.literal("Itens Dinâmicos"));
    }

    @Override
    protected void init() {
        esquerda = (width - LARGURA) / 2;
        topo = Math.max(4, (height - 220) / 2);

        busca = new EditBox(font, esquerda, topo + 16, LARGURA, 18, Component.literal("Buscar"));
        busca.setHint(Component.literal("Buscar..."));
        busca.setValue(filtro);
        busca.setResponder(texto -> {
            filtro = texto;
            pagina = 0;
            atualizar();
        });
        addRenderableWidget(busca);

        celulas.clear();
        for (int i = 0; i < POR_PAGINA; i++) {
            int indice = i;
            Button b = Button.builder(Component.empty(), botao -> pegar(indice))
                    .bounds(esquerda + (i % COLUNAS) * CELULA, topo + 40 + (i / COLUNAS) * CELULA,
                            CELULA - 2, CELULA - 2)
                    .build();
            celulas.add(addRenderableWidget(b));
        }

        int y = topo + 40 + LINHAS * CELULA + 4;
        anterior = addRenderableWidget(Button.builder(Component.literal("<"), b -> mudarPagina(-1))
                .bounds(esquerda, y, 20, 20).build());
        proxima = addRenderableWidget(Button.builder(Component.literal(">"), b -> mudarPagina(1))
                .bounds(esquerda + LARGURA - 20, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Recarregar"), b -> {
            minecraft.reloadResourcePacks();
            atualizar();
        }).bounds(esquerda + 24, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Abrir pasta"),
                        b -> Util.getPlatform().openPath(ItensDinamicos.pasta()))
                .bounds(esquerda + LARGURA - 124, y, 100, 20).build());

        addRenderableWidget(Button.builder(textoModo(), b -> {
            editar = !editar;
            b.setMessage(textoModo());
        }).bounds(esquerda, y + 24, LARGURA, 20).build());

        atualizar();
    }

    private Component textoModo() {
        return Component.literal(editar ? "Clique no item: AJUSTAR" : "Clique: PEGAR | Botão direito: AJUSTAR");
    }

    /** Botao direito em um item abre direto o editor com o gizmo. */
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean duplo) {
        if (e.button() == 1) {
            for (int i = 0; i < celulas.size(); i++) {
                Button b = celulas.get(i);
                int n = pagina * POR_PAGINA + i;
                if (b.visible && b.isMouseOver(e.x(), e.y()) && n < nomes.size()) {
                    minecraft.setScreen(new EditorScreen(this, nomes.get(n)));
                    return true;
                }
            }
        }
        return super.mouseClicked(e, duplo);
    }

    /** Relê a pasta, aplica a busca e mostra so as celulas com item. */
    private void atualizar() {
        String procura = filtro.toLowerCase(Locale.ROOT).replace(' ', '_');
        nomes = Conversor.listar(ItensDinamicos.pasta()).keySet().stream()
                .filter(n -> !n.equals("item") && n.contains(procura))
                .toList();
        int ultima = Math.max(0, (nomes.size() - 1) / POR_PAGINA);
        pagina = Math.min(pagina, ultima);
        for (int i = 0; i < celulas.size(); i++)
            celulas.get(i).visible = pagina * POR_PAGINA + i < nomes.size();
        anterior.active = pagina > 0;
        proxima.active = pagina < ultima;
    }

    private void mudarPagina(int passo) {
        pagina = Math.max(0, pagina + passo);
        atualizar();
    }

    private void pegar(int celula) {
        int i = pagina * POR_PAGINA + celula;
        if (i >= nomes.size() || minecraft.player == null) return;
        if (!editar) minecraft.player.connection.sendCommand("itens pegar " + nomes.get(i));
        else minecraft.setScreen(new EditorScreen(this, nomes.get(i)));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        super.render(g, mouseX, mouseY, parcial);
        g.drawCenteredString(font, title, width / 2, topo + 2, 0xFFFFFFFF);
        if (nomes.isEmpty())
            g.drawCenteredString(font, "Nenhum item encontrado", width / 2, topo + 100, 0xFFAAAAAA);

        for (int i = 0; i < celulas.size(); i++) {
            Button b = celulas.get(i);
            if (!b.visible) continue;
            String nome = nomes.get(pagina * POR_PAGINA + i);
            ItemStack pilha = new ItemStack(ItensDinamicos.ITEM);
            pilha.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ItensDinamicos.ID, nome));
            // Modelos grandes ficam recortados dentro da celula.
            g.enableScissor(b.getX() + 1, b.getY() + 1, b.getX() + b.getWidth() - 1, b.getY() + b.getHeight() - 1);
            g.renderItem(pilha, b.getX() + 9, b.getY() + 9);
            g.disableScissor();
            if (b.isHovered())
                g.setTooltipForNextFrame(font, Component.literal(nome.replace('_', ' ')), mouseX, mouseY);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
