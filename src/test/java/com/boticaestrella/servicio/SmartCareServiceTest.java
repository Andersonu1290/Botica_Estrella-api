package com.boticaestrella.servicio;

import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.modelo.TomaTratamiento;
import com.boticaestrella.evento.TratamientoPautaActualizadaEvent;
import com.boticaestrella.repository.TomaTratamientoRepository;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmartCareServiceTest {

    @Mock
    private TratamientoSmartCareRepository smartCareRepository;

    @Mock
    private TomaTratamientoRepository tomaTratamientoRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private SmartCareService smartCareService;

    @BeforeEach
    void setUp() {
        smartCareService = new SmartCareService(
                smartCareRepository, tomaTratamientoRepository, eventPublisher);
    }

    @Test
    void actualizarTratamiento_reiniciaAlertaCuandoCoberturaSuperaTresDias() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(8);
        tratamiento.setAlertaEnviada(true);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TratamientoSmartCare actualizado =
                smartCareService.actualizarTratamiento(4, nuevaPauta(), 12);

        assertEquals(4, actualizado.getDiasRestantes());
        assertFalse(actualizado.isAlertaEnviada());
        verify(smartCareRepository).save(tratamiento);
        verify(eventPublisher).publishEvent(new TratamientoPautaActualizadaEvent(4));
    }

    @Test
    void actualizarTratamiento_conservaAlertaMientrasCoberturaNoSupereTresDias() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        tratamiento.setAlertaEnviada(true);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TratamientoSmartCare actualizado =
                smartCareService.actualizarTratamiento(4, nuevaPauta(), 12);

        assertEquals(3, actualizado.getDiasRestantes());
        assertTrue(actualizado.isAlertaEnviada());
        verify(smartCareRepository).save(tratamiento);
        verify(eventPublisher).publishEvent(new TratamientoPautaActualizadaEvent(4));
    }

    @Test
    void actualizarTratamiento_rearmaAlertaAlEntrarEnUmbralDeTresDias() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        tratamiento.setFechaAgotamiento(LocalDate.now().plusDays(5));
        tratamiento.setDiasRestantes(5);
        tratamiento.setAlertaEnviada(true);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TratamientoSmartCare actualizado =
                smartCareService.actualizarTratamiento(4, nuevaPauta(), 12);

        assertEquals(3, actualizado.getDiasRestantes());
        assertFalse(actualizado.isAlertaEnviada());
        verify(smartCareRepository).save(tratamiento);
        verify(eventPublisher).publishEvent(new TratamientoPautaActualizadaEvent(4));
    }

    @Test
    void registrarEnvioAlertaExitoso_marcaSoloTratamientosActivos() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        smartCareService.registrarEnvioAlertaExitoso(4);

        assertTrue(tratamiento.isAlertaEnviada());
        verify(smartCareRepository).save(tratamiento);
    }

    @Test
    void registrarEnvioAlertaExitoso_rechazaTratamientosFinalizados() {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        tratamiento.setEstado("FINALIZADO");
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));

        assertThrows(Exception.class, () -> smartCareService.registrarEnvioAlertaExitoso(4));

        assertFalse(tratamiento.isAlertaEnviada());
        verify(smartCareRepository, never()).save(any());
    }

    @Test
    void reponerTratamientoDesdeCompra_actualizaElMasUrgenteYAmpliaElCronograma() {
        TratamientoSmartCare urgente = tratamientoParaRecompra(4, LocalDate.now().plusDays(1), 29, 14);
        urgente.setAlertaEnviada(true);
        TratamientoSmartCare menosUrgente = tratamientoParaRecompra(5, LocalDate.now().plusDays(5), 20, 10);
        TomaTratamiento ultimaPendiente = new TomaTratamiento();
        ultimaPendiente.setIdTratamiento(4);
        ultimaPendiente.setEstado("PENDIENTE");
        ultimaPendiente.setFechaHoraProgramada(LocalDateTime.now().plusHours(12));
        when(smartCareRepository.findActivosByUsuarioAndProducto(12, 9))
                .thenReturn(List.of(menosUrgente, urgente));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of(ultimaPendiente));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        smartCareService.reponerTratamientoDesdeCompra(12, 9, 11);

        assertEquals(40, urgente.getCantidadInicial());
        assertEquals(25, urgente.getStockActual());
        assertEquals(6, urgente.getDiasRestantes());
        assertFalse(urgente.isAlertaEnviada());
        assertEquals(20, menosUrgente.getCantidadInicial());
        assertEquals(10, menosUrgente.getStockActual());
        verify(tomaTratamientoRepository).saveAll(argThat(tomas ->
                java.util.stream.StreamSupport.stream(tomas.spliterator(), false).count() == 6));
        verify(smartCareRepository).save(urgente);
    }

    @Test
    void reponerTratamientoDesdeCompra_noReiniciaAlertaSiLaCoberturaSigueEnTresDiasOMenos() {
        TratamientoSmartCare tratamiento = tratamientoParaRecompra(4, LocalDate.now().plusDays(1), 6, 6);
        tratamiento.setAlertaEnviada(true);
        when(smartCareRepository.findActivosByUsuarioAndProducto(12, 9))
                .thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        smartCareService.reponerTratamientoDesdeCompra(12, 9, 2);

        assertEquals(8, tratamiento.getCantidadInicial());
        assertEquals(8, tratamiento.getStockActual());
        assertEquals(2, tratamiento.getDiasRestantes());
        assertTrue(tratamiento.isAlertaEnviada());
        verify(smartCareRepository).save(tratamiento);
    }

    private TratamientoSmartCare tratamientoExistente(int stockActual) {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdUsuario(12);
        tratamiento.setStockActual(stockActual);
        return tratamiento;
    }

    private TratamientoSmartCare tratamientoParaRecompra(
            int id,
            LocalDate fechaAgotamiento,
            int cantidadInicial,
            int stockActual
    ) {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdTratamiento(id);
        tratamiento.setIdUsuario(12);
        tratamiento.setIdProducto(9);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setFechaAgotamiento(fechaAgotamiento);
        tratamiento.setCantidadInicial(cantidadInicial);
        tratamiento.setStockActual(stockActual);
        tratamiento.setCantidadPorToma(2);
        tratamiento.setFrecuenciaHoras(12);
        return tratamiento;
    }

    private TratamientoSmartCare nuevaPauta() {
        TratamientoSmartCare pauta = new TratamientoSmartCare();
        pauta.setFrecuenciaHoras(24);
        pauta.setCantidadPorToma(2);
        return pauta;
    }
}
