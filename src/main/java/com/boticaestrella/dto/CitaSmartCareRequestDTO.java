package com.boticaestrella.dto;

import java.time.LocalDateTime;

public record CitaSmartCareRequestDTO(
        String titulo,
        String profesional,
        String especialidad,
        LocalDateTime fechaHora,
        String ubicacion,
        String notas
) {
}
