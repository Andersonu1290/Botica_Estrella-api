package com.boticaestrella.servicio;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class AlertaCorreoSmartCareService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AlertaCorreoSmartCareService.class);
    private static final int DIAS_UMBRAL_ALERTA = 3;

    private final JavaMailSender mailSender;
    private final TratamientoSmartCareRepository tratamientoRepository;
    private final SmartCareService smartCareService;
    private final String correoRemitente;

    public AlertaCorreoSmartCareService(
            JavaMailSender mailSender,
            TratamientoSmartCareRepository tratamientoRepository,
            SmartCareService smartCareService,
            @Value("${MAIL_FROM:${smartcare.alertas.mail.from:${MAIL_USERNAME:}}}") String correoRemitente
    ) {
        this.mailSender = mailSender;
        this.tratamientoRepository = tratamientoRepository;
        this.smartCareService = smartCareService;
        this.correoRemitente = correoRemitente;
    }

    public synchronized ResultadoAlertasSmartCareDTO enviarAlertasPendientes() throws Exception {
        List<TratamientoSmartCare> pendientes =
                tratamientoRepository.findByEstadoAndAlertaEnviadaFalse("ACTIVO");
        List<Integer> tratamientosFallidos = new ArrayList<>();
        int tratamientosElegibles = 0;
        int alertasEnviadas = 0;
        int sinCorreo = 0;

        for (TratamientoSmartCare tratamiento : pendientes) {
            EstadoEnvio estado = procesarTratamiento(tratamiento);
            if (estado == EstadoEnvio.ENVIADO) {
                tratamientosElegibles++;
                alertasEnviadas++;
            } else if (estado == EstadoEnvio.SIN_CORREO) {
                tratamientosElegibles++;
                sinCorreo++;
            } else if (estado == EstadoEnvio.FALLIDO) {
                tratamientosElegibles++;
                tratamientosFallidos.add(tratamiento.getIdTratamiento());
            }
        }

        return new ResultadoAlertasSmartCareDTO(
                pendientes.size(),
                tratamientosElegibles,
                alertasEnviadas,
                sinCorreo,
                tratamientosFallidos
        );
    }

    public synchronized void enviarAlertaSiCorresponde(int idTratamiento) throws Exception {
        Optional<TratamientoSmartCare> tratamiento = tratamientoRepository.findById(idTratamiento);
        if (tratamiento.isEmpty()
                || !"ACTIVO".equals(tratamiento.get().getEstado())
                || tratamiento.get().isAlertaEnviada()) {
            return;
        }

        procesarTratamiento(tratamiento.get());
    }

    private EstadoEnvio procesarTratamiento(TratamientoSmartCare tratamiento) throws Exception {
        LocalDate fechaAgotamiento = tratamiento.getFechaAgotamiento();
        if (fechaAgotamiento == null) {
            throw new IllegalStateException(
                    "El tratamiento " + tratamiento.getIdTratamiento() + " no tiene fecha de agotamiento.");
        }

        long diasRestantes = ChronoUnit.DAYS.between(LocalDate.now(), fechaAgotamiento);
        if (diasRestantes > DIAS_UMBRAL_ALERTA) {
            return EstadoEnvio.FUERA_DEL_UMBRAL;
        }

        Optional<String> correo = smartCareService.obtenerCorreoPacienteParaAlerta(
                tratamiento.getIdTratamiento());
        if (correo.isEmpty()) {
            LOGGER.warn("No se envió alerta SmartCare para el tratamiento {}: no tiene correo válido.",
                    tratamiento.getIdTratamiento());
            return EstadoEnvio.SIN_CORREO;
        }

        if (correoRemitente == null || correoRemitente.isBlank()) {
            throw new IllegalStateException(
                    "Configura MAIL_FROM o MAIL_USERNAME antes de enviar alertas SmartCare.");
        }

        try {
            mailSender.send(crearMensaje(correo.get(), tratamiento, diasRestantes));
        } catch (MailException exception) {
            LOGGER.error("Falló el envío de alerta SmartCare para el tratamiento {}. Error: {}",
                    tratamiento.getIdTratamiento(), exception.getClass().getSimpleName());
            return EstadoEnvio.FALLIDO;
        }

        smartCareService.registrarEnvioAlertaExitoso(tratamiento.getIdTratamiento());
        return EstadoEnvio.ENVIADO;
    }

    private enum EstadoEnvio {
        FUERA_DEL_UMBRAL,
        ENVIADO,
        SIN_CORREO,
        FALLIDO
    }

    private SimpleMailMessage crearMensaje(
            String destinatario,
            TratamientoSmartCare tratamiento,
            long diasRestantes
    ) {
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(correoRemitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject("Aviso sobre tu tratamiento SmartCare");

        String estadoCobertura = diasRestantes <= 0
                ? "La fecha estimada de agotamiento es hoy o ya pasó."
                : "La cobertura estimada es de " + diasRestantes + " días.";
        mensaje.setText("""
                Hola,

                Te recordamos que tu tratamiento de %s requiere atención.
                %s
                Fecha estimada de agotamiento: %s.

                Revisa tu disponibilidad y consulta a tu profesional de salud antes de modificar la dosis.

                Botica Estrella - SmartCare
                """.formatted(
                tratamiento.getNombreMedicamento(),
                estadoCobertura,
                tratamiento.getFechaAgotamiento()
        ));
        return mensaje;
    }
}
