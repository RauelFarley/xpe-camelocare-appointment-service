package br.com.rfsoft.camelocare.appointment.service;

import br.com.rfsoft.camelocare.appointment.entity.AppointmentDayLock;
import br.com.rfsoft.camelocare.appointment.repository.AppointmentDayLockRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.LocalDate;

@Component
class AppointmentDayLocks {

    private final AppointmentDayLockRepository locks;
    private final TransactionTemplate initialization;

    AppointmentDayLocks(AppointmentDayLockRepository locks, PlatformTransactionManager transactions) {
        this.locks = locks;
        initialization = new TransactionTemplate(transactions);
        initialization.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    void ensureExists(Long workshopId, LocalDate date) {
        try {
            initialization.executeWithoutResult(transaction -> {
                if (!locks.existsByWorkshopIdAndAppointmentDate(workshopId, date)) {
                    locks.saveAndFlush(new AppointmentDayLock(workshopId, date));
                }
            });
        } catch (DataIntegrityViolationException exception) {
            // The losing insert has already rolled back before looking for the winner's row.
            if (!isUniqueViolation(exception) || !locks.existsByWorkshopIdAndAppointmentDate(workshopId, date)) {
                throw exception;
            }
        }
    }

    private boolean isUniqueViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
