package com.easyeats.base;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.Date;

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

/**
 * Verifica o que o gateway responde quando o microsserviço de destino está fora do ar.
 * O front-end mostra "Serviço X indisponível" quando recebe 502, 503 ou 504.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayServiceUnavailableTest {

	private static final String SECRET = "U+yveIB10NHfNWq8XwIPI9/8Q7iW+RzPNPb3zgAkKgk=";

	@Value("${local.server.port}")
	private int gatewayPort;

	/** Aponta o serviço product para uma porta livre, onde nada está escutando. */
	@DynamicPropertySource
	static void productPointsToClosedPort(DynamicPropertyRegistry registry) throws Exception {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		registry.add("PRODUCT_SERVICE_URL", () -> "http://localhost:" + closedPort);
	}

	@Test
	void servicoForaDoArRetorna503() throws Exception {
		JWTClaimsSet claims = new JWTClaimsSet.Builder()
				.subject("admin")
				.expirationTime(new Date(System.currentTimeMillis() + 3_600_000))
				.build();
		SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
		jwt.sign(new MACSigner(Base64.getDecoder().decode(SECRET)));

		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + gatewayPort + "/api/product/categories"))
				.header("Authorization", "Bearer " + jwt.serialize())
				.GET()
				.build();
		HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(503);
		assertThat(response.body()).contains("\"title\":\"Serviço indisponível\"");
	}
}
