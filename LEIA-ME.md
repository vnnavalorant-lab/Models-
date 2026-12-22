# Itens Dinamicos (Fabric 1.21.11)

## Compilar (sem instalar nada)
1. Crie um repositorio no GitHub.
2. Envie todo o conteudo desta pasta, incluindo a pasta oculta `.github`.
3. Abra a aba **Actions**, espere "Compilar mod" terminar e baixe **mod-jar**.
4. Coloque o `.jar` de dentro na pasta `mods`.

## Painel
Aperte **I** (configuravel em Controles) para abrir o painel. Precisa de cheats/OP para pegar itens.

No painel, clique com o botao direito em um item .bbmodel (ou mude o botao de baixo para AJUSTAR)
para mover, girar ou redimensionar com o gizmo. "Salvar" grava em `itens_dinamicos/ajustes.json`.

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
