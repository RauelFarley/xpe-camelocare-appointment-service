package br.com.rfsoft.camelocare.appointment.repository;

import br.com.rfsoft.camelocare.appointment.entity.AppointmentDayLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

public interface AppointmentDayLockRepository extends JpaRepository<AppointmentDayLock, Long> {

    boolean existsByWorkshopIdAndAppointmentDate(Long workshopId, LocalDate appointmentDate);

    /**
     * The caller must hold a write transaction. An absent row acquires no lock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<AppointmentDayLock> findByWorkshopIdAndAppointmentDate(Long workshopId, LocalDate appointmentDate);
}
