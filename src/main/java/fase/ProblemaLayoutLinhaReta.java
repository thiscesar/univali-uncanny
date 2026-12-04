package fase;

import grafos.GradeCaminhada;
import jogo.Regras;
import mundo.ConsultaAltura;

/**
 * O mesmo problema do AG da fase, mas com a progressão das provas medida em LINHA RETA, sem o A*.
 * Só serve para comparação (ver experimentos.ExperimentoAEstrela): mostra o que o AG entrega
 * quando a aptidão não conhece o caminho de verdade. O resto (sorteio, cruzamento, mutação e os
 * outros termos da aptidão) é herdado sem mudança.
 */
public class ProblemaLayoutLinhaReta extends ProblemaLayout {

	public ProblemaLayoutLinhaReta(GradeCaminhada grade, ConsultaAltura chao) {
		super(grade, chao);
	}

	/** Igual ao termo original, trocando o comprimento do caminho pela distância direta. */
	@Override
	double termoProgressao(Layout l) {
		float[] d = new float[3];
		for (int i = 0; i < 3; i++) d[i] = l.univali().distancia(l.provas().get(i));
		java.util.Arrays.sort(d);
		double soma = 0;
		for (int i = 0; i < 3; i++) {
			float alvo = Regras.PROGRESSAO_PROVAS[i];
			soma += Math.max(0, 1 - Math.abs(d[i] - alvo) / alvo);
		}
		return soma / 3;
	}
}
