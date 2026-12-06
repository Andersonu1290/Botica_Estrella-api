package com.boticaestrella.servicio;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

    private MimeMessage crearMensaje(
            String destinatario,
            TratamientoSmartCare tratamiento,
            long diasRestantes
    ) throws MessagingException {
        MimeMessage mensaje = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(
                mensaje,
                MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                StandardCharsets.UTF_8.name()
        );

        String nombreMedicamento = HtmlUtils.htmlEscape(tratamiento.getNombreMedicamento());
        String fechaAgotamiento = tratamiento.getFechaAgotamiento()
                .format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-PE")));
        String etiquetaEstado = diasRestantes <= 0
                ? "Revisa tu disponibilidad hoy"
                : "Quedan " + diasRestantes + (diasRestantes == 1 ? " día de cobertura" : " días de cobertura");
        String detalleCobertura = diasRestantes <= 0
                ? "La fecha estimada de agotamiento es hoy o ya pasó."
                : "La cobertura estimada es de " + diasRestantes
                        + (diasRestantes == 1 ? " día." : " días.");

        helper.setFrom(correoRemitente);
        helper.setTo(destinatario);
        helper.setSubject("Aviso sobre tu tratamiento SmartCare");
        helper.setText("""
                Hola,

                Te recordamos que tu tratamiento de %s requiere atención.
                %s
                Fecha estimada de agotamiento: %s.

                Revisa tu disponibilidad y consulta a tu profesional de salud antes de modificar la dosis.

                Botica Estrella - SmartCare
                """.formatted(
                tratamiento.getNombreMedicamento(),
                detalleCobertura,
                fechaAgotamiento
        ), """
                <!doctype html>
                <html lang="es">
                <head>
                  <meta charset="UTF-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Aviso SmartCare</title>
                </head>
                <body style="margin:0;padding:0;background-color:#f1f5f9;font-family:Arial,Helvetica,sans-serif;color:#172554;">
                  <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="background-color:#f1f5f9;">
                    <tr>
                      <td align="center" style="padding:32px 14px;">
                        <table role="presentation" width="600" cellspacing="0" cellpadding="0" border="0" style="width:100%%;max-width:600px;background-color:#ffffff;border-radius:20px;overflow:hidden;">
                          <tr>
                            <td style="padding:26px 30px;background-color:#173b75;background-image:linear-gradient(120deg,#173b75,#2563a8);">
                              <table role="presentation" cellspacing="0" cellpadding="0" border="0">
                                <tr>
                                  <td valign="middle" style="padding-right:16px;">
                                    <img src="cid:boticaLogo" width="68" height="68" alt="Botica Estrella" style="display:block;width:68px;height:68px;border:0;border-radius:12px;">
                                  </td>
                                  <td valign="middle" style="color:#ffffff;">
                                    <p style="margin:0 0 5px;font-size:12px;font-weight:bold;letter-spacing:2px;color:#bfdbfe;">BOTICA ESTRELLA</p>
                                    <p style="margin:0;font-size:20px;font-weight:bold;line-height:1.3;">SmartCare</p>
                                    <p style="margin:4px 0 0;font-size:13px;color:#dbeafe;">Acompañamos el cuidado de tu salud</p>
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:34px 32px 12px;">
                              <p style="display:inline-block;margin:0 0 14px;padding:7px 12px;border-radius:20px;background-color:#fff7ed;color:#c2410c;font-size:11px;font-weight:bold;letter-spacing:0.6px;">
                                RECORDATORIO DE TRATAMIENTO
                              </p>
                              <h1 style="margin:0 0 12px;font-size:26px;line-height:1.25;color:#0f172a;">Tu tratamiento necesita atención</h1>
                              <p style="margin:0;font-size:15px;line-height:1.7;color:#475569;">Te enviamos este recordatorio para ayudarte a revisar con tiempo tu disponibilidad de medicamento.</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:18px 32px 10px;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0" style="border:1px solid #dbeafe;border-radius:14px;background-color:#f8fbff;">
                                <tr>
                                  <td style="padding:20px 22px;">
                                    <p style="margin:0 0 7px;font-size:11px;font-weight:bold;letter-spacing:1px;color:#64748b;">MEDICAMENTO</p>
                                    <p style="margin:0;font-size:21px;font-weight:bold;line-height:1.35;color:#173b75;">%s</p>
                                    <p style="margin:14px 0 0;padding:9px 12px;display:inline-block;border-radius:8px;background-color:#fff7ed;color:#9a3412;font-size:13px;font-weight:bold;">%s</p>
                                  </td>
                                </tr>
                              </table>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:18px 32px 28px;">
                              <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" border="0">
                                <tr>
                                  <td style="padding:0 0 14px;font-size:14px;line-height:1.6;color:#475569;">
                                    <strong style="color:#1e293b;">%s</strong>
                                  </td>
                                </tr>
                                <tr>
                                  <td style="padding:14px 16px;border-left:4px solid #22c55e;background-color:#f0fdf4;border-radius:4px;font-size:14px;line-height:1.6;color:#166534;">
                                    Fecha estimada de agotamiento: <strong>%s</strong>
                                  </td>
                                </tr>
                              </table>
                              <p style="margin:22px 0 0;font-size:13px;line-height:1.7;color:#64748b;">Revisa tu Botiquín Virtual y consulta a tu profesional de salud antes de modificar la dosis.</p>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:20px 28px;background-color:#f8fafc;border-top:1px solid #e2e8f0;text-align:center;">
                              <p style="margin:0;font-size:12px;font-weight:bold;color:#334155;">Botica Estrella · SmartCare</p>
                              <p style="margin:6px 0 0;font-size:11px;line-height:1.5;color:#94a3b8;">Este es un mensaje automático. No reemplaza las indicaciones de tu profesional de salud.</p>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(
                nombreMedicamento,
                HtmlUtils.htmlEscape(etiquetaEstado),
                HtmlUtils.htmlEscape(detalleCobertura),
                HtmlUtils.htmlEscape(fechaAgotamiento)
        ));
        helper.addInline("boticaLogo", new ClassPathResource("mail/logo_boticaestrella.png"), "image/png");
        return mensaje;
    }
}
