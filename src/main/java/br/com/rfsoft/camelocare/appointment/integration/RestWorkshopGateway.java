package br.com.rfsoft.camelocare.appointment.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
class RestWorkshopGateway implements WorkshopGateway {

    private final RemoteReads remote;

    RestWorkshopGateway(RestClient.Builder builder, @Value("${integration.workshop.base-url}") String baseUrl) {
        remote = new RemoteReads(builder, baseUrl, "o Workshop Service");
    }

    @Override
    public WorkshopDetails findWorkshop(Long workshopId) {
        WorkshopDetails workshop = remote.get("/api/v1/workshops/{id}", workshopId, "Oficina",
                new ParameterizedTypeReference<WorkshopDetails>() {});
        if (workshop.active() == null || workshop.dailyCapacity() == null || workshop.workingDays() == null) {
            throw remote.unavailable();
        }
        return workshop;
    }

    @Override
    public List<Category> findCategories(Long workshopId) {
        List<Category> categories = remote.get("/api/v1/workshops/{id}/services", workshopId, "Oficina",
                new ParameterizedTypeReference<List<Category>>() {});
        if (categories.stream().anyMatch(category -> category == null || category.type() == null || category.active() == null)) {
            throw remote.unavailable();
        }
        return categories;
    }
}
