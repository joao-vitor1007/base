package com.easyeats.base.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpMethod;

/**
 * Configurações próprias do gateway, lidas do bloco {@code easyeats.gateway}
 * do {@code application.yml}.
 *
 * <p>Usar um {@code record} com {@code @ConfigurationProperties} é a forma
 * recomendada pelo Spring Boot: os valores ficam tipados e num lugar só, em vez
 * de vários {@code @Value("${...}")} espalhados pelo código.
 *
 * @param jwtSecret          segredo em Base64 usado para conferir a assinatura dos
 *                           tokens. Precisa ser igual ao {@code jwt.secret} do serviço user.
 * @param corsAllowedOrigins origens (ex.: {@code http://localhost:4200}) autorizadas a
 *                           chamar o gateway pelo navegador.
 * @param publicRoutes       rotas que podem ser acessadas sem token.
 */
@ConfigurationProperties(prefix = "easyeats.gateway")
public record GatewayProperties(
		String jwtSecret,
		List<String> corsAllowedOrigins,
		List<PublicRoute> publicRoutes) {

	/**
	 * Construtor compacto: roda depois que o Spring preenche os campos.
	 * Aqui validamos o que é obrigatório e trocamos listas nulas por listas vazias,
	 * para o resto do código não precisar testar {@code null}.
	 */
	public GatewayProperties {
		if (jwtSecret == null || jwtSecret.isBlank()) {
			throw new IllegalStateException(
					"easyeats.gateway.jwt-secret (variável JWT_SECRET) é obrigatório");
		}
		corsAllowedOrigins = corsAllowedOrigins == null ? List.of() : List.copyOf(corsAllowedOrigins);
		publicRoutes = publicRoutes == null ? List.of() : List.copyOf(publicRoutes);
	}

	/**
	 * Uma rota pública: método HTTP + caminho.
	 *
	 * @param method método HTTP (GET, POST...). Se vier vazio, vale para qualquer método.
	 * @param path   caminho no formato do Spring, aceita curingas. Ex.: {@code /api/user/auth/**}
	 */
	public record PublicRoute(HttpMethod method, String path) {
	}
}
