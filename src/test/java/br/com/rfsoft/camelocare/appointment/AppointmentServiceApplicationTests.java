package br.com.rfsoft.camelocare.appointment;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// The context smoke test runs independently of PostgreSQL credentials.
@SpringBootTest(properties = "spring.autoconfigure.exclude="
        + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration")
class AppointmentServiceApplicationTests {

    @Test
    void contextLoads() {
    }
}
