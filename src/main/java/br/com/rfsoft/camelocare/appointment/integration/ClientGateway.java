package br.com.rfsoft.camelocare.appointment.integration;

public interface ClientGateway {

    void requireCyclist(Long cyclistId);

    Long equipmentOwner(Long equipmentId);
}
