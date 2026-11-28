package com.boticaestrella.controlador;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.servicio.AlertaCorreoSmartCareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmartCareCronControllerTest {

    private static final String SECRETO = "0123456789abcdef0123456789abcdef";

    @Mock
    private AlertaCorreoSmartCareService alertaService;

    @Test
    void enviarAlertas_sinSecretoCorrectoRespondeUnauthorized() throws Exception {
        SmartCareCronController controller = new SmartCareCronController(alertaService, SECRETO);

        ResponseEntity<?> response = controller.enviarAlertas("incorrecto");

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(alertaService);
    }

    @Test
    void enviarAlertas_sinConfigurarSecretoRespondeServiceUnavailable() throws Exception {
        SmartCareCronController controller = new SmartCareCronController(alertaService, "");

        ResponseEntity<?> response = controller.enviarAlertas(SECRETO);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verifyNoInteractions(alertaService);
    }

    @Test
    void enviarAlertas_conSecretoCorrectoEjecutaProceso() throws Exception {
        SmartCareCronController controller = new SmartCareCronController(alertaService, SECRETO);
        ResultadoAlertasSmartCareDTO resultado =
                new ResultadoAlertasSmartCareDTO(1, 1, 1, 0, List.of());
        when(alertaService.enviarAlertasPendientes()).thenReturn(resultado);

        ResponseEntity<?> response = controller.enviarAlertas(SECRETO);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(resultado, response.getBody());
        verify(alertaService).enviarAlertasPendientes();
    }
}
