package com.boticaestrella.servicio;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.evento.TratamientoPautaActualizadaEvent;
import com.boticaestrella.evento.TratamientoRegistradoEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmartCareAlertSchedulerTest {

    @Mock
    private AlertaCorreoSmartCareService alertaService;

    @Test
    void revisarAlertasPendientes_ejecutaRevisionAutomatica() throws Exception {
        when(alertaService.enviarAlertasPendientes())
                .thenReturn(new ResultadoAlertasSmartCareDTO(0, 0, 0, 0, List.of()));
        SmartCareAlertScheduler scheduler = new SmartCareAlertScheduler(alertaService);

        scheduler.revisarAlertasPendientes();

        verify(alertaService).enviarAlertasPendientes();
    }

    @Test
    void revisarAlertaTrasEditarPauta_revisaTratamientoEditado() throws Exception {
        SmartCareAlertScheduler scheduler = new SmartCareAlertScheduler(alertaService);

        scheduler.revisarAlertaTrasEditarPauta(new TratamientoPautaActualizadaEvent(42));

        verify(alertaService).enviarAlertaSiCorresponde(42);
    }

    @Test
    void revisarAlertaTrasRegistrarTratamiento_revisaElTratamientoNuevo() throws Exception {
        SmartCareAlertScheduler scheduler = new SmartCareAlertScheduler(alertaService);

        scheduler.revisarAlertaTrasRegistrarTratamiento(new TratamientoRegistradoEvent(43));

        verify(alertaService).enviarAlertaSiCorresponde(43);
    }
}
