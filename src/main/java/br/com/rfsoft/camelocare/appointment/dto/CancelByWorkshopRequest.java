package br.com.rfsoft.camelocare.appointment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CancelByWorkshopRequest(@NotNull @Positive Long workshopId) {
}
