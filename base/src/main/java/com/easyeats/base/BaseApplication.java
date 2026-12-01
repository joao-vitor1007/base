package com.easyeats.base;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Ponto de entrada do serviço BASE, que funciona como API Gateway do Easy Eats.
 *
 * <p>O que é um API Gateway: é a "porta da frente" única do sistema. O front-end
 * conversa só com ele (porta 8080) e ele repassa cada requisição para o
 * microsserviço certo:
 * <pre>
 *   /api/user/**    -> serviço user    (porta 8081)
 *   /api/product/** -> serviço product (porta 8082)
 *   /api/client/**  -> serviço client  (porta 8084)
 * </pre>
 *
 * <p>Vantagens para o projeto:
 * <ul>
 *   <li>O front-end só precisa conhecer um endereço.</li>
 *   <li>O token JWT é conferido aqui, num lugar só. Assim os serviços product e
 *       client ficam protegidos mesmo sem terem segurança própria.</li>
 *   <li>A configuração de CORS também fica num lugar só.</li>
 * </ul>
 *
 * <p>As rotas ficam em {@code application.yml}; a segurança em
 * {@link com.easyeats.base.config.SecurityConfig}.
 */
@SpringBootApplication
// Procura classes anotadas com @ConfigurationProperties (ex.: GatewayProperties)
// e as preenche com os valores do application.yml.
@ConfigurationPropertiesScan
public class BaseApplication {

	public static void main(String[] args) {
		SpringApplication.run(BaseApplication.class, args);
	}

}
