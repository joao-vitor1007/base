package com.easyeats.base.config;

import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Ensina o gateway a conferir os tokens JWT emitidos pelo serviço user.
 *
 * <p>Como funciona um JWT assinado com segredo (HMAC):
 * <ol>
 *   <li>O serviço user gera o token e o "assina" com um segredo que só os
 *       servidores conhecem.</li>
 *   <li>O gateway recebe o token e recalcula a assinatura com o mesmo segredo.</li>
 *   <li>Se a assinatura bater e o token não estiver vencido (campo {@code exp}),
 *       o token é aceito. Se alguém alterar qualquer letra do token, a assinatura
 *       deixa de bater e o gateway responde 401.</li>
 * </ol>
 *
 * <p>O gateway não consulta o banco de usuários: ele confia na assinatura. Por isso
 * o segredo precisa ser o mesmo nos dois serviços (variável {@code JWT_SECRET}).
 */
@Configuration
public class JwtConfig {

	/**
	 * Cria o {@link JwtDecoder}, o objeto que o Spring Security usa para validar o
	 * token recebido no cabeçalho {@code Authorization: Bearer <token>}.
	 * Além da assinatura, ele confere automaticamente a data de expiração.
	 */
	@Bean
	JwtDecoder jwtDecoder(GatewayProperties properties) {
		byte[] keyBytes = Base64.getDecoder().decode(properties.jwtSecret());
		MacAlgorithm algorithm = algorithmFor(keyBytes);
		SecretKey key = new SecretKeySpec(keyBytes, algorithm.getName().replace("HS", "HmacSHA"));
		return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(algorithm).build();
	}

	/**
	 * Escolhe o algoritmo pelo tamanho do segredo, do mesmo jeito que a biblioteca
	 * jjwt faz no serviço user ({@code Keys.hmacShaKeyFor}):
	 * <ul>
	 *   <li>64 bytes ou mais: HS512</li>
	 *   <li>48 bytes ou mais: HS384</li>
	 *   <li>32 bytes ou mais: HS256 (é o caso do segredo padrão de desenvolvimento)</li>
	 * </ul>
	 * Segredos com menos de 32 bytes (256 bits) são inseguros e são recusados.
	 */
	static MacAlgorithm algorithmFor(byte[] keyBytes) {
		if (keyBytes.length >= 64) {
			return MacAlgorithm.HS512;
		}
		if (keyBytes.length >= 48) {
			return MacAlgorithm.HS384;
		}
		if (keyBytes.length >= 32) {
			return MacAlgorithm.HS256;
		}
		throw new IllegalStateException(
				"JWT_SECRET precisa ter pelo menos 256 bits (32 bytes) depois de decodificado do Base64");
	}
}
