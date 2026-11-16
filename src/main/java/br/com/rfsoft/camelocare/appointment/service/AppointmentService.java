package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.exception.ResourceNotFoundException;
import br.com.rfsoft.camelocare.appointment.integration.ClientGateway;
import br.com.rfsoft.camelocare.appointment.integration.WorkshopGateway;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentRepository;
import br.com.rfsoft.camelocare.appointment.service.command.AppointmentCommand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
public class AppointmentService {

    private final AppointmentRepository appointments;
    private final ClientGateway clients;
    private final WorkshopGateway workshops;
    private final Clock clock;
    private final AppointmentDayLocks days;
    private final AppointmentTransitions transitions;

    AppointmentService(AppointmentRepository appointments, ClientGateway clients, WorkshopGateway workshops,
                       Clock clock, AppointmentDayLocks days, AppointmentTransitions transitions) {
        this.appointments = appointments;
        this.clients = clients;
        this.workshops = workshops;
        this.clock = clock;
        this.days = days;
        this.transitions = transitions;
    }

    public Appointment create(AppointmentCommand command) {
        if (command == null || command.serviceType() == null || command.appointmentDate() == null) {
            throw new BusinessValidationException("Dados do agendamento, categoria e data são obrigatórios.");
        }
        requirePositive(command.cyclistId());
        requirePositive(command.equipmentId());
        requirePositive(command.workshopId());
        if (command.appointmentDate().isBefore(LocalDate.now(clock))) {
            throw new BusinessValidationException("A data do agendamento não pode estar no passado.");
        }

        clients.requireCyclist(command.cyclistId());
        if (!command.cyclistId().equals(clients.equipmentOwner(command.equipmentId()))) {
            throw new BusinessValidationException("O equipamento não pertence ao ciclista informado.");
        }
        workshopCapacity(command.workshopId(), command.appointmentDate(), command.serviceType());
        return appointments.save(new Appointment(command.cyclistId(), command.equipmentId(),
                command.workshopId(), command.serviceType(), command.appointmentDate()));
    }

    @Transactional(readOnly = true)
    public Appointment findById(Long id) {
        requirePositive(id);
        return appointments.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado."));
    }

    @Transactional(readOnly = true)
    public List<Appointment> findByCyclistId(Long cyclistId) {
        requirePositive(cyclistId);
        return appointments.findByCyclistId(cyclistId);
    }

    @Transactional(readOnly = true)
    public List<Appointment> findByWorkshopId(Long workshopId) {
        requirePositive(workshopId);
        return appointments.findByWorkshopId(workshopId);
    }

    @Transactional(readOnly = true)
    public AppointmentAvailability availability(Long workshopId, LocalDate date) {
        requirePositive(workshopId);
        if (date == null || date.isBefore(LocalDate.now(clock))) {
            throw new BusinessValidationException("Informe uma data atual ou futura para consultar disponibilidade.");
        }

        var workshop = workshops.findWorkshop(workshopId);
        boolean open = Boolean.TRUE.equals(workshop.active()) && workshop.workingDays().contains(date.getDayOfWeek());
        int capacity = workshop.dailyCapacity();
        long occupied = appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(
                workshopId, date, AppointmentStatus.OCCUPYING);
        long available = open ? Math.max(0, capacity - occupied) : 0;
        return new AppointmentAvailability(workshopId, date, capacity, occupied, available, open);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Appointment accept(Long id) {
        Appointment appointment = findById(id);
        appointment.requireTransitionTo(AppointmentStatus.ACCEPTED);
        int capacity = workshopCapacity(appointment.getWorkshopId(), appointment.getAppointmentDate(),
                appointment.getServiceType());

        days.ensureExists(appointment.getWorkshopId(), appointment.getAppointmentDate());
        return transitions.accept(id, capacity);
    }

    public Appointment reject(Long id) {
        requirePositive(id);
        return transitions.reject(id);
    }

    public Appointment cancelByCyclist(Long id, Long cyclistId) {
        requirePositive(id);
        requirePositive(cyclistId);
        return transitions.cancelByCyclist(id, cyclistId);
    }

    public Appointment cancelByWorkshop(Long id, Long workshopId) {
        requirePositive(id);
        requirePositive(workshopId);
        return transitions.cancelByWorkshop(id, workshopId);
    }

    public Appointment complete(Long id) {
        requirePositive(id);
        return transitions.complete(id);
    }

    private int workshopCapacity(Long workshopId, LocalDate date, ServiceType type) {
        var workshop = workshops.findWorkshop(workshopId);
        if (!Boolean.TRUE.equals(workshop.active())) {
            throw new BusinessValidationException("Oficina inativa.");
        }
        if (workshop.dailyCapacity() == null || workshop.dailyCapacity() <= 0) {
            throw new BusinessValidationException("A oficina não possui capacidade diária positiva.");
        }
        if (!workshop.workingDays().contains(date.getDayOfWeek())) {
            throw new BusinessValidationException("A oficina não funciona no dia solicitado.");
        }
        boolean offered = workshops.findCategories(workshopId).stream()
                .anyMatch(category -> category.type() == type && Boolean.TRUE.equals(category.active()));
        if (!offered) {
            throw new BusinessValidationException("Categoria indisponível na oficina.");
        }
        return workshop.dailyCapacity();
    }

    private void requirePositive(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessValidationException("Os identificadores devem ser positivos.");
        }
    }
}
