package br.com.rfsoft.camelocare.appointment.dto;

import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.service.command.AppointmentCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

public record AppointmentRequest(@NotNull @Positive Long cyclistId, @NotNull @Positive Long equipmentId,
                                 @NotNull @Positive Long workshopId, @NotNull ServiceType serviceType,
                                 @NotNull LocalDate appointmentDate) {

    public AppointmentCommand toCommand() {
        return new AppointmentCommand(cyclistId, equipmentId, workshopId, serviceType, appointmentDate);
    }
}
