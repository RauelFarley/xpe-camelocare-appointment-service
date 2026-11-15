package br.com.rfsoft.camelocare.appointment.repository;

import br.com.rfsoft.camelocare.appointment.entity.AppointmentDayLock;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AppointmentDayLockRepositoryTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);

    @Autowired
    private AppointmentDayLockRepository locks;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void persistsAndLocksTheRowForTheExactWorkshopAndDate() {
        Long id = locks.saveAndFlush(new AppointmentDayLock(10L, DATE)).getId();
        locks.saveAndFlush(new AppointmentDayLock(11L, DATE));
        locks.saveAndFlush(new AppointmentDayLock(10L, DATE.plusDays(1)));
        entityManager.clear();

        AppointmentDayLock locked = locks.findByWorkshopIdAndAppointmentDate(10L, DATE).orElseThrow();
        assertThat(locked.getId()).isEqualTo(id);
        assertThat(locked.getWorkshopId()).isEqualTo(10L);
        assertThat(locked.getAppointmentDate()).isEqualTo(DATE);
        assertThat(entityManager.getEntityManager().getLockMode(locked)).isEqualTo(LockModeType.PESSIMISTIC_WRITE);
        assertThat(locks.findByWorkshopIdAndAppointmentDate(11L, DATE.plusDays(1))).isEmpty();
    }

    @Test
    void rejectsDuplicateWorkshopAndDateInTheDatabase() {
        locks.saveAndFlush(new AppointmentDayLock(10L, DATE));

        assertThatThrownBy(() -> locks.saveAndFlush(new AppointmentDayLock(10L, DATE)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasRootCauseInstanceOf(SQLIntegrityConstraintViolationException.class);
    }
}
