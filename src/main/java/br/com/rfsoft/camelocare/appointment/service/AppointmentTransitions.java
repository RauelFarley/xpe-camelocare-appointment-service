package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.exception.CapacityExceededException;
import br.com.rfsoft.camelocare.appointment.exception.ResourceNotFoundException;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentDayLockRepository;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
class AppointmentTransitions {

    private final AppointmentRepository appointments;
    private final AppointmentDayLockRepository locks;

    AppointmentTransitions(AppointmentRepository appointments, AppointmentDayLockRepository locks) {
        this.appointments = appointments;
        this.locks = locks;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Appointment accept(Long id, int dailyCapacity) {
        Appointment appointment = lockAppointment(id);
        appointment.requireTransitionTo(AppointmentStatus.ACCEPTED);

        // No other transition takes a day lock. Acceptance always locks appointment before day.
        locks.findByWorkshopIdAndAppointmentDate(appointment.getWorkshopId(), appointment.getAppointmentDate())
                .orElseThrow(() -> new IllegalStateException("Linha de bloqueio de capacidade ausente."));
        long occupied = appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(
                appointment.getWorkshopId(), appointment.getAppointmentDate(), List.of(AppointmentStatus.ACCEPTED, AppointmentStatus.COMPLETED));
        if (occupied >= dailyCapacity) {
            throw new CapacityExceededException("Capacidade diária da oficina esgotada.");
        }
        appointment.transitionTo(AppointmentStatus.ACCEPTED);
        return appointment;
    }

    @Transactional
    public Appointment reject(Long id) {
        Appointment appointment = lockAppointment(id);
        appointment.transitionTo(AppointmentStatus.REJECTED);
        return appointment;
    }

    @Transactional
    public Appointment cancelByCyclist(Long id, Long cyclistId) {
        Appointment appointment = lockAppointment(id);
        if (!appointment.getCyclistId().equals(cyclistId)) {
            throw new BusinessValidationException("O agendamento não pertence ao ciclista informado.");
        }
        appointment.transitionTo(AppointmentStatus.CANCELLED);
        return appointment;
    }

    @Transactional
    public Appointment cancelByWorkshop(Long id, Long workshopId) {
        Appointment appointment = lockAppointment(id);
        if (!appointment.getWorkshopId().equals(workshopId)) {
            throw new BusinessValidationException("O agendamento não pertence à oficina informada.");
        }
        appointment.transitionTo(AppointmentStatus.CANCELLED);
        return appointment;
    }

    @Transactional
    public Appointment complete(Long id) {
        Appointment appointment = lockAppointment(id);
        appointment.transitionTo(AppointmentStatus.COMPLETED);
        return appointment;
    }

    private Appointment lockAppointment(Long id) {
        return appointments.findOneById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado."));
    }
}
