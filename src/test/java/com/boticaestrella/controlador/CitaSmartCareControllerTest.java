package com.boticaestrella.controlador;

import com.boticaestrella.dto.CitaSmartCareRequestDTO;
import com.boticaestrella.dto.EstadoCitaSmartCareRequestDTO;
import com.boticaestrella.modelo.CitaSmartCare;
import com.boticaestrella.servicio.CitaSmartCareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CitaSmartCareControllerTest {

    @Mock
    private CitaSmartCareService citaService;

    @InjectMocks
    private CitaSmartCareController citaController;

    private final Principal principal = () -> "paciente";

    @Test
    void listarCitas_devuelveCitasDelUsuarioAutenticado() {
        List<CitaSmartCare> citas = List.of(new CitaSmartCare());
        when(citaService.listarCitas("paciente")).thenReturn(citas);

        assertSame(citas, citaController.listarCitas(principal));
    }

    @Test
    void crearCita_devuelveCreated() {
        CitaSmartCareRequestDTO request = new CitaSmartCareRequestDTO(
                "Control", null, null, LocalDateTime.of(2026, 12, 1, 10, 0), null, null
        );
        CitaSmartCare cita = new CitaSmartCare();
        when(citaService.crearCita("paciente", request)).thenReturn(cita);

        ResponseEntity<CitaSmartCare> resultado = citaController.crearCita(principal, request);

        assertEquals(201, resultado.getStatusCode().value());
        assertSame(cita, resultado.getBody());
    }

    @Test
    void actualizarEstado_delegaElCambioAlServicioConElUsuarioAutenticado() {
        EstadoCitaSmartCareRequestDTO request = new EstadoCitaSmartCareRequestDTO("REALIZADA");
        CitaSmartCare cita = new CitaSmartCare();
        when(citaService.actualizarEstado("paciente", 9, "REALIZADA")).thenReturn(cita);

        CitaSmartCare resultado = citaController.actualizarEstado(principal, 9, request);

        assertSame(cita, resultado);
        verify(citaService).actualizarEstado("paciente", 9, "REALIZADA");
    }

    @Test
    void manejadoresDevuelvenErroresConStatusApropiado() {
        ResponseEntity<Map<String, String>> invalido =
                citaController.manejarDatosInvalidos(new IllegalArgumentException("Datos inválidos"));
        ResponseEntity<Map<String, String>> noEncontrado =
                citaController.manejarNoEncontrado(new NoSuchElementException("Cita no encontrada"));

        assertEquals(400, invalido.getStatusCode().value());
        assertEquals("Datos inválidos", invalido.getBody().get("error"));
        assertEquals(404, noEncontrado.getStatusCode().value());
        assertEquals("Cita no encontrada", noEncontrado.getBody().get("error"));
    }
}
