package com.easyeats.base;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

/**
 * Teste de integração do gateway.
 *
 * <p>Sobe o gateway de verdade numa porta aleatória e, no lugar dos microsserviços,
 * sobe um servidor HTTP falso ("downstream") que só registra o que recebeu.
 * Assim dá para verificar, sem depender dos outros serviços, se:
 * <ul>
 *   <li>o prefixo /api/xxx é removido antes de repassar;</li>
 *   <li>o cabeçalho Authorization é repassado;</li>
 *   <li>requisições sem token ou com token inválido são barradas.</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayIntegrationTest {

	/** Mesmo segredo padrão do application.yml (e do serviço user em desenvolvimento). */
	private static final String SECRET = "U+yveIB10NHfNWq8XwIPI9/8Q7iW+RzPNPb3zgAkKgk=";

	/** Caminho e Authorization da última requisição que chegou no serviço falso. */
	private static final AtomicReference<String> lastPath = new AtomicReference<>();
	private static final AtomicReference<String> lastAuthorization = new AtomicReference<>();

	/** Servidor falso que faz o papel dos microsserviços user, product e client. */
	private static final HttpServer downstream = startDownstream();

	private final HttpClient http = HttpClient.newHttpClient();

	@Value("${local.server.port}")
	private int gatewayPort;

	/**
	 * Aponta as três rotas do gateway para o servidor falso. Esses nomes são as
	 * mesmas variáveis usadas em ${USER_SERVICE_URL:...} no application.yml.
	 */
	@DynamicPropertySource
	static void routesToFakeDownstream(DynamicPropertyRegistry registry) {
		String url = "http://localhost:" + downstream.getAddress().getPort();
		registry.add("USER_SERVICE_URL", () -> url);
		registry.add("PRODUCT_SERVICE_URL", () -> url);
		registry.add("CLIENT_SERVICE_URL", () -> url);
	}

	@BeforeEach
	void resetDownstream() {
		lastPath.set(null);
		lastAuthorization.set(null);
	}

	@AfterAll
	static void stopDownstream() {
		downstream.stop(0);
	}

	@Test
	void loginEhPublicoERemoveOPrefixo() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/api/user/auth/login?username=a&password=b"))
				.POST(HttpRequest.BodyPublishers.noBody()));

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(lastPath.get()).isEqualTo("/auth/login?username=a&password=b");
	}

	@Test
	void rotaProtegidaSemTokenRetorna401ENaoChegaNoServico() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/api/product/categories")).GET());

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(lastPath.get()).isNull();
	}

	@Test
	void tokenValidoPassaERepassaOAuthorization() throws Exception {
		String token = token(SECRET, Instant.now().plusSeconds(3600));

		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/api/client/client?page=0&size=20"))
				.header("Authorization", "Bearer " + token)
				.GET());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(lastPath.get()).isEqualTo("/client?page=0&size=20");
		assertThat(lastAuthorization.get()).isEqualTo("Bearer " + token);
	}

	@Test
	void tokenAssinadoComOutroSegredoRetorna401() throws Exception {
		String outroSegredo = Base64.getEncoder().encodeToString("outro-segredo-qualquer-com-32-bytes!!".getBytes());
		String token = token(outroSegredo, Instant.now().plusSeconds(3600));

		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/api/user/usuarios"))
				.header("Authorization", "Bearer " + token)
				.GET());

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(lastPath.get()).isNull();
	}

	@Test
	void tokenVencidoRetorna401() throws Exception {
		// O Spring tolera 60 s de diferença de relógio, então o token venceu há 2 minutos.
		String token = token(SECRET, Instant.now().minusSeconds(120));

		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/api/user/usuarios"))
				.header("Authorization", "Bearer " + token)
				.GET());

		assertThat(response.statusCode()).isEqualTo(401);
	}

	@Test
	void healthEhPublico() throws Exception {
		HttpResponse<String> response = send(HttpRequest.newBuilder(gateway("/actuator/health")).GET());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("UP");
	}

	// ----------------------------------------------------------------- auxiliares

	private URI gateway(String path) {
		return URI.create("http://localhost:" + gatewayPort + path);
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	/** Gera um token igual ao que o serviço user gera (HS256, subject = username). */
	private static String token(String base64Secret, Instant expiresAt) throws Exception {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.subject("admin")
				.issueTime(Date.from(expiresAt.minusSeconds(3600)))
				.expirationTime(Date.from(expiresAt))
				.build();
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
		jwt.sign(new MACSigner(Base64.getDecoder().decode(base64Secret)));
		return jwt.serialize();
	}

	private static HttpServer startDownstream() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
			server.createContext("/", exchange -> {
				URI uri = exchange.getRequestURI();
				lastPath.set(uri.getRawQuery() == null ? uri.getRawPath() : uri.getRawPath() + "?" + uri.getRawQuery());
				lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
				byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
