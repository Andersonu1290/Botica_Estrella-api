package com.boticaestrella.servicio;

import com.boticaestrella.dto.CitaSmartCareRequestDTO;
import com.boticaestrella.modelo.CitaSmartCare;
import com.boticaestrella.modelo.Usuario;
import com.boticaestrella.repository.CitaSmartCareRepository;
import com.boticaestrella.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CitaSmartCareServiceTest {

    @Mock
    private CitaSmartCareRepository citaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    private CitaSmartCareService citaService;
    private Usuario usuario;

    @BeforeEach
    void setUp() {
        citaService = new CitaSmartCareService(citaRepository, usuarioRepository);
        usuario = new Usuario(42, "paciente", "Paciente", "Demo", "12345678",
                "paciente@example.com", "987654321", "hash", "CLIENTE");
        when(usuarioRepository.findByEmail("paciente@example.com")).thenReturn(Optional.of(usuario));
    }

    @Test
    void listarCitas_filtraPorUsuarioAutenticadoYOrdenaPorFecha() {
        List<CitaSmartCare> citas = List.of(new CitaSmartCare());
        when(citaRepository.findByIdUsuarioOrderByFechaHoraAsc(42)).thenReturn(citas);

        List<CitaSmartCare> resultado = citaService.listarCitas("paciente@example.com");

        assertEquals(citas, resultado);
        verify(citaRepository).findByIdUsuarioOrderByFechaHoraAsc(42);
    }

    @Test
    void crearCita_asignaUsuarioYEstadoInicialYNormalizaCamposOpcionales() {
        CitaSmartCareRequestDTO datos = datosValidos();
        when(citaRepository.save(any(CitaSmartCare.class))).thenAnswer(invocacion -> invocacion.getArgument(0));

        CitaSmartCare resultado = citaService.crearCita("paciente@example.com", datos);

        assertEquals(42, resultado.getIdUsuario());
        assertEquals("Control médico", resultado.getTitulo());
        assertEquals("Dra. López", resultado.getProfesional());
        assertEquals("PROGRAMADA", resultado.getEstado());
        assertNull(resultado.getUbicacion());
        verify(citaRepository).save(any(CitaSmartCare.class));
    }

    @Test
    void actualizarCita_noPermiteModificarCitasDeOtroUsuario() {
        when(citaRepository.findByIdCitaAndIdUsuario(7, 42)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class,
                () -> citaService.actualizarCita("paciente@example.com", 7, datosValidos()));

        verify(citaRepository, never()).save(any(CitaSmartCare.class));
    }

    @Test
    void actualizarEstado_rechazaEstadosFueraDelFlujoPersonal() {
        assertThrows(IllegalArgumentException.class,
                () -> citaService.actualizarEstado("paciente@example.com", 7, "APROBADA"));

        verify(citaRepository, never()).findByIdCitaAndIdUsuario(7, 42);
    }

    @Test
    void crearCita_requiereTituloYFecha() {
        CitaSmartCareRequestDTO sinTitulo = new CitaSmartCareRequestDTO(
                " ", null, null, LocalDateTime.of(2026, 12, 1, 10, 0), null, null
        );
        CitaSmartCareRequestDTO sinFecha = new CitaSmartCareRequestDTO(
                "Control", null, null, null, null, null
        );

        assertThrows(IllegalArgumentException.class,
                () -> citaService.crearCita("paciente@example.com", sinTitulo));
        assertThrows(IllegalArgumentException.class,
                () -> citaService.crearCita("paciente@example.com", sinFecha));
        verify(citaRepository, never()).save(any(CitaSmartCare.class));
    }

    private CitaSmartCareRequestDTO datosValidos() {
        return new CitaSmartCareRequestDTO(
                " Control médico ",
                " Dra. López ",
                "Medicina general",
                LocalDateTime.of(2026, 12, 1, 10, 0),
                " ",
                " Llevar análisis "
        );
    }
}
