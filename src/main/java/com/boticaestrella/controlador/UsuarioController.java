package com.boticaestrella.controlador;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.boticaestrella.dto.RegistroRequestDTO;
import com.boticaestrella.modelo.Usuario;
import com.boticaestrella.servicio.ServicioUsuario;

@RestController
@RequestMapping("/api/v1/usuarios")
@CrossOrigin(origins = "*")
public class UsuarioController {

    private final ServicioUsuario servicioUsuario;

    // Inyección de dependencias por constructor
    public UsuarioController(ServicioUsuario servicioUsuario) {
        this.servicioUsuario = servicioUsuario;
    }

    /**
     * Endpoint: GET /api/v1/usuarios
     * Reemplaza la acción "listar" del doGet de tu antiguo Servlet.
     */
    @GetMapping
    public ResponseEntity<List<Usuario>> listarPersonal() {
        List<Usuario> usuarios = servicioUsuario.obtenerListaPersonal();
        return ResponseEntity.ok(usuarios);
    }

    /**
     * Endpoint: POST /api/v1/usuarios/registrar
     * Reemplaza por completo el bloque "registrar" del doPost del Servlet.
     * Consume los datos del nuevo operario y lo inserta si el correo/DNI están disponibles.
     */
    @PostMapping("/registrar")
    public ResponseEntity<?> registrarUsuario(@RequestBody RegistroRequestDTO registro) {
        String error = validarRegistro(registro, false);
        if (error != null || registro.rol() == null || registro.rol().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", error != null ? error : "El rol es obligatorio."
            ));
        }

        Usuario nuevoUsuario = crearUsuario(registro, registro.rol().trim().toUpperCase(Locale.ROOT));
        if (!servicioUsuario.registrarNuevoPersonal(nuevoUsuario)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "El correo o DNI ya está registrado."));
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("mensaje", "Personal registrado de forma exitosa en el sistema."));
    }

    /**
     * Endpoint: POST /api/v1/usuarios/registro-tienda
     * Registro público y exclusivo para compradores del e-commerce.
     * Fuerza el rol 'CLIENTE' internamente para evitar escalada de privilegios.
     */
    @PostMapping("/registro-tienda")
    public ResponseEntity<?> registrarClienteDesdeTienda(@RequestBody RegistroRequestDTO registro) {
        String error = validarRegistro(registro, true);
        if (error != null) {
            return ResponseEntity.badRequest().body(Map.of("error", error));
        }

        Usuario nuevoUsuario = crearUsuario(registro, "CLIENTE");
        if (!servicioUsuario.registrarNuevoPersonal(nuevoUsuario)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "El nombre de usuario, correo o DNI ya está registrado."));
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("mensaje", "Tu cuenta de cliente ha sido creada exitosamente."));
    }

    private String validarRegistro(RegistroRequestDTO registro, boolean registroPublico) {
        if (registro == null || esVacio(registro.nombre()) || esVacio(registro.apellido())
                || esVacio(registro.email()) || esVacio(registro.password())) {
            return "Nombre, apellido, correo y contraseña son obligatorios.";
        }
        if (registroPublico && (esVacio(registro.dni()) || esVacio(registro.telefono()))) {
            return "El DNI y el teléfono son obligatorios.";
        }
        if (registroPublico && esVacio(registro.username())) {
            return "El nombre de usuario es obligatorio.";
        }
        if (registro.nombre().trim().length() > 50 || registro.apellido().trim().length() > 50
                || (registro.username() != null && registro.username().trim().length() > 50)
                || (registro.dni() != null && registro.dni().trim().length() > 15)
                || (registro.telefono() != null && registro.telefono().trim().length() > 20)
                || registro.email().trim().length() > 100) {
            return "Uno o más datos superan la longitud permitida.";
        }
        if (!registro.email().trim().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            return "Ingresa un correo electrónico válido.";
        }
        return null;
    }

    private boolean esVacio(String valor) {
        return valor == null || valor.isBlank();
    }

    private Usuario crearUsuario(RegistroRequestDTO registro, String rol) {
        Usuario usuario = new Usuario();
        String username = esVacio(registro.username()) ? registro.email() : registro.username();
        usuario.setUsername(username.trim().toLowerCase(Locale.ROOT));
        usuario.setNombre(registro.nombre().trim());
        usuario.setApellido(registro.apellido().trim());
        usuario.setDni(registro.dni() == null || registro.dni().isBlank() ? null : registro.dni().trim());
        usuario.setTelefono(registro.telefono() == null || registro.telefono().isBlank()
                ? null : registro.telefono().trim());
        usuario.setEmail(registro.email().trim().toLowerCase(Locale.ROOT));
        usuario.setPassword(registro.password());
        usuario.setRol(rol);
        return usuario;
    }
}
