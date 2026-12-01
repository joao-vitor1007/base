package com.easyeats.base.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;

/**
 * Teste unitário da regra que escolhe o algoritmo HMAC pelo tamanho do segredo.
 * A regra precisa ser igual à da biblioteca jjwt usada no serviço user; caso
 * contrário o gateway recusaria tokens válidos.
 */
class JwtConfigTest {

	@Test
	void escolheOAlgoritmoPeloTamanhoDoSegredo() {
		assertThat(JwtConfig.algorithmFor(new byte[32])).isEqualTo(MacAlgorithm.HS256);
		assertThat(JwtConfig.algorithmFor(new byte[47])).isEqualTo(MacAlgorithm.HS256);
		assertThat(JwtConfig.algorithmFor(new byte[48])).isEqualTo(MacAlgorithm.HS384);
		assertThat(JwtConfig.algorithmFor(new byte[64])).isEqualTo(MacAlgorithm.HS512);
	}

	@Test
	void recusaSegredoCurto() {
		assertThatThrownBy(() -> JwtConfig.algorithmFor(new byte[31]))
				.isInstanceOf(IllegalStateException.class);
	}
}
