package com.boticaestrella.controlador;

import com.boticaestrella.dto.CitaSmartCareRequestDTO;
import com.boticaestrella.dto.EstadoCitaSmartCareRequestDTO;
import com.boticaestrella.modelo.CitaSmartCare;
import com.boticaestrella.servicio.CitaSmartCareService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/v1/smartcare/citas")
public class CitaSmartCareController {

    private final CitaSmartCareService citaService;

    public CitaSmartCareController(CitaSmartCareService citaService) {
        this.citaService = citaService;
    }

    @GetMapping
    public List<CitaSmartCare> listarCitas(Principal principal) {
        return citaService.listarCitas(principal.getName());
    }

    @PostMapping
    public ResponseEntity<CitaSmartCare> crearCita(
            Principal principal,
            @RequestBody CitaSmartCareRequestDTO datos
    ) {
        CitaSmartCare cita = citaService.crearCita(principal.getName(), datos);
        return ResponseEntity.status(HttpStatus.CREATED).body(cita);
    }

    @PutMapping("/{idCita}")
    public CitaSmartCare actualizarCita(
            Principal principal,
            @PathVariable int idCita,
            @RequestBody CitaSmartCareRequestDTO datos
    ) {
        return citaService.actualizarCita(principal.getName(), idCita, datos);
    }

    @PutMapping("/{idCita}/estado")
    public CitaSmartCare actualizarEstado(
            Principal principal,
            @PathVariable int idCita,
            @RequestBody EstadoCitaSmartCareRequestDTO datos
    ) {
        return citaService.actualizarEstado(principal.getName(), idCita, datos.estado());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> manejarDatosInvalidos(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("error", error.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> manejarNoEncontrado(NoSuchElementException error) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", error.getMessage()));
    }
}
