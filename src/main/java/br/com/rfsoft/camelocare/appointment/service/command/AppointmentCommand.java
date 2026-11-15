package br.com.rfsoft.camelocare.appointment.service.command;

import br.com.rfsoft.camelocare.appointment.enums.ServiceType;

import java.time.LocalDate;

public record AppointmentCommand(Long cyclistId, Long equipmentId, Long workshopId,
                                 ServiceType serviceType, LocalDate appointmentDate) {
}
