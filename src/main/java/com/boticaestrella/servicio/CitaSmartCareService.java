package com.boticaestrella.servicio;

import com.boticaestrella.dto.CitaSmartCareRequestDTO;
import com.boticaestrella.modelo.CitaSmartCare;
import com.boticaestrella.modelo.Usuario;
import com.boticaestrella.repository.CitaSmartCareRepository;
import com.boticaestrella.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
public class CitaSmartCareService {

    private static final Set<String> ESTADOS_VALIDOS = Set.of("PROGRAMADA", "REALIZADA", "CANCELADA");

    private final CitaSmartCareRepository citaRepository;
    private final UsuarioRepository usuarioRepository;

    public CitaSmartCareService(
            CitaSmartCareRepository citaRepository,
            UsuarioRepository usuarioRepository
    ) {
        this.citaRepository = citaRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public List<CitaSmartCare> listarCitas(String email) {
        int idUsuario = obtenerIdUsuario(email);
        return citaRepository.findByIdUsuarioOrderByFechaHoraAsc(idUsuario);
    }

    @Transactional
    public CitaSmartCare crearCita(String email, CitaSmartCareRequestDTO datos) {
        int idUsuario = obtenerIdUsuario(email);
        validarDatos(datos);

        CitaSmartCare cita = new CitaSmartCare();
        cita.setIdUsuario(idUsuario);
        aplicarDatos(cita, datos);
        cita.setEstado("PROGRAMADA");
        return citaRepository.save(cita);
    }

    @Transactional
    public CitaSmartCare actualizarCita(String email, int idCita, CitaSmartCareRequestDTO datos) {
        int idUsuario = obtenerIdUsuario(email);
        validarDatos(datos);
        CitaSmartCare cita = obtenerCitaPropia(idCita, idUsuario);
        aplicarDatos(cita, datos);
        return citaRepository.save(cita);
    }

    @Transactional
    public CitaSmartCare actualizarEstado(String email, int idCita, String estado) {
        int idUsuario = obtenerIdUsuario(email);
        if (estado == null || !ESTADOS_VALIDOS.contains(estado.trim().toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("El estado debe ser PROGRAMADA, REALIZADA o CANCELADA.");
        }

        CitaSmartCare cita = obtenerCitaPropia(idCita, idUsuario);
        cita.setEstado(estado.trim().toUpperCase(Locale.ROOT));
        return citaRepository.save(cita);
    }

    private int obtenerIdUsuario(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("No se pudo identificar al usuario autenticado.");
        }
        Usuario usuario = usuarioRepository.findByEmail(email)
                .or(() -> usuarioRepository.findByUsername(email))
                .orElseThrow(() -> new NoSuchElementException("No se encontró el usuario autenticado."));
        return usuario.getId();
    }

    private CitaSmartCare obtenerCitaPropia(int idCita, int idUsuario) {
        return citaRepository.findByIdCitaAndIdUsuario(idCita, idUsuario)
                .orElseThrow(() -> new NoSuchElementException("No se encontró la cita solicitada."));
    }

    private void validarDatos(CitaSmartCareRequestDTO datos) {
        if (datos == null) {
            throw new IllegalArgumentException("Los datos de la cita son obligatorios.");
        }
        if (datos.titulo() == null || datos.titulo().isBlank()) {
            throw new IllegalArgumentException("El título de la cita es obligatorio.");
        }
        if (datos.titulo().trim().length() > 120) {
            throw new IllegalArgumentException("El título no puede superar los 120 caracteres.");
        }
        if (datos.fechaHora() == null) {
            throw new IllegalArgumentException("La fecha y hora de la cita son obligatorias.");
        }
        validarLongitud(datos.profesional(), 120, "El profesional");
        validarLongitud(datos.especialidad(), 100, "La especialidad");
        validarLongitud(datos.ubicacion(), 255, "La ubicación");
    }

    private void validarLongitud(String valor, int maximo, String campo) {
        if (valor != null && valor.length() > maximo) {
            throw new IllegalArgumentException(campo + " no puede superar los " + maximo + " caracteres.");
        }
    }

    private void aplicarDatos(CitaSmartCare cita, CitaSmartCareRequestDTO datos) {
        cita.setTitulo(datos.titulo().trim());
        cita.setProfesional(limpiarOpcional(datos.profesional()));
        cita.setEspecialidad(limpiarOpcional(datos.especialidad()));
        cita.setFechaHora(datos.fechaHora());
        cita.setUbicacion(limpiarOpcional(datos.ubicacion()));
        cita.setNotas(limpiarOpcional(datos.notas()));
    }

    private String limpiarOpcional(String valor) {
        if (valor == null) return null;
        String limpio = valor.trim();
        return limpio.isEmpty() ? null : limpio;
    }
}
