package br.com.rfsoft.camelocare.appointment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;

import java.time.LocalDate;
import java.util.Objects;

@Entity
@Table(name = "appointment_day_lock", uniqueConstraints = @UniqueConstraint(
        name = "uq_appointment_day_lock_workshop_date", columnNames = {"workshop_id", "appointment_date"}))
@Getter
public class AppointmentDayLock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "workshop_id", nullable = false)
    private Long workshopId;

    @Column(name = "appointment_date", nullable = false)
    private LocalDate appointmentDate;

    protected AppointmentDayLock() {
    }

    public AppointmentDayLock(Long workshopId, LocalDate appointmentDate) {
        this.workshopId = Objects.requireNonNull(workshopId, "workshopId");
        this.appointmentDate = Objects.requireNonNull(appointmentDate, "appointmentDate");
    }
}
