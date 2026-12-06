package com.boticaestrella.repository;

import com.boticaestrella.modelo.TratamientoSmartCare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface TratamientoSmartCareRepository extends JpaRepository<TratamientoSmartCare, Integer> {
    
    // El que ya tenías: Devuelve todos los tratamientos del paciente
    List<TratamientoSmartCare> findByIdUsuario(int idUsuario);

    List<TratamientoSmartCare> findByIdUsuarioAndIdProducto(int idUsuario, int idProducto);

    List<TratamientoSmartCare> findByEstadoAndAlertaEnviadaFalse(String estado);

    @Query(value = """
            SELECT u.correo
            FROM tratamientos_smartcare t
            INNER JOIN usuarios u ON u.id_usuario = t.id_usuario
            WHERE t.id_tratamiento = :idTratamiento
              AND t.estado = 'ACTIVO'
              AND NULLIF(TRIM(u.correo), '') IS NOT NULL
            """, nativeQuery = true)
    Optional<String> findCorreoUsuarioParaAlerta(@Param("idTratamiento") int idTratamiento);

    // NUEVO: Busca solo los tratamientos ACTIVOS que consumen ese mismo medicamento
    @Query("SELECT t FROM TratamientoSmartCare t WHERE t.idUsuario = :idUsuario AND t.idProducto = :idProducto AND t.estado = 'ACTIVO'")
    List<TratamientoSmartCare> findActivosByUsuarioAndProducto(
            @Param("idUsuario") int idUsuario, 
            @Param("idProducto") int idProducto
    );
}