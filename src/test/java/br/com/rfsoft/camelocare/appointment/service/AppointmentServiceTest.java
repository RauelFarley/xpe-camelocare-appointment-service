package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.exception.CapacityExceededException;
import br.com.rfsoft.camelocare.appointment.exception.InvalidAppointmentTransitionException;
import br.com.rfsoft.camelocare.appointment.exception.ResourceNotFoundException;
import br.com.rfsoft.camelocare.appointment.integration.ClientGateway;
import br.com.rfsoft.camelocare.appointment.integration.WorkshopGateway;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentRepository;
import br.com.rfsoft.camelocare.appointment.service.command.AppointmentCommand;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import br.com.rfsoft.camelocare.appointment.exception.ExternalServiceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);
    private static final AppointmentCommand REQUEST = new AppointmentCommand(1L, 2L, 3L, ServiceType.REPAIR, DATE);

    @Mock private AppointmentRepository appointments;
    @Mock private ClientGateway clients;
    @Mock private WorkshopGateway workshops;
    @Mock private AppointmentDayLocks days;
    @Mock private AppointmentTransitions transitions;

    private AppointmentService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        service = new AppointmentService(appointments, clients, workshops, clock, days, transitions);
    }

    @Test
    void createsPendingEvenWhenTheDayCouldBeFull() {
        when(clients.equipmentOwner(2L)).thenReturn(1L);
        availableWorkshop();
        when(appointments.save(any())).thenAnswer(call -> call.getArgument(0));

        Appointment saved = service.create(REQUEST);

        assertThat(saved.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(saved.getEquipmentId()).isEqualTo(2L);
        assertThat(saved.getAppointmentDate()).isEqualTo(DATE);
        verify(clients).requireCyclist(1L);
        verify(appointments, never()).countByWorkshopIdAndAppointmentDateAndStatusIn(any(), any(), any());
        verifyNoInteractions(days, transitions);
    }

    @Test
    void rejectsPastDateBeforeCallingDependencies() {
        assertThatThrownBy(() -> service.create(new AppointmentCommand(1L, 2L, 3L,
                ServiceType.REPAIR, DATE.minusDays(1)))).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(clients, workshops, appointments);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void rejectsNonPositiveIds(long invalidId) {
        assertThatThrownBy(() -> service.create(new AppointmentCommand(invalidId, 2L, 3L,
                ServiceType.REPAIR, DATE))).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(clients, workshops, appointments);
    }

    @Test
    void rejectsMissingFields() {
        assertThatThrownBy(() -> service.create(new AppointmentCommand(1L, null, 3L,
                ServiceType.REPAIR, DATE))).isInstanceOf(BusinessValidationException.class);
        assertThatThrownBy(() -> service.create(new AppointmentCommand(1L, 2L, 3L,
                null, DATE))).isInstanceOf(BusinessValidationException.class);
        assertThatThrownBy(() -> service.create(new AppointmentCommand(1L, 2L, 3L,
                ServiceType.REPAIR, null))).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(clients, workshops, appointments);
    }

    @Test
    void propagatesMissingCyclist() {
        doThrow(new ResourceNotFoundException("Ciclista")).when(clients).requireCyclist(1L);
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(ResourceNotFoundException.class);
        verify(clients, never()).equipmentOwner(any());
        verifyNoInteractions(workshops, appointments);
    }

    @Test
    void propagatesMissingEquipment() {
        when(clients.equipmentOwner(2L)).thenThrow(new ResourceNotFoundException("Equipamento"));
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(workshops, appointments);
    }

    @Test
    void rejectsEquipmentOwnedByAnotherCyclist() {
        when(clients.equipmentOwner(2L)).thenReturn(99L);
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(workshops, appointments);
    }

    @Test
    void propagatesMissingWorkshop() {
        when(clients.equipmentOwner(2L)).thenReturn(1L);
        when(workshops.findWorkshop(3L)).thenThrow(new ResourceNotFoundException("Oficina"));
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void rejectsInactiveWorkshop() {
        when(clients.equipmentOwner(2L)).thenReturn(1L);
        when(workshops.findWorkshop(3L)).thenReturn(details(false, 1, DATE.getDayOfWeek()));
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void rejectsInactiveCategory() {
        when(clients.equipmentOwner(2L)).thenReturn(1L);
        when(workshops.findWorkshop(3L)).thenReturn(details(true, 1, DATE.getDayOfWeek()));
        when(workshops.findCategories(3L)).thenReturn(List.of(new WorkshopGateway.Category(ServiceType.REPAIR, false)));
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void rejectsDayOutsideWorkingDays() {
        when(clients.equipmentOwner(2L)).thenReturn(1L);
        when(workshops.findWorkshop(3L)).thenReturn(details(true, 1, DayOfWeek.SUNDAY));
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void distinguishesIntegrationFailureFromMissingResource() {
        doThrow(new ExternalServiceUnavailableException("Timeout")).when(clients).requireCyclist(1L);
        assertThatThrownBy(() -> service.create(REQUEST)).isInstanceOf(ExternalServiceUnavailableException.class);
        verifyNoInteractions(appointments);
    }

    @Test
    void readsOnlyLocalAppointments() {
        Appointment existing = appointment();
        when(appointments.findById(7L)).thenReturn(Optional.of(existing));
        when(appointments.findByCyclistId(1L)).thenReturn(List.of(existing));
        when(appointments.findByWorkshopId(3L)).thenReturn(List.of(existing));

        assertThat(service.findById(7L)).isSameAs(existing);
        assertThat(service.findByCyclistId(1L)).containsExactly(existing);
        assertThat(service.findByWorkshopId(3L)).containsExactly(existing);
        assertThatThrownBy(() -> service.findById(8L)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(clients, workshops);
    }

    @Test
    void checksWorkshopAndInitializesDayBeforeDelegatingAcceptance() {
        Appointment existing = appointment();
        when(appointments.findById(7L)).thenReturn(Optional.of(existing));
        availableWorkshop();
        when(transitions.accept(7L, 1)).thenReturn(existing);

        assertThat(service.accept(7L)).isSameAs(existing);
        var order = inOrder(workshops, days, transitions);
        order.verify(workshops).findWorkshop(3L);
        order.verify(workshops).findCategories(3L);
        order.verify(days).ensureExists(3L, DATE);
        order.verify(transitions).accept(7L, 1);
    }

    @Test
    void checksCurrentWorkshopStatusAgainOnAcceptance() {
        when(appointments.findById(7L)).thenReturn(Optional.of(appointment()));
        when(workshops.findWorkshop(3L)).thenReturn(details(false, 1, DATE.getDayOfWeek()));

        assertThatThrownBy(() -> service.accept(7L)).isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(days, transitions);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "3, 2026-12-21, 2, 2, 0, true",
            "3, 2026-12-18, 2, 1, 1, true",
            "4, 2026-12-17, 3, 0, 3, true",
            "3, 2026-12-14, 2, 0, 2, true",
            "5, 2026-12-22, 2, 0, 0, false",
            "3, 2026-12-21, 2, 3, 0, true"
    })
    void calculatesAvailability(Long workshopId, LocalDate date, int capacity,
                                long occupied, long available, boolean open) {
        Set<DayOfWeek> workingDays = workshopId == 5L
                ? Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
                : Set.of(date.getDayOfWeek());
        when(workshops.findWorkshop(workshopId))
                .thenReturn(new WorkshopGateway.WorkshopDetails(true, capacity, workingDays));
        when(appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(
                workshopId, date, Set.of(AppointmentStatus.ACCEPTED, AppointmentStatus.COMPLETED)))
                .thenReturn(occupied);

        assertThat(service.availability(workshopId, date))
                .isEqualTo(new AppointmentAvailability(workshopId, date, capacity, occupied, available, open));
        verifyNoInteractions(days, transitions);
    }

    @Test
    void returnsZeroForAnInactiveWorkshop() {
        when(workshops.findWorkshop(3L)).thenReturn(details(false, 2, DATE.getDayOfWeek()));
        when(appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(
                3L, DATE, AppointmentStatus.OCCUPYING)).thenReturn(1L);

        assertThat(service.availability(3L, DATE))
                .isEqualTo(new AppointmentAvailability(3L, DATE, 2, 1, 0, false));
    }

    @Test
    void rejectsPastDateAndNonPositiveWorkshopBeforeQuerying() {
        assertThatThrownBy(() -> service.availability(3L, DATE.minusDays(1)))
                .isInstanceOf(BusinessValidationException.class);
        assertThatThrownBy(() -> service.availability(0L, DATE))
                .isInstanceOf(BusinessValidationException.class);
        verifyNoInteractions(workshops, appointments);
    }

    private void availableWorkshop() {
        when(workshops.findWorkshop(3L)).thenReturn(details(true, 1, DATE.getDayOfWeek()));
        when(workshops.findCategories(3L)).thenReturn(List.of(new WorkshopGateway.Category(ServiceType.REPAIR, true)));
    }

    private WorkshopGateway.WorkshopDetails details(boolean active, int capacity, DayOfWeek day) {
        return new WorkshopGateway.WorkshopDetails(active, capacity, Set.of(day));
    }

    private Appointment appointment() {
        return new Appointment(1L, 2L, 3L, ServiceType.REPAIR, DATE);
    }
}
