package br.com.rfsoft.camelocare.appointment.integration;

import br.com.rfsoft.camelocare.appointment.enums.ServiceType;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;

public interface WorkshopGateway {

    WorkshopDetails findWorkshop(Long workshopId);

    List<Category> findCategories(Long workshopId);

    record WorkshopDetails(Boolean active, Integer dailyCapacity, Set<DayOfWeek> workingDays) {
    }

    record Category(ServiceType type, Boolean active) {
    }
}
