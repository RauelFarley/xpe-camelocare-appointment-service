package br.com.rfsoft.camelocare.appointment.enums;

import java.util.Set;

public enum AppointmentStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    CANCELLED,
    COMPLETED;

    public static final Set<AppointmentStatus> OCCUPYING = Set.of(ACCEPTED, COMPLETED);
}
