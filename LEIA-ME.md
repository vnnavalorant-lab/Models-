# Itens Dinamicos (Fabric 1.21.11)

## Compilar (sem instalar nada)
1. Crie um repositorio no GitHub.
2. Envie todo o conteudo desta pasta, incluindo a pasta oculta `.github`.
3. Abra a aba **Actions**, espere "Compilar mod" terminar e baixe **mod-jar**.
4. Coloque o `.jar` de dentro na pasta `mods`.

## Painel
Aperte **I** (configuravel em Controles). A direita fica a lista de itens, a esquerda os valores e o botao
"Pegar" (precisa de cheats/OP), e no meio a previa com o gizmo e o seu braco segurando o item (terceira
pessoa, mao direita). "Salvar" grava em `itens_dinamicos/ajustes.json`; fechar sem salvar desfaz.
Roda do mouse sobre um valor faz ajuste fino.
No topo da previa escolha 3a pessoa, 1a pessoa, Inventario ou Chao; as tres ultimas seguem a 3a
ate voce ajusta-las. "Copiar" e "Colar" levam os ajustes de um item para outro. Arraste arquivos
.bbmodel ou .png para a janela com o painel aberto para importar (nao substitui arquivos existentes).
Ctrl+Z desfaz; Ctrl+Y ou Ctrl+Shift+Z refaz.

## Usar
Instale tambem o **Fabric API** (1.21.11) na pasta `mods`.
1. Abra o jogo uma vez: surge a pasta `itens_dinamicos` dentro de `.minecraft`.
2. Coloque nela arquivos `.png` (item 2D) ou `.bbmodel` (item 3D). Nomes sem espaco nem acento.
3. No jogo, aperte **F3+T** para recarregar.
4. `/itens listar` e `/itens pegar <nome>` (o pegar exige trapaças ativadas / OP).

## Blockbench
- Qualquer formato salvo como `.bbmodel` (Java, Bedrock, Generico, GeckoLib etc.), com a textura embutida.
- Cubos, meshes e rotacoes de grupos sao desenhados. Animacoes nao: o modelo fica na pose parada.
- Outros arquivos (.obj, .gltf, .geo.json...): abra no Blockbench e salve como `.bbmodel`.
- A posicao na mao e no inventario vem da aba **Display**. Formatos sem essa aba usam a posicao padrao de bloco.
- Sem limite de tamanho.
- Substituiu o arquivo? F3+T atualiza os itens que voce ja tem.

## Multiplayer
O servidor e cada jogador precisam do mod e dos mesmos arquivos em `itens_dinamicos`.
