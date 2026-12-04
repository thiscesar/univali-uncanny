package experimentos;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.imageio.ImageIO;

import fase.GeradorFase;
import fase.ImagemFase;
import mundo.ConsultaAltura;
import terreno.GeradorTerreno;
import terreno.PerfilTerreno;
import util.Caminhos;

/**
 * Desenha, lado a lado, a fase gerada sobre os três relevos do experimento, nas mesmas seeds:
 * o do jogo, o com mais água e o com mais água evoluído pelo termo de caminho. Cada quadro é o
 * mapa do ImagemFase (relevo, trilhas do A*, Univali, provas e caixas), feito pelo GeradorFase
 * do jogo. Programa à parte, sem janela e sem OpenGL.
 *
 * Uso: ImagensRelevoCaminho [arquivo .png de saída] [seeds separadas por vírgula]
 */
public final class ImagensRelevoCaminho {

	private static final String[] RELEVOS = { "jogo", "agua", "agua+caminho" };
	private static final String[] TITULOS = { "Relevo do jogo", "Mais água, sem o termo", "Mais água, com o termo de caminho" };
	private static final int QUADRO = 520, MARGEM = 34;

	private ImagensRelevoCaminho() {}

	public static void main(String[] args) throws IOException {
		File saida = new File(Caminhos.pastaBase(), args.length > 0 ? args[0] : "relevos.png");
		String[] seeds = (args.length > 1 ? args[1] : "1,2,3").split(",");

		BufferedImage folha = new BufferedImage(RELEVOS.length * QUADRO, MARGEM + seeds.length * QUADRO, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = folha.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(24, 24, 28));
		g.fillRect(0, 0, folha.getWidth(), folha.getHeight());
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
		g.setColor(Color.WHITE);
		for (int c = 0; c < RELEVOS.length; c++) g.drawString(TITULOS[c], c * QUADRO + 10, 23);

		for (int l = 0; l < seeds.length; l++) {
			long seed = Long.parseLong(seeds[l].trim());
			for (int c = 0; c < RELEVOS.length; c++) {
				int[][] alturas = switch (RELEVOS[c]) {
				case "jogo" -> GeradorTerreno.gerar(PerfilTerreno.FLORESTA, seed, (geracao, terreno, fitness) -> {});
				case "agua" -> ExperimentoRelevoCaminho.alturas(ExperimentoRelevoCaminho.perfilAgua(), false, 0, seed);
				default -> ExperimentoRelevoCaminho.alturas(ExperimentoRelevoCaminho.perfilAgua(), true, 1.25, seed);
				};
				ConsultaAltura chao = new ConsultaAltura(alturas, 1f, 0.01f);
				BufferedImage mapa = ImagemFase.desenhar(chao, GeradorFase.gerar(chao, seed, null));
				int x = c * QUADRO, y = MARGEM + l * QUADRO;
				g.drawImage(mapa, x + 2, y + 2, QUADRO - 4, QUADRO - 4, null);
				g.setColor(Color.WHITE);
				g.drawString("seed " + seed, x + 12, y + QUADRO - 14);
			}
			System.err.println("seed " + seed + " pronta");
		}
		g.dispose();
		saida.getParentFile().mkdirs();
		ImageIO.write(folha, "png", saida);
		System.out.println("Imagem em " + saida.getPath());
	}
}
