package com.boticaestrella.servicio;

import com.boticaestrella.modelo.TratamientoSmartCare;
import com.boticaestrella.modelo.TomaTratamiento;
import com.boticaestrella.modelo.Producto;
import com.boticaestrella.evento.TratamientoPautaActualizadaEvent;
import com.boticaestrella.evento.TratamientoRegistradoEvent;
import com.boticaestrella.repository.DetalleVentaClienteRepository;
import com.boticaestrella.repository.ProductoRepository;
import com.boticaestrella.repository.TomaTratamientoRepository;
import com.boticaestrella.repository.TratamientoSmartCareRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmartCareServiceTest {

    private static final ZoneId ZONA_HORARIA_NEGOCIO = ZoneId.of("America/Lima");

    @Mock
    private TratamientoSmartCareRepository smartCareRepository;

    @Mock
    private TomaTratamientoRepository tomaTratamientoRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private DetalleVentaClienteRepository detalleVentaRepository;

    @Mock
    private ProductoRepository productoRepository;

    private SmartCareService smartCareService;

    @BeforeEach
    void setUp() {
        smartCareService = new SmartCareService(
                smartCareRepository,
                tomaTratamientoRepository,
                eventPublisher,
                detalleVentaRepository,
                productoRepository,
                Clock.system(ZONA_HORARIA_NEGOCIO));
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
        tratamiento.setCantidadPorToma(2);
        tratamiento.setFrecuenciaHoras(12);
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
    void actualizarTratamiento_rearmaAlertaAlCruzarUmbralUsandoStockAunqueLaFechaEsteDesfasada() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(14);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setFechaAgotamiento(LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(1));
        tratamiento.setAlertaEnviada(true);
        TratamientoSmartCare pauta = nuevaPauta();
        pauta.setCantidadPorToma(1);
        pauta.setFrecuenciaHoras(4);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        TratamientoSmartCare actualizado =
                smartCareService.actualizarTratamiento(4, pauta, 12);

        assertEquals(2, actualizado.getDiasRestantes());
        assertFalse(actualizado.isAlertaEnviada());
        verify(eventPublisher).publishEvent(new TratamientoPautaActualizadaEvent(4));
    }

    @Test
    void actualizarTratamiento_rearmaAlertaAlEntrarEnUmbralDeTresDias() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        tratamiento.setFechaAgotamiento(LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(5));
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
    void eliminarTratamiento_archivaSinBorrarLasTomasConfirmadas() throws Exception {
        TratamientoSmartCare tratamiento = tratamientoExistente(5);
        tratamiento.setIdTratamiento(4);
        tratamiento.setEstado("ACTIVO");
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));

        smartCareService.eliminarTratamiento(4, 12);

        assertEquals("ARCHIVADO", tratamiento.getEstado());
        verify(smartCareRepository).save(tratamiento);
        verify(smartCareRepository, never()).delete(any(TratamientoSmartCare.class));
        verify(tomaTratamientoRepository, never()).delete(any(TomaTratamiento.class));
    }

    @Test
    void listarHistorialPaciente_ocultaTratamientosArchivados() {
        TratamientoSmartCare activo = tratamientoExistente(8);
        activo.setIdTratamiento(4);
        activo.setEstado("ACTIVO");
        TratamientoSmartCare archivado = tratamientoExistente(5);
        archivado.setIdTratamiento(5);
        archivado.setEstado("ARCHIVADO");
        when(smartCareRepository.findByIdUsuario(12)).thenReturn(List.of(activo, archivado));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        List<TratamientoSmartCare> historial = smartCareService.listarHistorialPaciente(12);

        assertEquals(List.of(activo), historial);
    }

    @Test
    void registrarTratamiento_rechazaPautasSinTomaCompleta() {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setCantidadInicial(1);
        tratamiento.setCantidadPorToma(2);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setFechaInicio(LocalDate.now(ZONA_HORARIA_NEGOCIO));
        tratamiento.setHoraPrimeraDosis("08:00");

        assertThrows(IllegalArgumentException.class,
                () -> smartCareService.registrarTratamiento(tratamiento));

        verify(smartCareRepository, never()).save(any());
    }

    @Test
    void registrarTratamiento_programaRevisionInmediataDeAlertaTrasCommit() throws Exception {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdTratamiento(42);
        tratamiento.setIdUsuario(12);
        tratamiento.setNombreMedicamento("Paracetamol");
        tratamiento.setDosis("500 mg");
        tratamiento.setUnidadMedida("tableta");
        tratamiento.setCantidadPorToma(1);
        tratamiento.setCantidadInicial(9);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setFechaInicio(LocalDate.now(ZONA_HORARIA_NEGOCIO));
        tratamiento.setHoraPrimeraDosis("08:00");
        tratamiento.setValidadoPorUsuario(true);
        when(smartCareRepository.save(tratamiento)).thenReturn(tratamiento);

        smartCareService.registrarTratamiento(tratamiento);

        verify(eventPublisher).publishEvent(new TratamientoRegistradoEvent(42));
    }

    @Test
    void actualizarTratamiento_rechazaFrecuenciaInvalidaAntesDeGuardar() {
        TratamientoSmartCare pauta = nuevaPauta();
        pauta.setFrecuenciaHoras(0);

        assertThrows(IllegalArgumentException.class,
                () -> smartCareService.actualizarTratamiento(4, pauta, 12));

        verify(smartCareRepository, never()).save(any());
    }

    @Test
    void listarHistorialPaciente_incluyeLaProximaTomaPersistida() {
        TratamientoSmartCare tratamiento = tratamientoExistente(6);
        tratamiento.setIdTratamiento(4);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setFechaAgotamiento(LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(3));
        LocalDateTime proximaToma = LocalDateTime.now(ZONA_HORARIA_NEGOCIO).plusHours(8);
        TomaTratamiento tomaPendiente = new TomaTratamiento();
        tomaPendiente.setEstado("PENDIENTE");
        tomaPendiente.setFechaHoraProgramada(proximaToma);
        when(smartCareRepository.findByIdUsuario(12)).thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of(tomaPendiente));

        List<TratamientoSmartCare> historial = smartCareService.listarHistorialPaciente(12);

        assertEquals(proximaToma, historial.get(0).getProximaToma());
    }

    @Test
    void listarHistorialPaciente_calculaCoberturaDelStockActualAunqueLaFechaEstimadaYaPaso() {
        TratamientoSmartCare tratamiento = tratamientoExistente(5);
        tratamiento.setIdTratamiento(4);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(4);
        tratamiento.setFechaAgotamiento(LocalDate.now(ZONA_HORARIA_NEGOCIO).minusDays(7));
        when(smartCareRepository.findByIdUsuario(12)).thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        TratamientoSmartCare listado = smartCareService.listarHistorialPaciente(12).get(0);

        assertEquals(5, listado.getStockActual());
        assertEquals(0, listado.getDiasRestantes());
        assertTrue(listado.isAlertaCritica());
    }

    @Test
    void listarHistorialPaciente_noMarcaCriticoCuandoCoberturaExactaSuperaTresDias() {
        TratamientoSmartCare tratamiento = tratamientoExistente(11);
        tratamiento.setIdTratamiento(4);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(8);
        when(smartCareRepository.findByIdUsuario(12)).thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        TratamientoSmartCare listado = smartCareService.listarHistorialPaciente(12).get(0);

        assertEquals(11.0 / 3.0, listado.getDiasCobertura(), 0.0001);
        assertEquals(3, listado.getDiasRestantes());
        assertFalse(listado.isAlertaCritica());
    }

    @Test
    void calcularStockLibre_convierteEnvasesAUnidadDeConsumoYReservaElStockRestante() {
        Producto producto = productoConPresentacion(5, 120, "ml", "frasco");
        TratamientoSmartCare tratamiento = tratamientoExistente(140);
        tratamiento.setIdTratamiento(4);
        tratamiento.setIdProducto(5);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setCantidadPorToma(12);
        tratamiento.setUnidadMedida("ml");
        when(productoRepository.findById(5)).thenReturn(Optional.of(producto));
        when(detalleVentaRepository.sumCantidadByUsuarioAndProducto(12, 5)).thenReturn(2L);
        when(smartCareRepository.findByIdUsuarioAndIdProducto(12, 5)).thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.countByIdTratamientoAndEstado(4, "TOMADO")).thenReturn(1L);

        int stockLibre = smartCareService.calcularStockLibre(12, 5);

        assertEquals(88, stockLibre);
    }

    @Test
    void calcularStockLibre_convierteCucharadasAMililitros() {
        Producto producto = productoConPresentacion(5, 120, "ml", "frasco");
        TratamientoSmartCare tratamiento = tratamientoExistente(7);
        tratamiento.setIdTratamiento(4);
        tratamiento.setIdProducto(5);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setCantidadPorToma(1);
        tratamiento.setUnidadMedida("cucharada");
        when(productoRepository.findById(5)).thenReturn(Optional.of(producto));
        when(detalleVentaRepository.sumCantidadByUsuarioAndProducto(12, 5)).thenReturn(1L);
        when(smartCareRepository.findByIdUsuarioAndIdProducto(12, 5)).thenReturn(List.of(tratamiento));
        when(tomaTratamientoRepository.countByIdTratamientoAndEstado(4, "TOMADO")).thenReturn(1L);

        int stockLibre = smartCareService.calcularStockLibre(12, 5);

        assertEquals(0, stockLibre);
    }

    @Test
    void calcularStockLibre_conservaConsumoHistoricoDeTratamientoArchivado() {
        Producto producto = productoConPresentacion(5, 120, "ml", "frasco");
        TratamientoSmartCare tratamientoArchivado = tratamientoExistente(250);
        tratamientoArchivado.setIdTratamiento(4);
        tratamientoArchivado.setIdProducto(5);
        tratamientoArchivado.setEstado("ARCHIVADO");
        tratamientoArchivado.setCantidadPorToma(10);
        tratamientoArchivado.setUnidadMedida("ml");
        when(productoRepository.findById(5)).thenReturn(Optional.of(producto));
        when(detalleVentaRepository.sumCantidadByUsuarioAndProducto(12, 5)).thenReturn(3L);
        when(smartCareRepository.findByIdUsuarioAndIdProducto(12, 5))
                .thenReturn(List.of(tratamientoArchivado));
        when(tomaTratamientoRepository.countByIdTratamientoAndEstado(4, "TOMADO")).thenReturn(3L);

        int stockLibre = smartCareService.calcularStockLibre(12, 5);

        assertEquals(330, stockLibre);
    }

    @Test
    void obtenerNotificacionesPaciente_presentaMensajesClarosParaCadaTipo() {
        TratamientoSmartCare agotado = tratamientoNotificable(1, "Paracetamol", 0);
        TratamientoSmartCare stockBajo = tratamientoNotificable(2, "Ibuprofeno", 11);
        stockBajo.setFrecuenciaHoras(4);
        TratamientoSmartCare dosisAtrasada = tratamientoNotificable(3, "Loratadina", 20);
        TratamientoSmartCare dosisProxima = tratamientoNotificable(4, "Vitamina D", 20);

        TomaTratamiento tomaAtrasada = tomaPendiente(LocalDateTime.now(ZONA_HORARIA_NEGOCIO).minusDays(7));
        TomaTratamiento tomaProxima = tomaPendiente(LocalDateTime.now(ZONA_HORARIA_NEGOCIO).plusMinutes(60));
        when(smartCareRepository.findByIdUsuario(12))
                .thenReturn(List.of(agotado, stockBajo, dosisAtrasada, dosisProxima));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(1)).thenReturn(List.of());
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(2)).thenReturn(List.of());
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(3))
                .thenReturn(List.of(tomaAtrasada));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of(tomaProxima));

        List<Map<String, Object>> notificaciones = smartCareService.obtenerNotificacionesPaciente(12);

        assertEquals(4, notificaciones.size());
        assertTrue(mensajeDeTipo(notificaciones, "AGOTADO").contains("ya no tiene stock asignado"));
        assertTrue(mensajeDeTipo(notificaciones, "ALERTA_STOCK").contains("11 tabletas de Ibuprofeno"));
        assertTrue(mensajeDeTipo(notificaciones, "ALERTA_STOCK").contains("cobertura estimada de 1 día"));
        assertTrue(mensajeDeTipo(notificaciones, "DOSIS_ATRASADA").contains("7 días"));
        assertTrue(mensajeDeTipo(notificaciones, "DOSIS_ATRASADA").contains("no dupliques dosis"));
        assertTrue(mensajeDeTipo(notificaciones, "DOSIS_PROXIMA").contains("Ten a mano"));
    }

    @Test
    void registrarToma_calculaProximaDosisDesdeLaHoraRealAunqueLaProgramadaEsteAtrasada() throws Exception {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdUsuario(12);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setStockActual(10);

        TomaTratamiento tomaAtrasada = tomaPendiente(LocalDateTime.now(ZONA_HORARIA_NEGOCIO).minusDays(7));
        TomaTratamiento siguienteToma = tomaPendiente(LocalDateTime.now(ZONA_HORARIA_NEGOCIO).minusDays(7).plusHours(8));
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of(tomaAtrasada, siguienteToma));
        when(tomaTratamientoRepository.countByIdTratamiento(4)).thenReturn(2L);
        when(tomaTratamientoRepository.countByIdTratamientoAndEstado(4, "TOMADO")).thenReturn(1L);
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        LocalDateTime antesDeRegistrar = LocalDateTime.now(ZONA_HORARIA_NEGOCIO);

        smartCareService.registrarToma(4, 12);

        LocalDateTime despuesDeRegistrar = LocalDateTime.now(ZONA_HORARIA_NEGOCIO);
        assertEquals("TOMADO", tomaAtrasada.getEstado());
        assertNotNull(tomaAtrasada.getFechaHoraReal());
        assertFalse(siguienteToma.getFechaHoraProgramada().isBefore(antesDeRegistrar.plusHours(8)));
        assertFalse(siguienteToma.getFechaHoraProgramada().isAfter(despuesDeRegistrar.plusHours(8)));
    }

    @Test
    void registrarToma_convierteElInstanteUtcALaHoraLocalDeLima() throws Exception {
        Clock relojFijo = Clock.fixed(
                Instant.parse("2000-01-02T03:12:00Z"),
                ZONA_HORARIA_NEGOCIO);
        SmartCareService servicioConRelojFijo = new SmartCareService(
                smartCareRepository,
                tomaTratamientoRepository,
                eventPublisher,
                detalleVentaRepository,
                productoRepository,
                relojFijo);
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdUsuario(12);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setStockActual(10);

        TomaTratamiento tomaRegistrada = tomaPendiente(LocalDateTime.of(1999, 12, 31, 8, 0));
        TomaTratamiento siguienteToma = tomaPendiente(LocalDateTime.of(1999, 12, 31, 16, 0));
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of(tomaRegistrada, siguienteToma));
        when(tomaTratamientoRepository.countByIdTratamiento(4)).thenReturn(2L);
        when(tomaTratamientoRepository.countByIdTratamientoAndEstado(4, "TOMADO")).thenReturn(1L);
        when(smartCareRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        servicioConRelojFijo.registrarToma(4, 12);

        LocalDateTime horaLocalPeru = LocalDateTime.of(2000, 1, 1, 22, 12);
        assertEquals(horaLocalPeru, tomaRegistrada.getFechaHoraReal());
        assertEquals(horaLocalPeru.plusHours(8), siguienteToma.getFechaHoraProgramada());
    }

    @Test
    void registrarToma_sinPendientesNoDescuentaStock() throws Exception {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdUsuario(12);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setStockActual(10);
        when(smartCareRepository.findById(4)).thenReturn(Optional.of(tratamiento));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        assertThrows(Exception.class, () -> smartCareService.registrarToma(4, 12));

        assertEquals(10, tratamiento.getStockActual());
        verify(smartCareRepository, never()).save(any());
    }

    @Test
    void reponerTratamientoDesdeCompra_actualizaElMasUrgenteYAmpliaElCronograma() {
        TratamientoSmartCare urgente = tratamientoParaRecompra(4, LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(1), 29, 14);
        urgente.setAlertaEnviada(true);
        TratamientoSmartCare menosUrgente = tratamientoParaRecompra(5, LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(5), 20, 10);
        TomaTratamiento ultimaPendiente = new TomaTratamiento();
        ultimaPendiente.setIdTratamiento(4);
        ultimaPendiente.setEstado("PENDIENTE");
        ultimaPendiente.setFechaHoraProgramada(LocalDateTime.now(ZONA_HORARIA_NEGOCIO).plusHours(12));
        when(smartCareRepository.findActivosByUsuarioAndProducto(12, 9))
                .thenReturn(List.of(menosUrgente, urgente));
        when(productoRepository.findById(9))
                .thenReturn(Optional.of(productoConPresentacion(9, 1, "unidad", "unidad")));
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
        TratamientoSmartCare tratamiento = tratamientoParaRecompra(4, LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(1), 6, 6);
        tratamiento.setAlertaEnviada(true);
        tratamiento.setUnidadMedida("unidad");
        when(productoRepository.findById(9)).thenReturn(Optional.of(productoConPresentacion(9, 1, "unidad", "unidad")));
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

    @Test
    void reponerTratamientoDesdeCompra_convierteMililitrosAMultiplesDeCucharadas() {
        TratamientoSmartCare tratamiento = tratamientoParaRecompra(4, LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(1), 8, 8);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setUnidadMedida("cucharada");
        when(smartCareRepository.findActivosByUsuarioAndProducto(12, 9)).thenReturn(List.of(tratamiento));
        when(productoRepository.findById(9))
                .thenReturn(Optional.of(productoConPresentacion(9, 120, "ml", "frasco")));
        when(tomaTratamientoRepository.findByIdTratamientoOrderByFechaHoraProgramadaAsc(4))
                .thenReturn(List.of());

        smartCareService.reponerTratamientoDesdeCompra(12, 9, 1);

        assertEquals(16, tratamiento.getCantidadInicial());
        assertEquals(16, tratamiento.getStockActual());
        verify(tomaTratamientoRepository).saveAll(argThat(tomas ->
                java.util.stream.StreamSupport.stream(tomas.spliterator(), false).count() == 8));
    }

    @Test
    void reponerTratamientoDesdeCompra_rechazaEnvaseQueNoSePuedeConvertirEnCucharadasEnteras() {
        TratamientoSmartCare tratamiento = tratamientoParaRecompra(4, LocalDate.now(ZONA_HORARIA_NEGOCIO).plusDays(1), 8, 8);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setUnidadMedida("cucharada");
        when(smartCareRepository.findActivosByUsuarioAndProducto(12, 9)).thenReturn(List.of(tratamiento));
        when(productoRepository.findById(9))
                .thenReturn(Optional.of(productoConPresentacion(9, 125, "ml", "frasco")));

        assertThrows(IllegalArgumentException.class,
                () -> smartCareService.reponerTratamientoDesdeCompra(12, 9, 1));

        assertEquals(8, tratamiento.getCantidadInicial());
        assertEquals(8, tratamiento.getStockActual());
        verify(smartCareRepository, never()).save(any());
    }

    private Producto productoConPresentacion(int id, int contenido, String unidad, String envase) {
        Producto producto = new Producto();
        producto.setIdProducto(id);
        producto.setContenidoEnvase(contenido);
        producto.setUnidadContenido(unidad);
        producto.setTipoEnvase(envase);
        return producto;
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
        tratamiento.setUnidadMedida("unidad");
        return tratamiento;
    }

    private TratamientoSmartCare nuevaPauta() {
        TratamientoSmartCare pauta = new TratamientoSmartCare();
        pauta.setFrecuenciaHoras(24);
        pauta.setCantidadPorToma(2);
        return pauta;
    }

    private TomaTratamiento tomaPendiente(LocalDateTime fechaHoraProgramada) {
        TomaTratamiento toma = new TomaTratamiento();
        toma.setEstado("PENDIENTE");
        toma.setFechaHoraProgramada(fechaHoraProgramada);
        return toma;
    }

    private TratamientoSmartCare tratamientoNotificable(int id, String nombre, int stockActual) {
        TratamientoSmartCare tratamiento = new TratamientoSmartCare();
        tratamiento.setIdTratamiento(id);
        tratamiento.setEstado("ACTIVO");
        tratamiento.setNombreMedicamento(nombre);
        tratamiento.setCantidadPorToma(1);
        tratamiento.setUnidadMedida("tableta");
        tratamiento.setFrecuenciaHoras(8);
        tratamiento.setStockActual(stockActual);
        return tratamiento;
    }

    private String mensajeDeTipo(List<Map<String, Object>> notificaciones, String tipo) {
        return notificaciones.stream()
                .filter(notificacion -> tipo.equals(notificacion.get("tipo")))
                .map(notificacion -> (String) notificacion.get("mensaje"))
                .findFirst()
                .orElseThrow();
    }
}
