package experimentos;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import ag.AlgoritmoGenetico;
import ag.Configuracao;
import fase.GeradorFase;
import fase.Layout;
import fase.Ponto;
import fase.ProblemaLayout;
import fase.ProblemaLayoutLinhaReta;
import grafos.AEstrela;
import grafos.GradeCaminhada;
import jogo.Regras;
import mundo.ConsultaAltura;
import terreno.GeradorTerreno;
import terreno.PerfilTerreno;
import util.Caminhos;

/**
 * Mede o que o A* acrescenta ao AG da fase. Programa à parte, sem janela e sem OpenGL.
 *
 * Para cada seed gera o relevo (o mesmo AG do jogo) e monta cinco layouts sobre ele:
 *   1. AG com A*       - o do jogo: a progressão das provas é medida pelo caminho do A*;
 *   2. AG linha reta   - o mesmo AG, com a progressão medida em linha reta (sem o A*);
 *   3. Busca aleatória - sem AG: o melhor de tantos sorteios quantas avaliações o AG faz, pela
 *                        mesma aptidão do jogo (mostra se a evolução faz diferença ou se bastava sortear);
 *   4. Sorteio ligado  - sem AG: um único sorteio de sete pontos na maior região caminhável;
 *   5. Sorteio livre   - sem AG e sem grade: sete pontos sorteados no mapa inteiro.
 * Depois avalia os cinco DO MESMO JEITO, com o A* de verdade: se todos os pontos estão ligados à
 * Univali, o comprimento do caminho até cada prova e a aptidão completa do jogo. O erro do caminho
 * é medido duas vezes: na grade de 4 m (a que o AG usa) e na de 2 m (a das trilhas, que o AG nunca viu).
 *
 * O relevo pode ser o do jogo ou um dos experimentais (ver ExperimentoRelevoCaminho):
 *   jogo          - o perfil FLORESTA, como o jogo gera;
 *   agua          - mais água (22%), sem o termo de caminho (o controle);
 *   agua+caminho  - mais água, com o relevo evoluído também pela tortuosidade.
 *
 * Uso: ExperimentoAEstrela [quantas seeds] [arquivo .csv de saída] [relevo]
 */
public final class ExperimentoAEstrela {

	/** Os mesmos valores com que a tela de carregamento monta o chão: 1 m entre pontos, alturas em centímetros. */
	private static final float METROS_ENTRE_PONTOS = 1f, METROS_POR_UNIDADE = 0.01f;

	/** O alvo de tortuosidade do relevo "agua+caminho" (1,25 = caminhos 25% mais longos que o livre). */
	private static final double ALVO_TORTUOSIDADE = 1.25;

	private static final String[] CONDICOES = { "AG com A*", "AG linha reta", "Busca aleatória", "Sorteio ligado",
			"Sorteio livre" };

	/** Quantas aptidões o AG calcula numa rodada: a população inicial e, a cada geração, todos menos o melhor (que passa direto). */
	private static final int AVALIACOES_DO_AG = GeradorFase.POPULACAO + GeradorFase.GERACOES * (GeradorFase.POPULACAO - 1);

	/** O que foi medido de um layout. */
	private record Medida(boolean jogavel4m, boolean jogavel2m, double aptidao, double progressao, double erroMetros,
			double erroMetros2m, double desvio, double milissegundos) {}

	private ExperimentoAEstrela() {}

	public static void main(String[] args) throws IOException {
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 100;
		File saida = args.length > 1 ? new File(Caminhos.pastaBase(), args[1]) : null;
		String relevo = args.length > 2 ? args[2] : "jogo";

		Map<String, List<Medida>> medidas = new LinkedHashMap<>();
		for (String c : CONDICOES) medidas.put(c, new ArrayList<>());
		List<String> linhas = new ArrayList<>();
		linhas.add("seed,condicao,jogavel_4m,jogavel_2m,aptidao,progressao,erro_metros,erro_metros_2m,desvio_caminho,ms,caminhavel,maior_regiao");
		int semLugar = 0;

		for (long seed = 1; seed <= seeds; seed++) {
			int[][] alturas = switch (relevo) {
			case "jogo" -> GeradorTerreno.gerar(PerfilTerreno.FLORESTA, seed, (geracao, terreno, fitness) -> {});
			case "agua" -> ExperimentoRelevoCaminho.alturas(ExperimentoRelevoCaminho.perfilAgua(), false, 0, seed);
			case "agua+caminho" -> ExperimentoRelevoCaminho.alturas(ExperimentoRelevoCaminho.perfilAgua(), true,
					ALVO_TORTUOSIDADE, seed);
			default -> throw new IllegalArgumentException("relevo desconhecido: " + relevo);
			};
			ConsultaAltura chao = new ConsultaAltura(alturas, METROS_ENTRE_PONTOS, METROS_POR_UNIDADE);
			GradeCaminhada grade = new GradeCaminhada(chao, 4);   // a grade em que o AG trabalha
			GradeCaminhada fina = new GradeCaminhada(chao, 2);    // a grade das trilhas finais
			ProblemaLayout juiz = new ProblemaLayout(grade, chao); // dá a aptidão completa a qualquer layout
			if (!juiz.temLugar()) {
				semLugar++;
				continue;
			}

			long semente = seed * 7 + 11; // a mesma conta do GeradorFase
			Layout[] layouts = new Layout[CONDICOES.length];
			double[] tempos = new double[CONDICOES.length];

			long t0 = System.nanoTime();
			layouts[0] = evoluir(new ProblemaLayout(grade, chao), semente);
			tempos[0] = (System.nanoTime() - t0) / 1e6;

			t0 = System.nanoTime();
			layouts[1] = evoluir(new ProblemaLayoutLinhaReta(grade, chao), semente);
			tempos[1] = (System.nanoTime() - t0) / 1e6;

			t0 = System.nanoTime();
			layouts[2] = melhorSorteio(new ProblemaLayout(grade, chao), semente);
			tempos[2] = (System.nanoTime() - t0) / 1e6;

			layouts[3] = juiz.criarAleatorio(new Random(semente));
			layouts[4] = sortearNoMapa(chao.tamanho(), new Random(semente));
			double[] regioes = regioes(grade);

			for (int c = 0; c < CONDICOES.length; c++) {
				Medida m = medir(layouts[c], grade, fina, juiz, tempos[c]);
				medidas.get(CONDICOES[c]).add(m);
				linhas.add(String.format(Locale.ROOT, "%d,%s,%d,%d,%.4f,%.4f,%.2f,%.2f,%.3f,%.1f,%.4f,%.4f", seed,
						CONDICOES[c], m.jogavel4m() ? 1 : 0, m.jogavel2m() ? 1 : 0, m.aptidao(), m.progressao(), m.erroMetros(),
						m.erroMetros2m(), m.desvio(), m.milissegundos(), regioes[0], regioes[1]));
			}
			System.err.printf("seed %d de %d%n", seed, seeds);
		}

		if (saida != null) {
			saida.getParentFile().mkdirs();
			try (PrintWriter w = new PrintWriter(saida, StandardCharsets.UTF_8)) {
				linhas.forEach(w::println);
			}
		}
		System.out.println();
		System.out.println("Relevo: " + relevo);
		resumir(medidas, seeds, semLugar, saida);
	}

	/** Roda o AG da fase com os mesmos parâmetros do jogo (40 indivíduos, 60 gerações, mutação 0,6, torneio de 3). */
	private static Layout evoluir(ProblemaLayout problema, long semente) {
		Configuracao config = new Configuracao(GeradorFase.POPULACAO, GeradorFase.GERACOES, 0.6, 3);
		return new AlgoritmoGenetico<>(problema, config, new Random(semente)).executar((g, melhor, fitness) -> {});
	}

	/** Sem evolução: sorteia tantos layouts quantas avaliações o AG faz e fica com o de maior aptidão. */
	private static Layout melhorSorteio(ProblemaLayout problema, long semente) {
		Random random = new Random(semente);
		Layout melhor = null;
		double maior = -1;
		for (int i = 0; i < AVALIACOES_DO_AG; i++) {
			Layout l = problema.criarAleatorio(random);
			double f = problema.fitness(l);
			if (f > maior) {
				maior = f;
				melhor = l;
			}
		}
		return melhor;
	}

	/** {fração das células em que dá para andar, fração das células que estão na maior região ligada}. */
	private static double[] regioes(GradeCaminhada g) {
		Map<Integer, Integer> tamanhos = new java.util.HashMap<>();
		int caminhaveis = 0;
		for (int j = 0; j < g.lado; j++) {
			for (int i = 0; i < g.lado; i++) {
				if (g.componente(i, j) < 0) continue;
				caminhaveis++;
				tamanhos.merge(g.componente(i, j), 1, Integer::sum);
			}
		}
		double total = (double) g.lado * g.lado;
		return new double[] { caminhaveis / total, tamanhos.values().stream().mapToInt(Integer::intValue).max().orElse(0) / total };
	}

	/** Sete pontos em qualquer lugar do mapa, sem perguntar à grade se dá para andar ali. */
	private static Layout sortearNoMapa(float tamanho, Random random) {
		Ponto[] p = new Ponto[Layout.PONTOS];
		for (int i = 0; i < p.length; i++) p[i] = new Ponto(random.nextFloat() * tamanho, random.nextFloat() * tamanho);
		return Layout.deVetor(p);
	}

	/**
	 * Avalia um layout com o A* de verdade, venha ele de onde vier.
	 *  - jogável: os sete pontos ligados à Univali (na grade de 4 m e na de 2 m);
	 *  - progressão: o termo da aptidão do jogo, de 0 a 1, com os caminhos reais;
	 *  - erro: a média, em metros, de quanto cada caminho ficou longe da meta (70, 130 e 190 m);
	 *  - desvio: caminho dividido pela linha reta, na média das três provas (1 = caminho reto).
	 * Sem caminho até alguma prova, o erro e o desvio ficam sem valor (NaN).
	 */
	private static Medida medir(Layout l, GradeCaminhada grade, GradeCaminhada fina, ProblemaLayout juiz, double ms) {
		Ponto u = l.univali();
		float[] caminhos = new float[3];
		double desvio = 0;
		boolean temCaminho = true;
		for (int i = 0; i < 3; i++) {
			Ponto p = l.provas().get(i);
			AEstrela.Caminho c = AEstrela.buscar(grade, u.x(), u.z(), p.x(), p.z(), Regras.CUSTO_INCLINACAO);
			caminhos[i] = c == null ? 0 : c.comprimento();
			if (c == null) temCaminho = false;
			else desvio += c.comprimento() / Math.max(1f, u.distancia(p));
		}
		Arrays.sort(caminhos);
		double progressao = 0, erro = 0;
		for (int i = 0; i < 3; i++) {
			float alvo = Regras.PROGRESSAO_PROVAS[i];
			progressao += Math.max(0, 1 - Math.abs(caminhos[i] - alvo) / alvo) / 3;
			erro += Math.abs(caminhos[i] - alvo) / 3;
		}
		return new Medida(todosLigados(grade, l), todosLigados(fina, l), juiz.fitness(l), progressao,
				temCaminho ? erro : Double.NaN, erroNaGrade(fina, l), temCaminho ? desvio / 3 : Double.NaN, ms);
	}

	/** O erro médio dos caminhos em relação às metas, medido numa grade qualquer. NaN se faltar algum caminho. */
	private static double erroNaGrade(GradeCaminhada g, Layout l) {
		Ponto u = l.univali();
		float[] caminhos = new float[3];
		for (int i = 0; i < 3; i++) {
			Ponto p = l.provas().get(i);
			AEstrela.Caminho c = AEstrela.buscar(g, u.x(), u.z(), p.x(), p.z(), Regras.CUSTO_INCLINACAO);
			if (c == null) return Double.NaN;
			caminhos[i] = c.comprimento();
		}
		Arrays.sort(caminhos);
		double erro = 0;
		for (int i = 0; i < 3; i++) erro += Math.abs(caminhos[i] - Regras.PROGRESSAO_PROVAS[i]) / 3;
		return erro;
	}

	private static boolean todosLigados(GradeCaminhada g, Layout l) {
		for (int i = 0; i < Layout.PONTOS; i++) {
			if (!g.ligados(l.univali().x(), l.univali().z(), l.ponto(i).x(), l.ponto(i).z())) return false;
		}
		return true;
	}

	// ---------- o resumo ----------

	private static void resumir(Map<String, List<Medida>> medidas, int seeds, int semLugar, File saida) {
		System.out.println();
		System.out.printf("Experimento: o que o A* acrescenta ao AG da fase (%d seeds, %d sem região caminhável)%n", seeds,
				semLugar);
		System.out.printf(Locale.ROOT, "%-15s %9s %9s %14s %14s %12s %12s %8s %9s%n", "condição", "jogáv.4m", "jogáv.2m",
				"aptidão", "progressão", "erro 4m (m)", "erro 2m (m)", "desvio", "tempo ms");
		for (var e : medidas.entrySet()) {
			List<Medida> m = e.getValue();
			System.out.printf(Locale.ROOT, "%-15s %8.0f%% %8.0f%% %14s %14s %12s %12s %8.2f %9.0f%n", e.getKey(),
					100 * media(m.stream().mapToDouble(x -> x.jogavel4m() ? 1 : 0).toArray()),
					100 * media(m.stream().mapToDouble(x -> x.jogavel2m() ? 1 : 0).toArray()),
					mediaEDesvio(m.stream().mapToDouble(Medida::aptidao).toArray(), "%.3f"),
					mediaEDesvio(m.stream().mapToDouble(Medida::progressao).toArray(), "%.3f"),
					mediaEDesvio(m.stream().mapToDouble(Medida::erroMetros).filter(v -> !Double.isNaN(v)).toArray(), "%.1f"),
					mediaEDesvio(m.stream().mapToDouble(Medida::erroMetros2m).filter(v -> !Double.isNaN(v)).toArray(), "%.1f"),
					media(m.stream().mapToDouble(Medida::desvio).filter(v -> !Double.isNaN(v)).toArray()),
					media(m.stream().mapToDouble(Medida::milissegundos).toArray()));
		}

		// a comparação que interessa, seed a seed: o mesmo relevo, com e sem o A* na aptidão
		List<Medida> com = medidas.get(CONDICOES[0]), sem = medidas.get(CONDICOES[1]);
		int ganhou = 0, empatou = 0, perdeu = 0;
		double[] diferencas = new double[com.size()];
		for (int i = 0; i < com.size(); i++) {
			diferencas[i] = sem.get(i).erroMetros() - com.get(i).erroMetros();
			if (Math.abs(diferencas[i]) < 0.5) empatou++;
			else if (diferencas[i] > 0) ganhou++;
			else perdeu++;
		}
		System.out.println();
		System.out.printf("Erro da progressão, seed a seed (AG com A* contra AG linha reta): menor em %d, igual em %d, maior em %d%n",
				ganhou, empatou, perdeu);
		System.out.printf("Diferença média: %s m a favor do A* (média ± desvio padrão das diferenças)%n",
				mediaEDesvio(diferencas, "%.1f"));
		if (saida != null) System.out.println("Dados por seed em " + saida.getPath());
	}

	private static double media(double[] v) {
		return v.length == 0 ? Double.NaN : Arrays.stream(v).average().orElse(Double.NaN);
	}

	private static String mediaEDesvio(double[] v, String formato) {
		double m = media(v), soma = 0;
		for (double x : v) soma += (x - m) * (x - m);
		double dp = v.length < 2 ? 0 : Math.sqrt(soma / (v.length - 1));
		return String.format(Locale.ROOT, formato + " ± " + formato, m, dp);
	}
}
