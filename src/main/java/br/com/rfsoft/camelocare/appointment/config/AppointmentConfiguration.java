package br.com.rfsoft.camelocare.appointment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
class AppointmentConfiguration {

    @Bean
    Clock appointmentClock() {
        return Clock.systemDefaultZone();
    }
}
