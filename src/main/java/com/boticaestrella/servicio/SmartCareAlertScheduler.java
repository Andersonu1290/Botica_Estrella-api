package com.boticaestrella.servicio;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.evento.TratamientoPautaActualizadaEvent;
import com.boticaestrella.evento.TratamientoRegistradoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class SmartCareAlertScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(SmartCareAlertScheduler.class);
    private final AlertaCorreoSmartCareService alertaService;

    public SmartCareAlertScheduler(AlertaCorreoSmartCareService alertaService) {
        this.alertaService = alertaService;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void revisarAlertasPendientes() {
        try {
            ResultadoAlertasSmartCareDTO resultado = alertaService.enviarAlertasPendientes();
            LOGGER.info(
                    "Revisión automática SmartCare: {} tratamientos revisados, {} elegibles, {} correos enviados, {} sin correo y {} fallidos.",
                    resultado.tratamientosRevisados(),
                    resultado.tratamientosElegibles(),
                    resultado.alertasEnviadas(),
                    resultado.sinCorreo(),
                    resultado.tratamientosFallidos().size()
            );
        } catch (Exception exception) {
            LOGGER.error("Falló la revisión automática de alertas SmartCare.", exception);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revisarAlertaTrasEditarPauta(TratamientoPautaActualizadaEvent event) {
        try {
            alertaService.enviarAlertaSiCorresponde(event.idTratamiento());
        } catch (Exception exception) {
            LOGGER.error(
                    "Falló la revisión inmediata de alerta SmartCare para el tratamiento {}.",
                    event.idTratamiento(),
                    exception
            );
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revisarAlertaTrasRegistrarTratamiento(TratamientoRegistradoEvent event) {
        try {
            alertaService.enviarAlertaSiCorresponde(event.idTratamiento());
        } catch (Exception exception) {
            LOGGER.error(
                    "Falló la revisión inmediata de alerta SmartCare para el nuevo tratamiento {}.",
                    event.idTratamiento(),
                    exception
            );
        }
    }
}
