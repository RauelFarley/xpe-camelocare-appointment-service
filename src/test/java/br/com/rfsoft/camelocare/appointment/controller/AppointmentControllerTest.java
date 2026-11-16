package br.com.rfsoft.camelocare.appointment.controller;

import br.com.rfsoft.camelocare.appointment.entity.Appointment;
import br.com.rfsoft.camelocare.appointment.enums.AppointmentStatus;
import br.com.rfsoft.camelocare.appointment.enums.ServiceType;
import br.com.rfsoft.camelocare.appointment.exception.BusinessValidationException;
import br.com.rfsoft.camelocare.appointment.exception.CapacityExceededException;
import br.com.rfsoft.camelocare.appointment.exception.ExternalServiceUnavailableException;
import br.com.rfsoft.camelocare.appointment.exception.InvalidAppointmentTransitionException;
import br.com.rfsoft.camelocare.appointment.exception.ResourceNotFoundException;
import br.com.rfsoft.camelocare.appointment.service.AppointmentAvailability;
import br.com.rfsoft.camelocare.appointment.service.AppointmentService;
import br.com.rfsoft.camelocare.appointment.service.command.AppointmentCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AppointmentController.class)
class AppointmentControllerTest {

    private static final String PATH = "/api/v1/appointments";
    private static final String ITEM = PATH + "/7";
    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);
    private static final String BODY = """
            {"cyclistId":1,"equipmentId":2,"workshopId":3,
             "serviceType":"REPAIR","appointmentDate":"2026-12-01"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AppointmentService service;

    @Test
    void createsPendingAppointmentWithLocation() throws Exception {
        Appointment result = appointment(AppointmentStatus.PENDING);
        when(service.create(new AppointmentCommand(1L, 2L, 3L, ServiceType.REPAIR, DATE))).thenReturn(result);

        create(BODY).andExpect(status().isCreated())
                .andExpect(header().string("Location", ITEM))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.cyclistId").value(1))
                .andExpect(jsonPath("$.equipmentId").value(2))
                .andExpect(jsonPath("$.workshopId").value(3))
                .andExpect(jsonPath("$.serviceType").value("REPAIR"))
                .andExpect(jsonPath("$.appointmentDate").value("2026-12-01"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-01T10:00:00"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-01T10:00:00"));
    }

    @ParameterizedTest
    @CsvSource({"'{}', cyclistId", "'{\"cyclistId\":1,\"equipmentId\":0,\"workshopId\":3,\"serviceType\":\"REPAIR\",\"appointmentDate\":\"2026-12-01\"}', equipmentId",
            "'{\"cyclistId\":1,\"equipmentId\":2,\"workshopId\":3,\"serviceType\":\"REPAIR\"}', appointmentDate"})
    void rejectsInvalidCreationFields(String body, String field) throws Exception {
        problem(create(body), 400).andExpect(jsonPath("$.fields[?(@ == '" + field + "')]").exists());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"serviceType\":\"UNKNOWN\"}"})
    void rejectsUnreadableBody(String body) throws Exception {
        problem(create(body), 400);
        verifyNoInteractions(service);
    }

    @Test
    void mapsBusinessValidationFromService() throws Exception {
        when(service.create(any())).thenThrow(new BusinessValidationException("Data inválida."));
        problem(create(BODY), 400).andExpect(jsonPath("$.detail").value("Data inválida."));
    }

    @Test
    void findsById() throws Exception {
        Appointment result = appointment(AppointmentStatus.PENDING);
        when(service.findById(7L)).thenReturn(result);
        mvc.perform(get(ITEM)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(7));
    }

    @Test
    void mapsMissingAppointment() throws Exception {
        when(service.findById(7L)).thenThrow(new ResourceNotFoundException("Agendamento não encontrado."));
        problem(mvc.perform(get(ITEM)), 404);
    }

    @Test
    void listsByCyclist() throws Exception {
        Appointment result = appointment(AppointmentStatus.PENDING);
        when(service.findByCyclistId(1L)).thenReturn(List.of(result));
        mvc.perform(get(PATH).param("cyclistId", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(7));
    }

    @Test
    void listsByWorkshop() throws Exception {
        Appointment result = appointment(AppointmentStatus.ACCEPTED);
        when(service.findByWorkshopId(3L)).thenReturn(List.of(result));
        mvc.perform(get(PATH).param("workshopId", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("ACCEPTED"));
    }

    @Test
    void returnsEmptyArray() throws Exception {
        when(service.findByWorkshopId(3L)).thenReturn(List.of());
        mvc.perform(get(PATH).param("workshopId", "3")).andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?cyclistId=1&workshopId=3", "?cyclistId=1&workshopId=", "?cyclistId=abc", "?workshopId="})
    void rejectsMissingConflictingOrMalformedFilters(String query) throws Exception {
        problem(mvc.perform(get(PATH + query)), 400);
        verifyNoInteractions(service);
    }

    @Test
    void rejectsInvalidPathId() throws Exception {
        problem(mvc.perform(get(PATH + "/abc")), 400);
        verifyNoInteractions(service);
    }

    @Test
    void acceptsAppointment() throws Exception {
        Appointment result = appointment(AppointmentStatus.ACCEPTED);
        when(service.accept(7L)).thenReturn(result);
        transition("accept", "ACCEPTED");
    }

    @Test
    void rejectsAppointment() throws Exception {
        Appointment result = appointment(AppointmentStatus.REJECTED);
        when(service.reject(7L)).thenReturn(result);
        transition("reject", "REJECTED");
    }

    @Test
    void completesAppointment() throws Exception {
        Appointment result = appointment(AppointmentStatus.COMPLETED);
        when(service.complete(7L)).thenReturn(result);
        transition("complete", "COMPLETED");
    }

    @Test
    void cancelsByCyclist() throws Exception {
        Appointment result = appointment(AppointmentStatus.CANCELLED);
        when(service.cancelByCyclist(7L, 1L)).thenReturn(result);
        cancel("cancel-by-cyclist", "{\"cyclistId\":1}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancelsByWorkshop() throws Exception {
        Appointment result = appointment(AppointmentStatus.CANCELLED);
        when(service.cancelByWorkshop(7L, 3L)).thenReturn(result);
        cancel("cancel-by-workshop", "{\"workshopId\":3}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @ParameterizedTest
    @CsvSource({"cancel-by-cyclist, '{}'", "cancel-by-workshop, '{\"workshopId\":-1}'"})
    void rejectsInvalidCancellation(String action, String body) throws Exception {
        problem(cancel(action, body), 400);
        verifyNoInteractions(service);
    }

    @Test
    void mapsInvalidTransitionToConflict() throws Exception {
        when(service.complete(7L)).thenThrow(new InvalidAppointmentTransitionException("Transição inválida."));
        problem(mvc.perform(patch(ITEM + "/complete")), 409);
    }

    @Test
    void mapsCapacityExhaustionToConflict() throws Exception {
        when(service.accept(7L)).thenThrow(new CapacityExceededException("Capacidade esgotada."));
        problem(mvc.perform(patch(ITEM + "/accept")), 409);
    }

    @Test
    void mapsDependencyFailureToServiceUnavailable() throws Exception {
        when(service.create(any())).thenThrow(new ExternalServiceUnavailableException("Serviço externo indisponível."));
        problem(create(BODY), 503);
    }

    @Test
    void returnsAvailability() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 21);
        when(service.availability(3L, date)).thenReturn(new AppointmentAvailability(3L, date, 2, 2, 0, true));

        mvc.perform(get(PATH + "/availability").param("workshopId", "3").param("date", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"workshopId":3,"date":"2026-12-21","dailyCapacity":2,"occupied":2,"available":0,"open":true}
                        """));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?workshopId=3", "?date=2026-12-21", "?workshopId=x&date=2026-12-21",
            "?workshopId=3&date=2026-02-30"})
    void rejectsMalformedAvailabilityParameters(String query) throws Exception {
        problem(mvc.perform(get(PATH + "/availability" + query)), 400);
        verifyNoInteractions(service);
    }

    @Test
    void mapsAvailabilityBusinessValidation() throws Exception {
        when(service.availability(0L, DATE)).thenThrow(new BusinessValidationException("ID inválido."));
        problem(mvc.perform(get(PATH + "/availability").param("workshopId", "0").param("date", DATE.toString())), 400);
    }

    @Test
    void mapsMissingWorkshopForAvailability() throws Exception {
        when(service.availability(99L, DATE)).thenThrow(new ResourceNotFoundException("Oficina não encontrada."));
        problem(mvc.perform(get(PATH + "/availability").param("workshopId", "99").param("date", DATE.toString())), 404);
    }

    @Test
    void mapsUnavailableWorkshopDependencyForAvailability() throws Exception {
        when(service.availability(3L, DATE)).thenThrow(new ExternalServiceUnavailableException("Workshop indisponível."));
        problem(mvc.perform(get(PATH + "/availability").param("workshopId", "3").param("date", DATE.toString())), 503);
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions cancel(String action, String body) throws Exception {
        return mvc.perform(patch(ITEM + "/" + action).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void transition(String action, String state) throws Exception {
        mvc.perform(patch(ITEM + "/" + action))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(state));
    }

    private ResultActions problem(ResultActions result, int code) throws Exception {
        return result.andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.detail").isString());
    }

    private Appointment appointment(AppointmentStatus status) {
        Appointment value = mock(Appointment.class);
        when(value.getId()).thenReturn(7L);
        when(value.getCyclistId()).thenReturn(1L);
        when(value.getEquipmentId()).thenReturn(2L);
        when(value.getWorkshopId()).thenReturn(3L);
        when(value.getServiceType()).thenReturn(ServiceType.REPAIR);
        when(value.getAppointmentDate()).thenReturn(DATE);
        when(value.getStatus()).thenReturn(status);
        LocalDateTime timestamp = DATE.atTime(10, 0);
        when(value.getCreatedAt()).thenReturn(timestamp);
        when(value.getUpdatedAt()).thenReturn(timestamp);
        return value;
    }
}
