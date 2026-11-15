package br.com.rfsoft.camelocare.appointment.exception;

public class InvalidAppointmentTransitionException extends RuntimeException {

    public InvalidAppointmentTransitionException(String message) {
        super(message);
    }
}
