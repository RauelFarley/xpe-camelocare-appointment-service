package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.CapacityExceededException;
import br.com.rfsoft.camelocare.appointment.integration.ClientGateway;
import br.com.rfsoft.camelocare.appointment.integration.WorkshopGateway;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentDayLockRepository;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Opt-in: requires an independently initialized PostgreSQL cluster on port 55432. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(AppointmentPostgresConcurrencyTest.IsolationConfiguration.class)
@EnabledIfEnvironmentVariable(named = "SPRINT3_PG_DATA", matches = ".+")
class AppointmentPostgresConcurrencyTest {
    private static final String URL = "jdbc:postgresql://127.0.0.1:55432/sprint3_concurrency_test";
    private static final String USER = "sprint3_runner";
    private static final long WORKSHOP = 320024L;
    private static final LocalDate DATE = LocalDate.of(2036, 12, 22);

    @Autowired private AppointmentService service;
    @Autowired private AppointmentRepository appointments;
    @Autowired private AppointmentDayLockRepository locks;
    @Autowired private DataSource dataSource;
    @MockitoBean private ClientGateway client;
    @MockitoBean private WorkshopGateway workshop;

    @DynamicPropertySource
    static void isolatedProperties(DynamicPropertyRegistry properties) throws Exception {
        // A read-only connection verifies the cluster BEFORE Spring/Flyway can perform writes.
        try (Connection connection = DriverManager.getConnection(URL, USER, "")) {
            verifyIsolation(connection);
        }
        properties.add("spring.datasource.url", () -> URL);
        properties.add("spring.datasource.username", () -> USER);
        properties.add("spring.datasource.password", () -> "");
        properties.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        properties.add("spring.datasource.hikari.maximum-pool-size", () -> 10);
        properties.add("spring.datasource.hikari.connection-timeout", () -> 10000);
        properties.add("spring.flyway.url", () -> URL);
        properties.add("spring.flyway.user", () -> USER);
        properties.add("spring.flyway.password", () -> "");
        properties.add("spring.flyway.enabled", () -> true);
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    static void verifyIsolation(Connection connection) throws Exception {
        String expected = System.getenv("SPRINT3_PG_DATA");
        if (expected == null || expected.isBlank()) throw new IllegalStateException("Missing isolated data directory");
        Path expectedPath = Path.of(expected).toRealPath();
        if (!expectedPath.getFileName().toString().equals("data")
                || !expectedPath.getParent().getFileName().toString().startsWith("sprint3-postgres-")) {
            throw new IllegalStateException("Unexpected isolated directory");
        }
        connection.setReadOnly(true);
        try (var statement = connection.createStatement(); var result = statement.executeQuery(
                "SELECT current_database(), host(inet_server_addr()), inet_server_port(), "
                + "current_setting('data_directory'), current_setting('server_version')")) {
            if (!result.next()
                    || !"sprint3_concurrency_test".equals(result.getString(1))
                    || !"127.0.0.1".equals(result.getString(2))
                    || result.getInt(3) != 55432
                    || !expectedPath.equals(Path.of(result.getString(4)).toRealPath())
                    || !"16.4".equals(result.getString(5))) {
                throw new IllegalStateException("PostgreSQL isolation verification failed; aborting");
            }
            System.out.println("ISOLATION_OK database=" + result.getString(1) + " address=" + result.getString(2)
                    + " port=" + result.getInt(3) + " data=" + result.getString(4) + " version=" + result.getString(5));
        } finally {
            connection.setReadOnly(false);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class IsolationConfiguration {
        @Bean
        static BeanPostProcessor verifyActualDataSourceBeforeUse() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof DataSource source) {
                        try (Connection connection = source.getConnection()) {
                            verifyIsolation(connection);
                        } catch (Exception failure) {
                            throw new IllegalStateException("Actual DataSource is not the isolated PostgreSQL", failure);
                        }
                    }
                    return bean;
                }
            };
        }
    }

    @Test
    void onlyTwoOfThreeConcurrentAcceptancesCanCommit() throws Exception {
        try (Connection connection = dataSource.getConnection()) { verifyIsolation(connection); }
        // Fresh cluster required: do not delete or overwrite data to make the test repeatable.
        assertThat(appointments.count()).isZero();
        assertThat(locks.count()).isZero();
        when(workshop.findWorkshop(WORKSHOP)).thenReturn(
                new WorkshopGateway.WorkshopDetails(true, 2, Set.of(DATE.getDayOfWeek())));
        when(workshop.findCategories(WORKSHOP)).thenReturn(
                List.of(new WorkshopGateway.Category(ServiceType.REPAIR, true)));
        List<Long> ids = new ArrayList<>();
        for (long cyclist = 1; cyclist <= 3; cyclist++) {
            ids.add(appointments.saveAndFlush(new Appointment(cyclist, cyclist, WORKSHOP, ServiceType.REPAIR, DATE)).getId());
        }
        CyclicBarrier barrier = new CyclicBarrier(3);
        List<Outcome> outcomes = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(3)) {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (Long id : ids) {
                futures.add(executor.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    try {
                        service.accept(id);
                        return new Outcome(id, "ACCEPTED");
                    } catch (CapacityExceededException expected) {
                        return new Outcome(id, "CAPACITY_EXCEEDED");
                    }
                }));
            }
            for (Future<Outcome> future : futures) outcomes.add(future.get(30, TimeUnit.SECONDS));
        }
        assertThat(outcomes.stream().map(Outcome::result).toList())
                .containsExactlyInAnyOrder("ACCEPTED", "ACCEPTED", "CAPACITY_EXCEEDED");
        for (Outcome outcome : outcomes) {
            var persisted = appointments.findById(outcome.id()).orElseThrow();
            assertThat(persisted.getStatus()).isEqualTo(outcome.result().equals("ACCEPTED")
                    ? AppointmentStatus.ACCEPTED : AppointmentStatus.PENDING);
            System.out.println("CONCURRENT_RESULT id=" + outcome.id() + " result=" + outcome.result()
                    + " persisted=" + persisted.getStatus());
        }
        assertThat(appointments.count()).isEqualTo(3);
        assertThat(appointments.countByWorkshopIdAndAppointmentDateAndStatusIn(
                WORKSHOP, DATE, List.of(AppointmentStatus.ACCEPTED, AppointmentStatus.COMPLETED))).isEqualTo(2);
        assertThat(locks.count()).isEqualTo(1);
        assertThat(locks.findAll().getFirst().getWorkshopId()).isEqualTo(WORKSHOP);
        assertThat(locks.findAll().getFirst().getAppointmentDate()).isEqualTo(DATE);
        System.out.println("CONSISTENCY_OK accepted=2 pending=1 occupied=2 day_lock_rows=1 workshop=" + WORKSHOP + " date=" + DATE);
    }

    private record Outcome(Long id, String result) { }
}

