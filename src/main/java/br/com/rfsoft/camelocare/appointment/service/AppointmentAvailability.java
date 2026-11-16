package br.com.rfsoft.camelocare.appointment.service;

import java.time.LocalDate;

public record AppointmentAvailability(Long workshopId, LocalDate date, int dailyCapacity,
                                      long occupied, long available, boolean open) {
}
