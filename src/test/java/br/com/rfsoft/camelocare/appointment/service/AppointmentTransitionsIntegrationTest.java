package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.exception.CapacityExceededException;
import br.com.rfsoft.camelocare.appointment.exception.InvalidAppointmentTransitionException;
import br.com.rfsoft.camelocare.appointment.integration.ClientGateway;
import br.com.rfsoft.camelocare.appointment.integration.WorkshopGateway;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentDayLockRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class AppointmentTransitionsIntegrationTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);

    @Autowired private AppointmentService service;
    @Autowired private AppointmentRepository appointments;
    @Autowired private AppointmentDayLockRepository locks;
    @MockitoBean private ClientGateway client;
    @MockitoBean private WorkshopGateway workshop;

    @Test
    void acceptsThenCancelsAndReusesTheVacancy() {
        long workshopId = 1001L;
        available(workshopId);
        Appointment first = pending(workshopId);
        Appointment second = pending(workshopId);

        assertThat(service.accept(first.getId()).getStatus()).isEqualTo(AppointmentStatus.ACCEPTED);
        assertThatThrownBy(() -> service.accept(second.getId())).isInstanceOf(CapacityExceededException.class);
        assertThat(service.findById(second.getId()).getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThatThrownBy(() -> service.cancelByCyclist(first.getId(), 999L))
                .isInstanceOf(BusinessValidationException.class);
        assertThat(service.cancelByCyclist(first.getId(), 1L).getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(service.accept(second.getId()).getStatus()).isEqualTo(AppointmentStatus.ACCEPTED);
        assertThat(service.complete(second.getId()).getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(occupied(workshopId)).isEqualTo(1);
        assertThatThrownBy(() -> service.cancelByWorkshop(second.getId(), workshopId))
                .isInstanceOf(InvalidAppointmentTransitionException.class);
    }

    @Test
    void rejectsAndCancelsOnlyAllowedTransitions() {
        long workshopId = 1002L;
        Appointment first = pending(workshopId);
        Appointment second = pending(workshopId);

        assertThatThrownBy(() -> service.complete(first.getId())).isInstanceOf(InvalidAppointmentTransitionException.class);
        assertThat(service.reject(first.getId()).getStatus()).isEqualTo(AppointmentStatus.REJECTED);
        assertThatThrownBy(() -> service.accept(first.getId())).isInstanceOf(InvalidAppointmentTransitionException.class);
        assertThatThrownBy(() -> service.cancelByWorkshop(second.getId(), 999L))
                .isInstanceOf(BusinessValidationException.class);
        assertThat(service.cancelByWorkshop(second.getId(), workshopId).getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
    }

    @Test
    void concurrentAcceptancesCompeteForOneVacancyAndInitializeOneDayRow() throws Exception {
        long workshopId = 1003L;
        available(workshopId);
        Appointment first = pending(workshopId);
        Appointment second = pending(workshopId);

        assertThat(locks.existsByWorkshopIdAndAppointmentDate(workshopId, DATE)).isFalse();
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Class<?>> left = executor.submit(acceptAfter(barrier, first.getId()));
            Future<Class<?>> right = executor.submit(acceptAfter(barrier, second.getId()));
            assertThat(List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(Appointment.class, CapacityExceededException.class);
        }
        assertThat(occupied(workshopId)).isEqualTo(1);
        assertThat(locks.findAll().stream()
                .filter(row -> row.getWorkshopId().equals(workshopId) && row.getAppointmentDate().equals(DATE)))
                .hasSize(1);
    }

    @Test
    void concurrentRejectionCannotOverwriteAnAcceptanceOfTheSameAppointment() throws Exception {
        long workshopId = 1004L;
        available(workshopId);
        Appointment current = pending(workshopId);
        var barrier = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Class<?>> accept = executor.submit(acceptAfter(barrier, current.getId()));
            Future<Class<?>> reject = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return transitionResult(() -> service.reject(current.getId()));
            });
            assertThat(List.of(accept.get(10, TimeUnit.SECONDS), reject.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(Appointment.class, InvalidAppointmentTransitionException.class);
        }
        assertThat(service.findById(current.getId()).getStatus())
                .isIn(AppointmentStatus.ACCEPTED, AppointmentStatus.REJECTED);
    }

    @Test
    void completedAppointmentStillOccupiesTheLastVacancy() {
        long workshopId = 1005L;
        available(workshopId);
        Appointment served = pending(workshopId);
        Appointment waiting = pending(workshopId);

        service.accept(served.getId());
        service.complete(served.getId());

        assertThat(occupied(workshopId)).isEqualTo(1);
        assertThatThrownBy(() -> service.accept(waiting.getId())).isInstanceOf(CapacityExceededException.class);
        assertThat(service.findById(waiting.getId()).getStatus()).isEqualTo(AppointmentStatus.PENDING);
    }

    private Callable<Class<?>> acceptAfter(CyclicBarrier barrier, Long id) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return transitionResult(() -> service.accept(id));
        };
    }

    private Class<?> transitionResult(Runnable transition) {
        try {
            transition.run();
            return Appointment.class;
        } catch (CapacityExceededException | InvalidAppointmentTransitionException exception) {
            return exception.getClass();
        }
    }

    private void available(long workshopId) {
        when(workshop.findWorkshop(workshopId))
                .thenReturn(new WorkshopGateway.WorkshopDetails(true, 1, Set.of(DATE.getDayOfWeek())));
        when(workshop.findCategories(workshopId))
                .thenReturn(List.of(new WorkshopGateway.Category(ServiceType.REPAIR, true)));
    }

    private long occupied(long workshopId) {
        return appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(workshopId, DATE, List.of(AppointmentStatus.ACCEPTED, AppointmentStatus.COMPLETED));
    }

    private Appointment pending(long workshopId) {
        return appointments.saveAndFlush(new Appointment(1L, 2L, workshopId, ServiceType.REPAIR, DATE));
    }
}
