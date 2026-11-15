package br.com.rfsoft.camelocare.appointment.entity;

import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.InvalidAppointmentTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Table(name = "appointment")
@Getter
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "cyclist_id", nullable = false)
    private Long cyclistId;

    @Column(name = "equipment_id", nullable = false)
    private Long equipmentId;

    @Column(name = "workshop_id", nullable = false)
    private Long workshopId;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false, length = 8)
    private ServiceType serviceType;

    @Column(name = "appointment_date", nullable = false)
    private LocalDate appointmentDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 9)
    private AppointmentStatus status = AppointmentStatus.PENDING;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Appointment() {
    }

    public Appointment(Long cyclistId, Long equipmentId, Long workshopId,
                       ServiceType serviceType, LocalDate appointmentDate) {
        this.cyclistId = Objects.requireNonNull(cyclistId, "cyclistId");
        this.equipmentId = Objects.requireNonNull(equipmentId, "equipmentId");
        this.workshopId = Objects.requireNonNull(workshopId, "workshopId");
        this.serviceType = Objects.requireNonNull(serviceType, "serviceType");
        this.appointmentDate = Objects.requireNonNull(appointmentDate, "appointmentDate");
    }

    public void requireTransitionTo(AppointmentStatus target) {
        boolean allowed = switch (status) {
            case PENDING -> target == AppointmentStatus.ACCEPTED || target == AppointmentStatus.REJECTED
                    || target == AppointmentStatus.CANCELLED;
            case ACCEPTED -> target == AppointmentStatus.CANCELLED || target == AppointmentStatus.COMPLETED;
            case REJECTED, CANCELLED, COMPLETED -> false;
        };
        if (!allowed) {
            throw new InvalidAppointmentTransitionException("Transição de estado inválida.");
        }
    }

    public void transitionTo(AppointmentStatus target) {
        requireTransitionTo(target);
        status = target;
    }

    @PrePersist
    private void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    private void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
