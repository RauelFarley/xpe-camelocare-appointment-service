package br.com.rfsoft.camelocare.appointment.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class RestClientGateway implements ClientGateway {

    private final RemoteReads remote;

    RestClientGateway(RestClient.Builder builder, @Value("${integration.client.base-url}") String baseUrl) {
        remote = new RemoteReads(builder, baseUrl, "o Client Service");
    }

    @Override
    public void requireCyclist(Long cyclistId) {
        remote.require("/api/v1/cyclists/{id}", cyclistId, "Ciclista");
    }

    @Override
    public Long equipmentOwner(Long equipmentId) {
        var equipment = remote.get("/api/v1/equipment/{id}", equipmentId, "Equipamento",
                new ParameterizedTypeReference<EquipmentOwner>() {});
        if (equipment.cyclistId() == null) {
            throw remote.unavailable();
        }
        return equipment.cyclistId();
    }

    private record EquipmentOwner(Long cyclistId) {
    }
}
