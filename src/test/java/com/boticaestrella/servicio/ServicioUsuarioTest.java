package com.boticaestrella.servicio;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;

import com.boticaestrella.modelo.Usuario;
import com.boticaestrella.repository.UsuarioRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
public class ServicioUsuarioTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private ServicioUsuario servicioUsuario;

    @Test
    void testValidarAcceso_success() {
        Usuario u = new Usuario();
        u.setUsername("juan");
        u.setEmail("juan@example.com");
        u.setPassword("hash-pwd");

        when(usuarioRepository.findByEmail("juan@example.com")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("pwd", "hash-pwd")).thenReturn(true);

        Usuario res = servicioUsuario.validarAcceso("JUAN@example.com", "pwd");
        assertNotNull(res);
        assertEquals("juan@example.com", res.getEmail());
        verify(usuarioRepository).findByEmail("juan@example.com");
    }

    @Test
    void testValidarAcceso_invalid_returnsNull() {
        when(usuarioRepository.findByEmail("x@example.com")).thenReturn(Optional.empty());
        assertNull(servicioUsuario.validarAcceso("x@example.com", "y"));
    }

    @Test
    void testValidarAcceso_legacyUsername_success() {
        Usuario u = new Usuario();
        u.setUsername("cliente-antiguo");
        u.setPassword("hash-pwd");
        when(usuarioRepository.findByEmail("cliente-antiguo")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("cliente-antiguo")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("pwd", "hash-pwd")).thenReturn(true);

        assertSame(u, servicioUsuario.validarAcceso("cliente-antiguo", "pwd"));
    }

    @Test
    void testValidarAcceso_usernameIgnoresCaseForNewAccounts() {
        Usuario u = new Usuario();
        u.setUsername("anauser");
        u.setPassword("hash-pwd");
        when(usuarioRepository.findByEmail("anauser")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("AnaUser")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("anauser")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("pwd", "hash-pwd")).thenReturn(true);

        assertSame(u, servicioUsuario.validarAcceso("AnaUser", "pwd"));
    }

    @Test
    void testRegistrarNuevoPersonal_existingEmail_returnsFalse() {
        Usuario u = new Usuario();
        u.setUsername("exists@example.com");
        u.setEmail("exists@example.com");
        when(usuarioRepository.existsByEmail("exists@example.com")).thenReturn(true);

        boolean ok = servicioUsuario.registrarNuevoPersonal(u);
        assertFalse(ok);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void testRegistrarNuevoPersonal_existingDni_returnsFalse() {
        Usuario u = new Usuario();
        u.setUsername("new@example.com");
        u.setEmail("new@example.com");
        u.setDni("12345678");
        when(usuarioRepository.existsByDni("12345678")).thenReturn(true);

        boolean ok = servicioUsuario.registrarNuevoPersonal(u);

        assertFalse(ok);
        verify(usuarioRepository, never()).save(any());
    }

}

