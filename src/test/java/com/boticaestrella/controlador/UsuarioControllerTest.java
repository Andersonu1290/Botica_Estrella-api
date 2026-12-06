package com.boticaestrella.controlador;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;

import com.boticaestrella.dto.RegistroRequestDTO;
import com.boticaestrella.modelo.Usuario;
import com.boticaestrella.servicio.ServicioUsuario;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
public class UsuarioControllerTest {

    @Mock
    private ServicioUsuario servicioUsuario;

    @InjectMocks
    private UsuarioController usuarioController;

    @Test
    void listarPersonal_returnsList() {
        when(servicioUsuario.obtenerListaPersonal()).thenReturn(List.of(new Usuario()));
        ResponseEntity<List<Usuario>> resp = usuarioController.listarPersonal();
        assertEquals(200, resp.getStatusCode().value());
        assertEquals(1, resp.getBody().size());
    }

    @Test
    void registrarUsuario_missingFields_returnsBadRequest() {
        RegistroRequestDTO registro = new RegistroRequestDTO(
                null, null, null, null, null, null, null, null
        );
        ResponseEntity<?> resp = usuarioController.registrarUsuario(registro);
        assertEquals(400, resp.getStatusCode().value());
    }

    @Test
    void registrarClienteDesdeTienda_setsRoleAndDelegates() {
        RegistroRequestDTO registro = new RegistroRequestDTO(
                "Cliente", "Demo", "cliente-demo", "12345678", "987654321", "c@example.com", "p", "ADMIN"
        );
        when(servicioUsuario.registrarNuevoPersonal(any())).thenReturn(true);
        ResponseEntity<?> resp = usuarioController.registrarClienteDesdeTienda(registro);
        assertEquals(201, resp.getStatusCode().value());
        verify(servicioUsuario).registrarNuevoPersonal(argThat(usuario ->
                "CLIENTE".equals(usuario.getRol())
                        && "c@example.com".equals(usuario.getEmail())
                        && "cliente-demo".equals(usuario.getUsername())
                        && "12345678".equals(usuario.getDni())
        ));
    }

    @Test
    void registrarClienteDesdeTienda_requiresDniAndPhone() {
        RegistroRequestDTO registro = new RegistroRequestDTO(
                "Cliente", "Demo", "cliente-demo", null, null, "c@example.com", "p", null
        );

        ResponseEntity<?> resp = usuarioController.registrarClienteDesdeTienda(registro);

        assertEquals(400, resp.getStatusCode().value());
        verify(servicioUsuario, never()).registrarNuevoPersonal(any());
    }

    @Test
    void registrarClienteDesdeTienda_requiresUsername() {
        RegistroRequestDTO registro = new RegistroRequestDTO(
                "Cliente", "Demo", null, "12345678", "987654321", "c@example.com", "p", null
        );

        ResponseEntity<?> resp = usuarioController.registrarClienteDesdeTienda(registro);

        assertEquals(400, resp.getStatusCode().value());
        verify(servicioUsuario, never()).registrarNuevoPersonal(any());
    }

    @Test
    void registrarUsuario_withoutUsername_usesEmailForLegacyStaffRegistration() {
        RegistroRequestDTO registro = new RegistroRequestDTO(
                "Operario", "Demo", null, null, null, "staff@example.com", "p", "ALMACEN"
        );
        when(servicioUsuario.registrarNuevoPersonal(any())).thenReturn(true);

        ResponseEntity<?> resp = usuarioController.registrarUsuario(registro);

        assertEquals(201, resp.getStatusCode().value());
        verify(servicioUsuario).registrarNuevoPersonal(argThat(usuario ->
                "staff@example.com".equals(usuario.getEmail())
                        && "staff@example.com".equals(usuario.getUsername())
        ));
    }
}

