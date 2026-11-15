package br.com.rfsoft.camelocare.appointment.integration;

import br.com.rfsoft.camelocare.appointment.exception.ExternalServiceUnavailableException;
import br.com.rfsoft.camelocare.appointment.exception.ResourceNotFoundException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

final class RemoteReads {

    private final RestClient client;
    private final String serviceName;

    RemoteReads(RestClient.Builder builder, String baseUrl, String serviceName) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = builder.baseUrl(baseUrl).requestFactory(factory).build();
        this.serviceName = serviceName;
    }

    void require(String path, Long id, String resource) {
        read(path, id, resource, response -> response.toBodilessEntity());
    }

    <T> T get(String path, Long id, String resource, ParameterizedTypeReference<T> type) {
        T body = read(path, id, resource, response -> response.body(type));
        if (body == null) {
            throw unavailable();
        }
        return body;
    }

    private <T> T read(String path, Long id, String resource,
                       java.util.function.Function<RestClient.ResponseSpec, T> extract) {
        try {
            return extract.apply(client.get().uri(path, id).retrieve());
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException(resource + " não encontrado(a).");
            }
            throw unavailable();
        } catch (RestClientException exception) {
            throw unavailable();
        }
    }

    ExternalServiceUnavailableException unavailable() {
        return new ExternalServiceUnavailableException("Não foi possível consultar " + serviceName + ".");
    }
}
