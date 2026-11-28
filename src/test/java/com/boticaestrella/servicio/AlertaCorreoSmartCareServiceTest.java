package com.boticaestrella.servicio;

import com.boticaestrella.dto.ResultadoAlertasSmartCareDTO;
import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlertaCorreoSmartCareServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private TratamientoSmartCareRepository tratamientoRepository;

    @Mock
    private SmartCareService smartCareService;

    private AlertaCorreoSmartCareService alertaService;

    @BeforeEach
    void setUp() {
        alertaService = new AlertaCorreoSmartCareService(
                mailSender, tratamientoRepository, smartCareService, "avisos@botica.example");
    }

    @Test
    void enviarAlertasPendientes_enviaSoloTratamientosDentroDelUmbral() throws Exception {
        TratamientoSmartCare elegible = tratamiento(1, 3);
        TratamientoSmartCare fueraDelUmbral = tratamiento(2, 4);
        when(tratamientoRepository.findByEstadoAndAlertaEnviadaFalse("ACTIVO"))
                .thenReturn(List.of(elegible, fueraDelUmbral));
        when(smartCareService.obtenerCorreoPacienteParaAlerta(1))
                .thenReturn(Optional.of("paciente@example.com"));

        ResultadoAlertasSmartCareDTO resultado = alertaService.enviarAlertasPendientes();

        assertEquals(2, resultado.tratamientosRevisados());
        assertEquals(1, resultado.tratamientosElegibles());
        assertEquals(1, resultado.alertasEnviadas());
        assertEquals(0, resultado.sinCorreo());
        assertTrue(resultado.tratamientosFallidos().isEmpty());

        ArgumentCaptor<SimpleMailMessage> mensaje = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mensaje.capture());
        assertEquals("paciente@example.com", mensaje.getValue().getTo()[0]);
        verify(smartCareService).registrarEnvioAlertaExitoso(1);
        verify(smartCareService, never()).obtenerCorreoPacienteParaAlerta(2);
    }

    @Test
    void enviarAlertasPendientes_noMarcaComoEnviadaCuandoFallaSmtp() throws Exception {
        TratamientoSmartCare tratamiento = tratamiento(3, 2);
        when(tratamientoRepository.findByEstadoAndAlertaEnviadaFalse("ACTIVO"))
                .thenReturn(List.of(tratamiento));
        when(smartCareService.obtenerCorreoPacienteParaAlerta(3))
                .thenReturn(Optional.of("paciente@example.com"));
        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        ResultadoAlertasSmartCareDTO resultado = alertaService.enviarAlertasPendientes();

        assertEquals(List.of(3), resultado.tratamientosFallidos());
        verify(smartCareService, never()).registrarEnvioAlertaExitoso(3);
    }

    @Test
    void enviarAlertasPendientes_registraTratamientoElegibleSinCorreo() throws Exception {
        TratamientoSmartCare tratamiento = tratamiento(4, 2);
        when(tratamientoRepository.findByEstadoAndAlertaEnviadaFalse("ACTIVO"))
                .thenReturn(List.of(tratamiento));
        when(smartCareService.obtenerCorreoPacienteParaAlerta(4)).thenReturn(Optional.empty());

        ResultadoAlertasSmartCareDTO resultado = alertaService.enviarAlertasPendientes();

        assertEquals(1, resultado.sinCorreo());
        assertEquals(0, resultado.alertasEnviadas());
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(smartCareService, never()).registrarEnvioAlertaExitoso(4);
    }

    @Test
    void enviarAlertaSiCorresponde_enviaTratamientoElegibleTrasEdicion() throws Exception {
        TratamientoSmartCare tratamiento = tratamiento(5, 2);
        when(tratamientoRepository.findById(5)).thenReturn(Optional.of(tratamiento));
        when(smartCareService.obtenerCorreoPacienteParaAlerta(5))
                .thenReturn(Optional.of("paciente@example.com"));

        alertaService.enviarAlertaSiCorresponde(5);

        verify(mailSender).send(any(SimpleMailMessage.class));
        verify(smartCareService).registrarEnvioAlertaExitoso(5);
    }

    @Test
    void revisionesConcurrentes_envianUnaSolaAlertaPorTratamiento() throws Exception {
        TratamientoSmartCare tratamiento = tratamiento(6, 2);
        when(tratamientoRepository.findById(6)).thenReturn(Optional.of(tratamiento));
        when(smartCareService.obtenerCorreoPacienteParaAlerta(6))
                .thenReturn(Optional.of("paciente@example.com"));
        doAnswer(invocation -> {
            tratamiento.setAlertaEnviada(true);
            return null;
        }).when(smartCareService).registrarEnvioAlertaExitoso(6);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inicio = new CountDownLatch(1);
        try {
            Future<?> revisionEdicion = executor.submit(() -> {
                inicio.await();
                alertaService.enviarAlertaSiCorresponde(6);
                return null;
            });
            Future<?> revisionPeriodica = executor.submit(() -> {
                inicio.await();
                alertaService.enviarAlertaSiCorresponde(6);
                return null;
            });

            inicio.countDown();
            revisionEdicion.get();
            revisionPeriodica.get();
        } finally {
            executor.shutdownNow();
        }

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
        verify(smartCareService, times(1)).registrarEnvioAlertaExitoso(6);
    }

    private TratamientoSmartCare tratamiento(int id, int diasRestantes) {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdTratamiento(id);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setNombreMedicamento("Medicamento");
        tratamiento.setFechaAgotamiento(LocalDate.now().plusDays(diasRestantes));
        return tratamiento;
    }
}
