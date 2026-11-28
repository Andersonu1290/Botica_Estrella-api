package com.boticaestrella.dto;

import java.util.List;

public record OcrResponseDTO(
    String nombreMedicamento,
    String dosis,
    String unidadMedida,
    int cantidadPorToma,
    int frecuenciaHoras,
    int cantidad,
    String textoCrudo,
    boolean requiereValidacionUsuario,
    List<MedicamentoDTO> medicamentos
) {
    public record MedicamentoDTO(
        String nombreMedicamento,
        String dosis,
        String unidadMedida,
        int cantidadPorToma,
        int frecuenciaHoras,
        int cantidad
    ) {}
}