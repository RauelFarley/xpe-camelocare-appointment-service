package br.com.rfsoft.camelocare.appointment.repository;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Appointment> findOneById(Long id);

    List<Appointment> findByCyclistId(Long cyclistId);

    List<Appointment> findByWorkshopId(Long workshopId);

    long countByWorkshopIdAndAppointmentDateAndStatusIn(
            Long workshopId, LocalDate date, Collection<AppointmentStatus> statuses);

    long countByWorkshopIdAndAppointmentDateAndStatus(Long workshopId, LocalDate date, AppointmentStatus status);
}
