package com.boticaestrella.controlador;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.servicio.AlertaCorreoSmartCareService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/smartcare/cron")
public class SmartCareCronController {

    private static final String HEADER_SECRETO = "X-Cron-Secret";
    private static final int LONGITUD_MINIMA_SECRETO = 32;

    private final AlertaCorreoSmartCareService alertaService;
    private final String secretoCron;

    public SmartCareCronController(
            AlertaCorreoSmartCareService alertaService,
            @Value("${SMARTCARE_CRON_SECRET:${smartcare.alertas.cron-secret:}}") String secretoCron
    ) {
        this.alertaService = alertaService;
        this.secretoCron = secretoCron;
    }

    @PostMapping("/enviar-alertas")
    public ResponseEntity<?> enviarAlertas(
            @RequestHeader(name = HEADER_SECRETO, required = false) String secretoRecibido
    ) throws Exception {
        if (secretoCron == null || secretoCron.length() < LONGITUD_MINIMA_SECRETO) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "El endpoint cron no está configurado correctamente."));
        }

        if (!secretoValido(secretoRecibido)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Secreto cron inválido."));
        }

        ResultadoAlertasSmartCareDTO resultado = alertaService.enviarAlertasPendientes();
        return ResponseEntity.ok(resultado);
    }

    private boolean secretoValido(String recibido) {
        if (recibido == null) {
            return false;
        }

        return MessageDigest.isEqual(
                secretoCron.getBytes(StandardCharsets.UTF_8),
                recibido.getBytes(StandardCharsets.UTF_8)
        );
    }
}
