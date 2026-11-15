package br.com.rfsoft.camelocare.appointment.repository;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AppointmentRepositoryTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void persistsPendingAppointmentWithTimestampsAndTextEnums() {
        Long id = save(1L, 10L, DATE, ServiceType.REVISION).getId();
        entityManager.clear();

        Appointment appointment = appointments.findById(id).orElseThrow();
        assertThat(appointment.getCyclistId()).isEqualTo(1L);
        assertThat(appointment.getEquipmentId()).isEqualTo(20L);
        assertThat(appointment.getWorkshopId()).isEqualTo(10L);
        assertThat(appointment.getAppointmentDate()).isEqualTo(DATE);
        assertThat(appointment.getServiceType()).isEqualTo(ServiceType.REVISION);
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(appointment.getCreatedAt()).isNotNull().isEqualTo(appointment.getUpdatedAt());
        assertThat(jdbc.queryForObject("SELECT service_type FROM appointment WHERE id = ?", String.class, id))
                .isEqualTo("REVISION");
        assertThat(jdbc.queryForObject("SELECT status FROM appointment WHERE id = ?", String.class, id))
                .isEqualTo("PENDING");
    }

    @Test
    void filtersByCyclistAndWorkshop() {
        Appointment first = save(1L, 10L, DATE, ServiceType.REVISION);
        Appointment second = save(1L, 11L, DATE, ServiceType.REPAIR);
        Appointment third = save(2L, 10L, DATE, ServiceType.REPAIR);

        assertThat(appointments.findByCyclistId(1L)).extracting(Appointment::getId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(appointments.findByWorkshopId(10L)).extracting(Appointment::getId)
                .containsExactlyInAnyOrder(first.getId(), third.getId());
    }

    @Test
    void countsOnlyAcceptedAppointmentsForTheWorkshopAndDate() {
        save(1L, 10L, DATE, ServiceType.REPAIR);
        markAccepted(save(2L, 10L, DATE, ServiceType.REVISION));
        markAccepted(save(3L, 10L, DATE, ServiceType.REPAIR));
        markAccepted(save(4L, 11L, DATE, ServiceType.REPAIR));
        markAccepted(save(5L, 10L, DATE.plusDays(1), ServiceType.REPAIR));

        assertThat(appointments.countByWorkshopIdAndAppointmentDateAndStatus(
                10L, DATE, AppointmentStatus.ACCEPTED)).isEqualTo(2);
    }

    private Appointment save(Long cyclistId, Long workshopId, LocalDate date, ServiceType type) {
        return appointments.saveAndFlush(new Appointment(cyclistId, 20L, workshopId, type, date));
    }

    private void markAccepted(Appointment appointment) {
        // Seed the query fixture directly while transitions remain out of scope.
        jdbc.update("UPDATE appointment SET status = ? WHERE id = ?",
                AppointmentStatus.ACCEPTED.name(), appointment.getId());
    }
}
