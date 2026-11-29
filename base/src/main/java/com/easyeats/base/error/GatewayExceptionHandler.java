package com.easyeats.base.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

/**
 * Trata erros que acontecem dentro do gateway ao repassar uma requisição.
 *
 * <p>Sem esta classe, quando um microsserviço está desligado o gateway responderia
 * 500 (erro interno), dando a impressão de que o problema é no próprio gateway.
 * O correto pelo protocolo HTTP é 503 (Service Unavailable): o destino não está
 * disponível no momento. O painel usa esse status para mostrar a mensagem
 * "Serviço X indisponível. Tente novamente em instantes."
 *
 * <p>A resposta usa o formato ProblemDetail (RFC 9457), o mesmo do serviço client:
 * {@code {"title": "...", "status": 503, "detail": "..."}}.
 */
@RestControllerAdvice
public class GatewayExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);

	/**
	 * {@link ResourceAccessException} é lançada quando não foi possível conectar ou
	 * ler a resposta do microsserviço (serviço desligado, porta errada, etc.).
	 */
	@ExceptionHandler(ResourceAccessException.class)
	public ProblemDetail serviceUnavailable(ResourceAccessException ex) {
		// Registra o motivo no log do gateway para facilitar o diagnóstico.
		log.warn("Microsserviço indisponível: {}", ex.getMessage());

		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.SERVICE_UNAVAILABLE,
				"O serviço de destino não respondeu. Tente novamente em instantes.");
		problem.setTitle("Serviço indisponível");
		return problem;
	}
}
