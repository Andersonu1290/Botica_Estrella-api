package com.boticaestrella.dto;

public record RegistroRequestDTO(
        String nombre,
        String apellido,
        String username,
        String dni,
        String telefono,
        String email,
        String password,
        String rol
) {
}
