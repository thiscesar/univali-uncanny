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
import grafos.GradeCaminhada;
import mundo.ConsultaAltura;
import terreno.GeradorTerreno;
import terreno.PerfilTerreno;
import terreno.ProblemaTerreno;
import terreno.ProblemaTerrenoCaminho;
import terreno.RuidoFractal;
import terreno.Terreno;
import util.Caminhos;

/**
 * Compara o relevo evoluído COM e SEM o termo de caminho na aptidão (ProblemaTerrenoCaminho).
 * Programa à parte, sem janela e sem OpenGL.
 *
 * Três perfis de alvo (o do jogo, um com mais água e um mais íngreme), cada um evoluído das duas
 * formas, com a mesma seed. O relevo pronto passa pelo mesmo caminho do jogo (ampliação, ruído,
 * borda) e é medido com a mesma régua do ExperimentoGerador: a grade de 4 m e o A* do jogo.
 * Os perfis sem o termo são o controle: mostram quanto do efeito vem só de mudar os alvos.
 *
 * Uso: ExperimentoRelevoCaminho [quantas seeds] [arquivo .csv de saída] [alvo de tortuosidade]
 */
public final class ExperimentoRelevoCaminho {

	private static final float METROS_ENTRE_PONTOS = 1f, METROS_POR_UNIDADE = 0.01f;

	private record Medida(double aptidao, double tortuosidadeInterna, ExperimentoGerador.Relevo relevo, double segundos) {}

	private ExperimentoRelevoCaminho() {}

	public static void main(String[] args) throws IOException {
		int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 10;
		File saida = args.length > 1 ? new File(Caminhos.pastaBase(), args[1]) : null;
		double alvo = args.length > 2 ? Double.parseDouble(args[2]) : 1.25;

		PerfilTerreno jogo = PerfilTerreno.FLORESTA;
		PerfilTerreno[] perfis = { jogo, perfilAgua(), variante(jogo, "ingreme", 0.11, 0.016, 0.02, 80f) };

		Map<String, List<Medida>> medidas = new LinkedHashMap<>();
		List<String> linhas = new ArrayList<>();
		linhas.add("seed,perfil,termo,aptidao,tortuosidade_interna,segundos,agua,rugosidade,obstaculo,maior_regiao,"
				+ "tortuosidade,tortuosidade_p90,tortuosidade_max,pares_sem_caminho");

		for (long seed = 1; seed <= seeds; seed++) {
			for (PerfilTerreno perfil : perfis) {
				for (boolean comTermo : new boolean[] { false, true }) {
					String nome = perfil.nome() + (comTermo ? " + caminho" : "");
					Medida m = rodar(perfil, comTermo, alvo, seed);
					medidas.computeIfAbsent(nome, k -> new ArrayList<>()).add(m);
					ExperimentoGerador.Relevo r = m.relevo();
					linhas.add(String.format(Locale.ROOT, "%d,%s,%d,%.4f,%.4f,%.1f,%.4f,%.5f,%.4f,%.4f,%.4f,%.4f,%.4f,%d", seed,
							perfil.nome(), comTermo ? 1 : 0, m.aptidao(), m.tortuosidadeInterna(), m.segundos(), r.agua(),
							r.rugosidade(), r.obstaculo(), r.maiorRegiao(), r.tortuosidade(), r.tortuosidadeP90(),
							r.tortuosidadeMaxima(), r.semCaminho()));
				}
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
		System.out.printf(Locale.ROOT, "Relevo com e sem o termo de caminho (%d seeds, alvo de tortuosidade %.2f)%n", seeds, alvo);
		System.out.printf("%-20s %8s %14s %14s %14s %14s %9s %8s%n", "perfil", "aptidão", "tort. interna", "tort. no jogo",
				"obstáculo", "mapa ligado", "s/caminho", "tempo s");
		for (var e : medidas.entrySet()) {
			List<Medida> m = e.getValue();
			System.out.printf(Locale.ROOT, "%-20s %8.3f %14s %14s %14s %14s %9d %8.0f%n", e.getKey(),
					media(m.stream().mapToDouble(Medida::aptidao).toArray()),
					mediaEDesvio(m.stream().mapToDouble(Medida::tortuosidadeInterna).toArray()),
					mediaEDesvio(m.stream().mapToDouble(x -> x.relevo().tortuosidade()).toArray()),
					mediaEDesvio(m.stream().mapToDouble(x -> x.relevo().obstaculo()).toArray()),
					mediaEDesvio(m.stream().mapToDouble(x -> x.relevo().maiorRegiao()).toArray()),
					m.stream().mapToInt(x -> x.relevo().semCaminho()).sum(),
					media(m.stream().mapToDouble(Medida::segundos).toArray()));
		}
		if (saida != null) System.out.println("Dados por seed em " + saida.getPath());
	}

	/** O perfil do jogo com o dobro de água (22%) e lagos de até 8% do mapa: o que dá espaço para o termo de caminho. */
	static PerfilTerreno perfilAgua() {
		return variante(PerfilTerreno.FLORESTA, "agua", 0.22, 0.008, 0.08, 32f);
	}

	/** O perfil do jogo com outros alvos de água, rugosidade, maior lago e escala vertical. */
	private static PerfilTerreno variante(PerfilTerreno f, String nome, double agua, double rugosidade, double maiorLago,
			float escalaVertical) {
		return new PerfilTerreno(nome, f.tamanhoFinal(), f.tamanhoEvolucao(), agua, f.alvoMontanha(), rugosidade, maiorLago,
				escalaVertical, f.forcaColinas(), f.forcaCristas(), f.larguraBorda(), f.alturaBorda(), f.unidadesPorMetro());
	}

	/**
	 * Evolui um relevo com os mesmos parâmetros do GeradorTerreno (60 indivíduos, mutação 0,5,
	 * torneio de 3, mesma semente), trocando só o problema, e mede o resultado.
	 */
	private static Medida rodar(PerfilTerreno perfil, boolean comTermo, double alvo, long seed) {
		ProblemaTerrenoCaminho comCaminho = new ProblemaTerrenoCaminho(perfil, alvo);
		double[] aptidao = { 0 };
		long t0 = System.nanoTime();
		Terreno melhor = evoluir(perfil, comTermo, alvo, seed, aptidao);
		double segundos = (System.nanoTime() - t0) / 1e9;

		int[][] alturas = GeradorTerreno.paraAlturas(melhor, perfil, new RuidoFractal(seed));
		ConsultaAltura chao = new ConsultaAltura(alturas, METROS_ENTRE_PONTOS, METROS_POR_UNIDADE);
		GradeCaminhada grade = new GradeCaminhada(chao, 4);
		return new Medida(aptidao[0], comCaminho.medirCaminho(melhor).tortuosidade(),
				ExperimentoGerador.medirRelevo(melhor, chao, grade, seed), segundos);
	}

	/** Só a evolução do relevo: devolve o melhor mapa e, em aptidao[0], a aptidão dele. */
	static Terreno evoluir(PerfilTerreno perfil, boolean comTermo, double alvo, long seed, double[] aptidao) {
		ProblemaTerreno problema = comTermo ? new ProblemaTerrenoCaminho(perfil, alvo)
				: new ProblemaTerreno(perfil.tamanhoEvolucao(), perfil.alvoAgua(), perfil.alvoMontanha(), perfil.alvoRugosidade(),
						perfil.maiorLago());
		Configuracao config = new Configuracao(60, GeradorTerreno.GERACOES, 0.5, 3);
		return new AlgoritmoGenetico<>(problema, config, new Random(seed)).executar((g, t, f) -> aptidao[0] = f);
	}

	/** As alturas prontas para o jogo (ampliadas, com ruído e borda) de um relevo evoluído com ou sem o termo de caminho. */
	static int[][] alturas(PerfilTerreno perfil, boolean comTermo, double alvo, long seed) {
		return GeradorTerreno.paraAlturas(evoluir(perfil, comTermo, alvo, seed, new double[1]), perfil, new RuidoFractal(seed));
	}

	private static double media(double[] v) {
		return Arrays.stream(v).average().orElse(Double.NaN);
	}

	private static String mediaEDesvio(double[] v) {
		double m = media(v), soma = 0;
		for (double x : v) soma += (x - m) * (x - m);
		double dp = v.length < 2 ? 0 : Math.sqrt(soma / (v.length - 1));
		return String.format(Locale.ROOT, "%.3f ± %.3f", m, dp);
	}
}
