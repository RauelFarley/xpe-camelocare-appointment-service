package br.com.rfsoft.camelocare.appointment.dto;

import br.com.rfsoft.camelocare.appointment.service.AppointmentAvailability;

import java.time.LocalDate;

public record AppointmentAvailabilityResponse(Long workshopId, LocalDate date, int dailyCapacity,
                                              long occupied, long available, boolean open) {

    public static AppointmentAvailabilityResponse from(AppointmentAvailability value) {
        return new AppointmentAvailabilityResponse(value.workshopId(), value.date(), value.dailyCapacity(),
                value.occupied(), value.available(), value.open());
    }
}
