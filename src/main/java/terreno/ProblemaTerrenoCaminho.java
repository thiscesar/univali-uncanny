package terreno;

import java.util.HashMap;
import java.util.Map;

import grafos.AEstrela;
import grafos.GradeCaminhada;

/**
 * O problema do relevo com um termo a mais na aptidão: o CAMINHO.
 *
 * O ProblemaTerreno só olha quanto há de água e quão acidentado é o mapa. Ele acerta esses alvos
 * e, mesmo assim, entrega um campo aberto: dá para ir de qualquer ponto a qualquer outro quase em
 * linha reta. Aqui o relevo também é avaliado pelo quanto obriga a contornar:
 *
 *  - tortuosidade: para alguns pares de pontos fixos, o caminho do A* dividido pelo menor caminho
 *    que a grade permitiria sem obstáculos. O alvo é um valor acima de 1 (1,25 = 25% de desvio);
 *  - ligação: a parte caminhável precisa continuar sendo uma região só (sem ilhas).
 *
 * Para caber nas milhares de avaliações do AG, a medida é feita numa grade grossa montada direto
 * do mapa pequeno que o AG evolui (uma célula a cada duas amostras), com as mesmas regras do jogo
 * para o que é caminhável: fora da água, declive menor que o máximo e longe da borda.
 *
 * Experimental: o jogo não usa esta classe (ver experimentos.ExperimentoRelevoCaminho).
 */
public class ProblemaTerrenoCaminho extends ProblemaTerreno {

	/** Quanto cada unidade de erro de tortuosidade e de ligação pesa, na mesma escala dos erros do ProblemaTerreno. */
	public static final double PESO_CAMINHO = 2.0, PESO_LIGACAO = 2.0;

	/** O resultado da medida de caminho de um relevo. */
	public record Caminho(double tortuosidade, double ligacao) {}

	private final int tamanho;          // amostras por lado do mapa evoluído
	private final float metrosAmostra;  // metros entre duas amostras
	private final float escalaVertical; // metros por unidade de altura
	private final double alvoTortuosidade;
	private final int lado;             // células por lado da grade grossa
	private final float celula;         // metros por célula
	/** Os pares de pontos entre os quais o caminho é medido, em células: {i0, j0, i1, j1}. Sempre os mesmos. */
	private final int[][] pares;

	/**
	 * @param perfil            de onde vêm o tamanho do mapa, os alvos de água e rugosidade e a escala vertical
	 * @param alvoTortuosidade  o desvio desejado (1,25 = caminhos 25% mais longos que o livre)
	 */
	public ProblemaTerrenoCaminho(PerfilTerreno perfil, double alvoTortuosidade) {
		super(perfil.tamanhoEvolucao(), perfil.alvoAgua(), perfil.alvoMontanha(), perfil.alvoRugosidade(), perfil.maiorLago());
		this.tamanho = perfil.tamanhoEvolucao();
		float metrosMapa = perfil.tamanhoFinal() - 1; // o perfil do jogo tem 1 m entre os pontos finais
		this.metrosAmostra = metrosMapa / (tamanho - 1);
		this.escalaVertical = perfil.escalaVertical();
		this.alvoTortuosidade = alvoTortuosidade;
		this.lado = tamanho / 2;
		this.celula = metrosMapa / lado;
		this.pares = montarPares();
	}

	/**
	 * Nove pontos de referência numa malha 3 x 3 (a 25%, 50% e 75% do mapa); entram os pares que
	 * não são vizinhos na malha, para o caminho ser longo (150 m ou mais num mapa de 300 m).
	 */
	private int[][] montarPares() {
		int[] posicoes = { lado / 4, lado / 2, 3 * lado / 4 };
		java.util.List<int[]> lista = new java.util.ArrayList<>();
		for (int a = 0; a < 9; a++) {
			for (int b = a + 1; b < 9; b++) {
				int ai = a % 3, aj = a / 3, bi = b % 3, bj = b / 3;
				if (Math.max(Math.abs(ai - bi), Math.abs(aj - bj)) < 2) continue;
				lista.add(new int[] { posicoes[ai], posicoes[aj], posicoes[bi], posicoes[bj] });
			}
		}
		return lista.toArray(new int[0][]);
	}

	@Override
	public double fitness(Terreno t) {
		double erro = (1.0 / super.fitness(t) - 1.0) / 10.0; // desfaz a conta do ProblemaTerreno: volta ao erro
		Caminho c = medirCaminho(t);
		erro += PESO_CAMINHO * Math.abs(c.tortuosidade() - alvoTortuosidade) + PESO_LIGACAO * (1 - c.ligacao());
		return 1.0 / (1.0 + 10 * erro);
	}

	/** A tortuosidade e a ligação do relevo, na grade grossa. Só lê o terreno: pode rodar em paralelo. */
	public Caminho medirCaminho(Terreno t) {
		boolean[] livre = new boolean[lado * lado];
		for (int j = 0; j < lado; j++) {
			for (int i = 0; i < lado; i++) {
				livre[j * lado + i] = caminhavel(t, Math.min(tamanho - 1, 2 * i + 1), Math.min(tamanho - 1, 2 * j + 1));
			}
		}
		GradeCaminhada g = GradeCaminhada.deLivres(celula, lado,
				(x, z) -> livre[Math.min(lado - 1, (int) (z / celula)) * lado + Math.min(lado - 1, (int) (x / celula))]);

		Map<Integer, Integer> tamanhos = new HashMap<>();
		int caminhaveis = 0;
		for (int j = 0; j < lado; j++) {
			for (int i = 0; i < lado; i++) {
				if (g.componente(i, j) < 0) continue;
				caminhaveis++;
				tamanhos.merge(g.componente(i, j), 1, Integer::sum);
			}
		}
		if (caminhaveis == 0) return new Caminho(1, 0);
		int maior = tamanhos.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
		double ligacao = (double) tamanhos.get(maior) / caminhaveis;

		double soma = 0;
		int medidos = 0;
		for (int[] par : pares) {
			int[] a = maisProxima(g, par[0], par[1], maior), b = maisProxima(g, par[2], par[3], maior);
			if (a == null || b == null) continue;
			int di = Math.abs(a[0] - b[0]), dj = Math.abs(a[1] - b[1]);
			if (di + dj == 0) continue;
			AEstrela.Caminho c = AEstrela.buscar(g, a[0], a[1], b[0], b[1], 0f);
			if (c == null) continue; // a grade liga pela diagonal, o A* não corta quina
			double livreMetros = (Math.max(di, dj) + (Math.sqrt(2) - 1) * Math.min(di, dj)) * celula;
			soma += c.comprimento() / livreMetros;
			medidos++;
		}
		return new Caminho(medidos == 0 ? 1 : soma / medidos, ligacao);
	}

	/** As regras do jogo (GradeCaminhada), aplicadas à amostra (x, y) do mapa evoluído. */
	private boolean caminhavel(Terreno t, int x, int y) {
		float margem = GradeCaminhada.MARGEM_BORDA / metrosAmostra;
		if (x < margem || y < margem || x > tamanho - 1 - margem || y > tamanho - 1 - margem) return false;
		if ((t.alturaEm(x, y) - Terreno.NIVEL_AGUA) * escalaVertical <= 0.05f) return false;
		int x0 = Math.max(0, x - 1), x1 = Math.min(tamanho - 1, x + 1), y0 = Math.max(0, y - 1), y1 = Math.min(tamanho - 1, y + 1);
		double dx = (t.alturaEm(x1, y) - t.alturaEm(x0, y)) * escalaVertical / ((x1 - x0) * metrosAmostra);
		double dz = (t.alturaEm(x, y1) - t.alturaEm(x, y0)) * escalaVertical / ((y1 - y0) * metrosAmostra);
		return Math.toDegrees(Math.atan(Math.hypot(dx, dz))) < GradeCaminhada.DECLIVE_MAXIMO;
	}

	/** A célula da componente dada mais perto de (ci, cj), procurando em anéis cada vez maiores. */
	private int[] maisProxima(GradeCaminhada g, int ci, int cj, int componente) {
		if (g.componente(ci, cj) == componente) return new int[] { ci, cj };
		for (int raio = 1; raio < lado; raio++) {
			for (int j = cj - raio; j <= cj + raio; j++) {
				for (int i = ci - raio; i <= ci + raio; i++) {
					if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) == raio && g.componente(i, j) == componente) {
						return new int[] { i, j };
					}
				}
			}
		}
		return null;
	}
}
