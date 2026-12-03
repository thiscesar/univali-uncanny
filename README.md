# Univali Uncanny

Jogo de terror em primeira pessoa feito em **Java + LWJGL 3 (OpenGL 3.3)** para a disciplina de
Computação Gráfica da **Univali**, construído sobre o projeto de OpenGL do professor.

<p align="center">
  <img src="imagens/menu.jpg" width="49%" alt="O menu: a Univali à noite, entre as árvores">
  <img src="imagens/corredor.jpg" width="49%" alt="O corredor da Univali, com a escopeta e a lanterna">
</p>

Você acorda na carteira, sozinho, com o relógio parado em 23:58. O professor não aceita ninguém
sem as três provas (**M1, M2 e M3**), e elas estão perdidas na floresta em volta do campus. No
balcão do saguão, uma escopeta e a carta de quem tentou sair antes de você.

A floresta é dos **Jubilados**, alunos que estouraram o prazo do curso e nunca saíram de lá. Eles
rondam entre as árvores — às vezes só os olhos verdes aparecem na neblina — e, de tempos em
tempos, um deles vem caçar: você ouve ele sussurrando antes, e ele ouve quem corre e enxerga a luz
da lanterna de longe. Apontar a lanterna para um deles o faz recuar, encarando você; insistir é
provocar. Se te pegar, reprovado. A escopeta não o mata, só derruba.

E na volta, com as provas, o **Dragon Knight** espera dentro da Univali: ele avança pelos
corredores em zigue-zague, desvia da mira e só cai com três tiros bons.

Cada partida tem um mapa diferente: o relevo e a posição das provas, das caixas de munição e da
Univali são gerados por **algoritmo genético**, com o **A\*** garantindo que tudo é alcançável.

## Baixar e jogar

Baixe a versão mais recente em **[Releases](https://github.com/thiscesar/univali-uncanny/releases/latest)**.
Não precisa instalar Java: ele já vem dentro do pacote.

| Sistema | Como abrir |
|---|---|
| **Windows** | Extraia o `UnivaliUncanny-windows.zip` e clique duas vezes em `UnivaliUncanny.exe`. Se aparecer "o Windows protegeu o computador", clique em *Mais informações* → *Executar assim mesmo* (o programa não tem assinatura digital). |
| **Linux** | Extraia o `UnivaliUncanny-linux.tar.gz` e abra `UnivaliUncanny/bin/UnivaliUncanny`. Para ter o atalho com ícone no menu de aplicativos, rode uma vez `./criar-atalho-linux.sh` dentro da pasta. |

Requisitos: placa de vídeo com **OpenGL 3.3** e cerca de **1 GB de memória livre**.

## Controles

| Ação | Tecla |
|---|---|
| Andar / olhar | W A S D / mouse |
| Correr | Shift |
| Atirar / recarregar | botão esquerdo / R |
| Lanterna | F |
| Usar (portas, crachá, professor, provas, caixas) | E |
| Pular a introdução | Enter ou Espaço |
| Pausa | ESC |
| Tela cheia / janela | F11 |

## Como funciona

- **Terreno e fase por algoritmo genético** (`ag`, `terreno`, `fase`): um AG genérico evolui o
  relevo (água, montanhas, rugosidade, tamanho dos lagos) e outro posiciona provas, caixas e o
  prédio, premiando distância e progressão.
- **A\*** (`grafos`): busca em grade sobre o relevo, usada para validar que toda fase é jogável e
  para o Jubilado andar pela floresta desviando de morros, água e da Univali.
- **Monstros MD2** (`md2`, `entidades`): leitor do formato do Quake II, com a interpolação entre
  quadros feita no shader. O Jubilado tem uma máquina de estados (vagando, desconfiado, caçando,
  procurando, caído, atacando, recuando, fugindo) com visão em cone bloqueada pelos troncos e
  audição; na caçada ele dá botes e fareja o jogador até o fim, e quem só ronda recua encarando
  quando é iluminado, mas, provocado, vira caçador.
- **Diretor de sustos** (`jogo.DiretorDeSustos`): controla o ritmo da floresta — calmaria, caçada,
  calmaria —, com mais caçadas (às vezes dois Jubilados juntos) perto do fim, sem nunca deixar a
  partida muito tempo sem nada acontecer.
- **O chefão** (`entidades.DragonKnight`): dentro do prédio, anda pelo A* numa grade montada a
  partir das paredes e dos móveis (`grafos.PlantaInterna`), em zigue-zague; percebe a mira e pula
  para o lado; a cada tiro bom, sangra, recua, some e volta por outro corredor.
- **Renderização** (`render`, `shaders`): texture splatting no terreno, neblina exponencial,
  lanterna com sombras (shadow mapping com PCF), árvores com instancing, escopeta como viewmodel,
  normal mapping e pós-processamento (vinheta, granulado e um filtro opcional no estilo PS1).
- **Desempenho**: o terreno usa a malha do professor estendida com índices e dividida em blocos
  (só os blocos à vista são desenhados), o prédio é desenhado antes do terreno para a placa
  descartar o chão escondido, há culling de faces traseiras, as árvores vão da frente para trás
  e o AG do relevo usa todos os núcleos (o mesmo mapa para cada seed, em um terço do tempo).
- **Som 3D** (`audio`): OpenAL com OGG (stb_vorbis); o que não tem arquivo gravado é sintetizado
  por código.
- **Telas** (`telas`): menu, carregamento (música e glitch enquanto o mapa é gerado), jogo, pausa,
  carta, vitória e derrota.

O código original do professor está em `main`, `obj`, `shaders`, `util`, `dados` e `Model`; cada
alteração nele está marcada no código com `// ALTERADO`.

## Rodar pelo código

Precisa de **Java 17+** e **Maven**. Rode sempre a partir da raiz do projeto:

```bash
mvn -q compile exec:java -Dexec.mainClass=main.Main3D
```

Testes automatizados (AG, A\*, MD2, regras, nota e outras partes de lógica):

```bash
mvn test
```

Prévia em 2D do terreno gerado pelo AG: classe `MainTerrenoPrevia` (argumento `floresta` para o
terreno do jogo).

## Gerar os pacotes

```bash
bash empacotamento/empacotar.sh
```

Gera `dist/UnivaliUncanny-linux.tar.gz` com `jpackage`. No Windows, o equivalente é
`empacotamento\empacotar.ps1`. Uma tag `v*` enviada ao GitHub gera os dois pacotes e cria a
Release automaticamente (`.github/workflows/pacotes.yml`).

## Autores

**Cesar Luiz de Sousa Júnior** e **Vitor Borges Paes**, Ciência da Computação, Univali, Campus
Kobrasol.

Modelos, sons, fontes e bibliotecas de terceiros estão listados com autores e licenças em
[`creditos.txt`](creditos.txt) (também visíveis no menu do jogo).
