package com.easyeats.base.config;

import static org.springframework.security.config.Customizer.withDefaults;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Regras de segurança do gateway.
 *
 * <p>Resumo do que acontece com cada requisição que chega:
 * <ol>
 *   <li>Se for uma rota pública (ex.: login), passa direto.</li>
 *   <li>Senão, o Spring Security procura o cabeçalho
 *       {@code Authorization: Bearer <token>} e valida o token com o
 *       {@link JwtConfig#jwtDecoder}.</li>
 *   <li>Token ausente, vencido ou com assinatura errada: responde 401 e a
 *       requisição nem chega ao microsserviço.</li>
 *   <li>Token válido: a requisição segue para a rota configurada no
 *       {@code application.yml}, com o mesmo cabeçalho Authorization.</li>
 * </ol>
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, GatewayProperties properties) throws Exception {
		http
				// CSRF protege formulários que usam cookie de sessão. Aqui a autenticação é por
				// token no cabeçalho (o navegador não envia sozinho), então o CSRF não se aplica.
				.csrf(csrf -> csrf.disable())

				// Liga o CORS usando o bean corsConfigurationSource() abaixo.
				.cors(withDefaults())

				// STATELESS: o gateway não guarda sessão. Cada requisição traz o próprio token.
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

				.authorizeHttpRequests(auth -> {
					// OPTIONS é a "pergunta prévia" (preflight) que o navegador faz antes de
					// requisições CORS. Ela nunca leva token, então precisa ser liberada.
					auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();

					// Endpoint de saúde, usado para saber se o gateway está no ar.
					auth.requestMatchers("/actuator/health").permitAll();

					// Rotas públicas definidas em easyeats.gateway.public-routes (application.yml).
					for (GatewayProperties.PublicRoute route : properties.publicRoutes()) {
						if (route.method() == null) {
							auth.requestMatchers(route.path()).permitAll();
						} else {
							auth.requestMatchers(route.method(), route.path()).permitAll();
						}
					}

					// Qualquer outra rota exige token válido.
					auth.anyRequest().authenticated();
				})

				// Diz ao Spring Security que a autenticação é feita por token JWT (Bearer).
				.oauth2ResourceServer(oauth2 -> oauth2.jwt(withDefaults()));

		return http.build();
	}

	/**
	 * Configuração de CORS (Cross-Origin Resource Sharing).
	 *
	 * <p>Por segurança, o navegador bloqueia uma página de um endereço (ex.:
	 * {@code localhost:4200}) que tenta chamar uma API em outro endereço
	 * (ex.: {@code localhost:8080}), a menos que a API autorize. Este bean faz essa
	 * autorização só para as origens listadas em {@code easyeats.gateway.cors-allowed-origins}.
	 *
	 * <p>Observação: o painel usa um proxy na mesma origem (Angular em desenvolvimento,
	 * nginx em produção), então normalmente nem precisa de CORS. Esta configuração
	 * serve para quem quiser chamar o gateway direto do navegador.
	 */
	@Bean
	CorsConfigurationSource corsConfigurationSource(GatewayProperties properties) {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(properties.corsAllowedOrigins());
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
		config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
		// Permite que o front-end leia o cabeçalho Location devolvido nos cadastros (201).
		config.setExposedHeaders(List.of("Location"));

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}
}
