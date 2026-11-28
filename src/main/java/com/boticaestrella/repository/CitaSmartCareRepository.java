package com.boticaestrella.repository;

import com.boticaestrella.modelo.CitaSmartCare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CitaSmartCareRepository extends JpaRepository<CitaSmartCare, Integer> {

    List<CitaSmartCare> findByIdUsuarioOrderByFechaHoraAsc(int idUsuario);

    Optional<CitaSmartCare> findByIdCitaAndIdUsuario(int idCita, int idUsuario);
}
