package com.boticaestrella.dto;

import java.util.List;

public record ResultadoAlertasSmartCareDTO(
        int tratamientosRevisados,
        int tratamientosElegibles,
        int alertasEnviadas,
        int sinCorreo,
        List<Integer> tratamientosFallidos
) {
    public ResultadoAlertasSmartCareDTO {
        tratamientosFallidos = List.copyOf(tratamientosFallidos);
    }
}
