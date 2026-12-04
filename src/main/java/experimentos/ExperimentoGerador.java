package experimentos;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import ag.AlgoritmoGenetico;
import ag.Configuracao;
import fase.GeradorFase;
import fase.Layout;
import fase.ProblemaLayout;
import grafos.AEstrela;
import grafos.GradeCaminhada;
import jogo.Regras;
import mundo.ConsultaAltura;
import terreno.GeradorTerreno;
import terreno.PerfilTerreno;
import terreno.Terreno;
import util.Caminhos;

/**
 * Duas medidas do gerador do jogo, em várias seeds. Programa à parte, sem janela e sem OpenGL.
 *
 *  1. Convergência: a melhor aptidão ao fim de cada geração, nos dois AGs (relevo e fase).
 *     Mostra se as gerações que o jogo roda são suficientes ou se a aptidão ainda estava subindo.
 *  2. Tortuosidade do relevo: o quanto o terreno obriga a contornar. Para pares de pontos a mais
 *     de 80 m, é o caminho do A* dividido pelo menor caminho que a grade permitiria sem nenhum
 *     obstáculo (a distância octile). 1,00 = campo aberto; 1,20 = o caminho fica 20% mais longo.
 *
 * Uso: ExperimentoGerador [quantas seeds] [prefixo dos arquivos .csv de saída]
 */
public final class ExperimentoGerador {

	private static final float METROS_ENTRE_PONTOS = 1f, METROS_POR_UNIDADE = 0.01f;
	/** Quantos pares de pontos entram na tortuosidade de cada mapa, e a distância mínima entre eles em metros. */
	private static final int PARES = 150;
	private static final float DISTANCIA_MINIMA = 80f;

	/** O que foi medido do relevo de uma seed. */
	private record Relevo(double agua, double rugosidade, double obstaculo, double maiorRegiao, double tortuosidade,
			double tortuosidadeP90, double tortuosidadeMaxima, int semCaminho) {}

	private ExperimentoGerador() {}

	public static void main(String[] args) throws IOException {
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 100;
		String prefixo = args.length > 1 ? args[1] : null;

		double[][] curvaRelevo = new double[seeds][GeradorTerreno.GERACOES + 1];
		double[][] curvaFase = new double[seeds][GeradorFase.GERACOES + 1];
		List<Relevo> relevos = new ArrayList<>();

		for (int s = 0; s < seeds; s++) {
			long seed = s + 1;
			double[] curva = curvaRelevo[s];
			Terreno[] ultimo = new Terreno[1];
			int[][] alturas = GeradorTerreno.gerar(PerfilTerreno.FLORESTA, seed, (geracao, terreno, fitness) -> {
				curva[geracao] = fitness;
				ultimo[0] = terreno;
			});
			ConsultaAltura chao = new ConsultaAltura(alturas, METROS_ENTRE_PONTOS, METROS_POR_UNIDADE);
			GradeCaminhada grade = new GradeCaminhada(chao, 4);
			relevos.add(medirRelevo(ultimo[0], chao, grade, seed));

			// o AG da fase, com os mesmos parâmetros e a mesma semente do jogo
			double[] curvaDaFase = curvaFase[s];
			Configuracao config = new Configuracao(GeradorFase.POPULACAO, GeradorFase.GERACOES, 0.6, 3);
			new AlgoritmoGenetico<Layout>(new ProblemaLayout(grade, chao), config, new Random(seed * 7 + 11))
					.executar((geracao, melhor, fitness) -> curvaDaFase[geracao] = fitness);
			System.err.printf("seed %d de %d%n", seed, seeds);
		}

		if (prefixo != null) gravar(prefixo, curvaRelevo, curvaFase, relevos);
		resumirCurva("AG do relevo", curvaRelevo, new int[] { 0, 10, 25, 50, 100, 150, 200, 250, 300 });
		resumirCurva("AG da fase", curvaFase, new int[] { 0, 5, 10, 20, 30, 40, 50, 60 });
		resumirRelevos(relevos);
	}

	/**
	 * Mede o relevo pronto: a água e a rugosidade que o AG entregou (no mapa pequeno que ele evolui),
	 * quanto da área útil é obstáculo, se a parte caminhável é uma região só e a tortuosidade.
	 */
	private static Relevo medirRelevo(Terreno evoluido, ConsultaAltura chao, GradeCaminhada g, long seed) {
		Map<Integer, Integer> tamanhos = new HashMap<>();
		int caminhaveis = 0, areaUtil = 0;
		for (int j = 0; j < g.lado; j++) {
			for (int i = 0; i < g.lado; i++) {
				if (chao.dentroDoMapa(g.centro(i), g.centro(j), GradeCaminhada.MARGEM_BORDA)) areaUtil++;
				if (g.componente(i, j) < 0) continue;
				caminhaveis++;
				tamanhos.merge(g.componente(i, j), 1, Integer::sum);
			}
		}
		int maior = tamanhos.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(-1);
		List<int[]> celulas = new ArrayList<>();
		for (int j = 0; j < g.lado; j++) {
			for (int i = 0; i < g.lado; i++) {
				if (maior >= 0 && g.componente(i, j) == maior) celulas.add(new int[] { i, j });
			}
		}

		// pares sorteados na maior região; os muito próximos são descartados
		Random random = new Random(seed);
		List<Double> razoes = new ArrayList<>();
		int semCaminho = 0;
		for (int tentativa = 0; razoes.size() < PARES && tentativa < 20 * PARES && celulas.size() > 1; tentativa++) {
			int[] a = celulas.get(random.nextInt(celulas.size())), b = celulas.get(random.nextInt(celulas.size()));
			int di = Math.abs(a[0] - b[0]), dj = Math.abs(a[1] - b[1]);
			if (Math.hypot(di, dj) * g.celula < DISTANCIA_MINIMA) continue;
			AEstrela.Caminho c = AEstrela.buscar(g, a[0], a[1], b[0], b[1], Regras.CUSTO_INCLINACAO);
			if (c == null) {
				// a grade junta regiões pela diagonal, mas o A* não corta quina: às vezes não há caminho
				semCaminho++;
				continue;
			}
			double livre = (Math.max(di, dj) + (Math.sqrt(2) - 1) * Math.min(di, dj)) * g.celula;
			razoes.add(c.comprimento() / livre);
		}
		Collections.sort(razoes);
		double media = razoes.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
		double p90 = razoes.isEmpty() ? Double.NaN : razoes.get((int) (razoes.size() * 0.9));
		double maxima = razoes.isEmpty() ? Double.NaN : razoes.get(razoes.size() - 1);
		return new Relevo(evoluido.fracaoAbaixo(Terreno.NIVEL_AGUA), evoluido.rugosidade(),
				areaUtil == 0 ? 1 : 1 - (double) caminhaveis / areaUtil,
				caminhaveis == 0 ? 0 : (double) tamanhos.get(maior) / caminhaveis, media, p90, maxima, semCaminho);
	}

	// ---------- saída ----------

	private static void gravar(String prefixo, double[][] curvaRelevo, double[][] curvaFase, List<Relevo> relevos)
			throws IOException {
		File convergencia = new File(Caminhos.pastaBase(), prefixo + "-convergencia.csv");
		convergencia.getParentFile().mkdirs();
		try (PrintWriter w = new PrintWriter(convergencia, StandardCharsets.UTF_8)) {
			w.println("seed,ag,geracao,aptidao");
			for (int s = 0; s < curvaRelevo.length; s++) {
				for (int g = 0; g < curvaRelevo[s].length; g++) w.printf(Locale.ROOT, "%d,relevo,%d,%.5f%n", s + 1, g, curvaRelevo[s][g]);
				for (int g = 0; g < curvaFase[s].length; g++) w.printf(Locale.ROOT, "%d,fase,%d,%.5f%n", s + 1, g, curvaFase[s][g]);
			}
		}
		File relevo = new File(Caminhos.pastaBase(), prefixo + "-relevo.csv");
		try (PrintWriter w = new PrintWriter(relevo, StandardCharsets.UTF_8)) {
			w.println("seed,agua,rugosidade,obstaculo,maior_regiao,tortuosidade,tortuosidade_p90,tortuosidade_max,pares_sem_caminho");
			for (int s = 0; s < relevos.size(); s++) {
				Relevo r = relevos.get(s);
				w.printf(Locale.ROOT, "%d,%.4f,%.5f,%.4f,%.4f,%.4f,%.4f,%.4f,%d%n", s + 1, r.agua(), r.rugosidade(), r.obstaculo(),
						r.maiorRegiao(), r.tortuosidade(), r.tortuosidadeP90(), r.tortuosidadeMaxima(), r.semCaminho());
			}
		}
		System.out.println("Dados em " + convergencia.getPath() + " e " + relevo.getPath());
	}

	/** A aptidão em algumas gerações (média ± desvio padrão entre as seeds) e quando cada seed chegou perto do valor final. */
	private static void resumirCurva(String nome, double[][] curvas, int[] geracoes) {
		System.out.println();
		System.out.println(nome + ": melhor aptidão por geração (média ± desvio padrão, mínimo entre as seeds)");
		for (int g : geracoes) {
			double[] v = new double[curvas.length];
			for (int s = 0; s < curvas.length; s++) v[s] = curvas[s][g];
			System.out.printf(Locale.ROOT, "  geração %3d: %s  (mínimo %.4f)%n", g, mediaEDesvio(v, "%.4f"), Arrays.stream(v).min().orElse(0));
		}
		// em que geração a seed alcançou 99% da aptidão com que terminou
		int ultima = curvas[0].length - 1;
		double[] chegou = new double[curvas.length];
		for (int s = 0; s < curvas.length; s++) {
			int g = 0;
			while (curvas[s][g] < 0.99 * curvas[s][ultima]) g++;
			chegou[s] = g;
		}
		double[] ordenado = chegou.clone();
		Arrays.sort(ordenado);
		System.out.printf(Locale.ROOT, "  geração em que chegou a 99%% do valor final: mediana %.0f, 90%% das seeds até %.0f, a mais lenta %.0f (de %d)%n",
				ordenado[ordenado.length / 2], ordenado[(int) (ordenado.length * 0.9)], ordenado[ordenado.length - 1], ultima);
		// quanto a aptidão ainda subiu no último décimo das gerações
		double[] ganho = new double[curvas.length];
		for (int s = 0; s < curvas.length; s++) ganho[s] = curvas[s][ultima] - curvas[s][ultima - ultima / 10];
		System.out.printf(Locale.ROOT, "  ganho nas últimas %d gerações: %s%n", ultima / 10, mediaEDesvio(ganho, "%.5f"));
	}

	private static void resumirRelevos(List<Relevo> relevos) {
		System.out.println();
		System.out.println("Relevo entregue (" + relevos.size() + " seeds): média ± desvio padrão [mínimo a máximo]");
		linha("água (alvo " + PerfilTerreno.FLORESTA.alvoAgua() + ")", relevos.stream().mapToDouble(Relevo::agua).toArray(), "%.3f");
		linha("rugosidade (alvo " + PerfilTerreno.FLORESTA.alvoRugosidade() + ")", relevos.stream().mapToDouble(Relevo::rugosidade).toArray(), "%.4f");
		linha("obstáculo na área útil", relevos.stream().mapToDouble(Relevo::obstaculo).toArray(), "%.3f");
		linha("maior região / caminhável", relevos.stream().mapToDouble(Relevo::maiorRegiao).toArray(), "%.3f");
		linha("tortuosidade média do mapa", relevos.stream().mapToDouble(Relevo::tortuosidade).toArray(), "%.3f");
		linha("tortuosidade, par no percentil 90", relevos.stream().mapToDouble(Relevo::tortuosidadeP90).toArray(), "%.3f");
		linha("tortuosidade, pior par", relevos.stream().mapToDouble(Relevo::tortuosidadeMaxima).toArray(), "%.3f");
		System.out.println("  pares sem caminho (ligados na grade, mas não para o A*): "
				+ relevos.stream().mapToInt(Relevo::semCaminho).sum() + " em " + relevos.size() * PARES);
	}

	private static void linha(String nome, double[] v, String formato) {
		System.out.printf(Locale.ROOT, "  %-36s %s  [" + formato + " a " + formato + "]%n", nome, mediaEDesvio(v, formato),
				Arrays.stream(v).min().orElse(Double.NaN), Arrays.stream(v).max().orElse(Double.NaN));
	}

	private static String mediaEDesvio(double[] v, String formato) {
		double m = Arrays.stream(v).average().orElse(Double.NaN), soma = 0;
		for (double x : v) soma += (x - m) * (x - m);
		double dp = v.length < 2 ? 0 : Math.sqrt(soma / (v.length - 1));
		return String.format(Locale.ROOT, formato + " ± " + formato, m, dp);
	}
}
