package br.com.rfsoft.camelocare.appointment.dto;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AppointmentResponse(Long id, Long cyclistId, Long equipmentId, Long workshopId,
                                  ServiceType serviceType, LocalDate appointmentDate, AppointmentStatus status,
                                  LocalDateTime createdAt, LocalDateTime updatedAt) {

    public static AppointmentResponse from(Appointment appointment) {
        return new AppointmentResponse(appointment.getId(), appointment.getCyclistId(),
                appointment.getEquipmentId(), appointment.getWorkshopId(), appointment.getServiceType(),
                appointment.getAppointmentDate(), appointment.getStatus(),
                appointment.getCreatedAt(), appointment.getUpdatedAt());
    }
}
