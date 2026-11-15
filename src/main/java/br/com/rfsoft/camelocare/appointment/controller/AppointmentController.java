package br.com.rfsoft.camelocare.appointment.controller;

import br.com.rfsoft.camelocare.appointment.dto.AppointmentRequest;
import br.com.rfsoft.camelocare.appointment.dto.AppointmentResponse;
import br.com.rfsoft.camelocare.appointment.dto.CancelByCyclistRequest;
import br.com.rfsoft.camelocare.appointment.dto.CancelByWorkshopRequest;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.service.AppointmentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping(AppointmentController.PATH)
public class AppointmentController {

    static final String PATH = "/api/v1/appointments";

    private final AppointmentService service;

    public AppointmentController(AppointmentService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody AppointmentRequest request) {
        AppointmentResponse created = AppointmentResponse.from(service.create(request.toCommand()));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    public AppointmentResponse findById(@PathVariable Long id) {
        return AppointmentResponse.from(service.findById(id));
    }

    @GetMapping
    public List<AppointmentResponse> list(@RequestParam(required = false) String cyclistId,
                                          @RequestParam(required = false) String workshopId) {
        if ((cyclistId == null) == (workshopId == null)) {
            throw new BusinessValidationException("Informe exatamente um filtro: cyclistId ou workshopId.");
        }
        var appointments = cyclistId != null
                ? service.findByCyclistId(parseFilter(cyclistId))
                : service.findByWorkshopId(parseFilter(workshopId));
        return appointments.stream().map(AppointmentResponse::from).toList();
    }

    private Long parseFilter(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException exception) {
            throw new BusinessValidationException("Filtro com formato inválido.");
        }
    }

    @PatchMapping("/{id}/accept")
    public AppointmentResponse accept(@PathVariable Long id) {
        return AppointmentResponse.from(service.accept(id));
    }

    @PatchMapping("/{id}/reject")
    public AppointmentResponse reject(@PathVariable Long id) {
        return AppointmentResponse.from(service.reject(id));
    }

    @PatchMapping("/{id}/cancel-by-cyclist")
    public AppointmentResponse cancelByCyclist(@PathVariable Long id, @Valid @RequestBody CancelByCyclistRequest request) {
        return AppointmentResponse.from(service.cancelByCyclist(id, request.cyclistId()));
    }

    @PatchMapping("/{id}/cancel-by-workshop")
    public AppointmentResponse cancelByWorkshop(@PathVariable Long id, @Valid @RequestBody CancelByWorkshopRequest request) {
        return AppointmentResponse.from(service.cancelByWorkshop(id, request.workshopId()));
    }

    @PatchMapping("/{id}/complete")
    public AppointmentResponse complete(@PathVariable Long id) {
        return AppointmentResponse.from(service.complete(id));
    }
}
