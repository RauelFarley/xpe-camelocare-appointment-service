package br.com.rfsoft.camelocare.appointment.controller;

import br.com.rfsoft.camelocare.appointment.dto.AppointmentAvailabilityResponse;
import br.com.rfsoft.camelocare.appointment.dto.AppointmentRequest;
import br.com.rfsoft.camelocare.appointment.dto.AppointmentResponse;
import br.com.rfsoft.camelocare.appointment.dto.CancelByCyclistRequest;
import br.com.rfsoft.camelocare.appointment.dto.CancelByWorkshopRequest;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.service.AppointmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.format.annotation.DateTimeFormat;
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
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(AppointmentController.PATH)
public class AppointmentController {

    static final String PATH = "/api/v1/appointments";

    private final AppointmentService service;

    public AppointmentController(AppointmentService service) {
        this.service = service;
    }

    @Operation(tags = "Appointments", summary = "Criar solicitação PENDING",
            description = "A data deve ser atual ou futura. PENDING não ocupa vaga.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Recurso criado", useReturnTypeSchema = true,
                            headers = @Header(name = "Location", description = "URI do recurso criado",
                                    schema = @Schema(type = "string", format = "uri-reference"))),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Dependência externa indisponível",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PostMapping
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody AppointmentRequest request) {
        AppointmentResponse created = AppointmentResponse.from(service.create(request.toCommand()));
        return ResponseEntity.created(URI.create(PATH + "/" + created.id())).body(created);
    }

    @Operation(tags = "Availability", summary = "Consultar disponibilidade diária",
            description = "Consulta informativa, sem reserva. ACCEPTED e COMPLETED ocupam vagas. open indica oficina ativa e em funcionamento. Oficina aberta pode estar lotada. Oficina fechada retorna open=false e available=0. A data deve ser atual ou futura.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Disponibilidade diária", content = @Content(
                            mediaType = "application/json", schema = @Schema(implementation = AppointmentAvailabilityResponse.class),
                            examples = @ExampleObject(value = """
                                    {"workshopId":3,"date":"2026-12-21","dailyCapacity":2,"occupied":2,"available":0,"open":true}
                                    """))),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Dependência externa indisponível",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/availability")
    public AppointmentAvailabilityResponse availability(
            @Parameter(description = "ID positivo da oficina", example = "3",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"))
            @RequestParam Long workshopId,
            @Parameter(description = "Data atual ou futura em formato ISO", example = "2026-12-21")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return AppointmentAvailabilityResponse.from(service.availability(workshopId, date));
    }

    @Operation(tags = "Appointments", summary = "Consultar agendamento",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @GetMapping("/{id}")
    public AppointmentResponse findById(@PathVariable Long id) {
        return AppointmentResponse.from(service.findById(id));
    }

    @Operation(tags = "Appointments", summary = "Listar por ciclista ou oficina",
            description = "Informe exatamente um filtro positivo, cyclistId ou workshopId.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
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

    @Operation(tags = "Appointments", summary = "Aceitar agendamento",
            description = "Somente PENDING pode ser aceito. ACCEPTED e COMPLETED ocupam vaga, e PENDING, REJECTED e CANCELLED ficam fora da contagem.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Capacidade esgotada ou transição inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "503", description = "Dependência externa indisponível",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PatchMapping("/{id}/accept")
    public AppointmentResponse accept(@PathVariable Long id) {
        return AppointmentResponse.from(service.accept(id));
    }

    @Operation(tags = "Appointments", summary = "Recusar agendamento",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Transição inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PatchMapping("/{id}/reject")
    public AppointmentResponse reject(@PathVariable Long id) {
        return AppointmentResponse.from(service.reject(id));
    }

    @Operation(tags = "Appointments", summary = "Cancelar pelo ciclista",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Transição inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PatchMapping("/{id}/cancel-by-cyclist")
    public AppointmentResponse cancelByCyclist(@PathVariable Long id, @Valid @RequestBody CancelByCyclistRequest request) {
        return AppointmentResponse.from(service.cancelByCyclist(id, request.cyclistId()));
    }

    @Operation(tags = "Appointments", summary = "Cancelar pela oficina",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Transição inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PatchMapping("/{id}/cancel-by-workshop")
    public AppointmentResponse cancelByWorkshop(@PathVariable Long id, @Valid @RequestBody CancelByWorkshopRequest request) {
        return AppointmentResponse.from(service.cancelByWorkshop(id, request.workshopId()));
    }

    @Operation(tags = "Appointments", summary = "Concluir agendamento",
            description = "Um atendimento COMPLETED continua ocupando a vaga.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Operação concluída", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Entrada ou regra de negócio inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "404", description = "Recurso inexistente",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class))),
                    @ApiResponse(responseCode = "409", description = "Transição inválida",
                            content = @Content(mediaType = "application/problem+json",
                                    schema = @Schema(implementation = ProblemDetail.class)))
            })
    @PatchMapping("/{id}/complete")
    public AppointmentResponse complete(@PathVariable Long id) {
        return AppointmentResponse.from(service.complete(id));
    }
}
