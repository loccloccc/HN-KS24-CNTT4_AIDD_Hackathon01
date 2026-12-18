package com.stockroom.repository;

import com.stockroom.model.Material;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MaterialRepository extends JpaRepository<Material, Long> {
  List<Material> findAllByOrderByIdAsc();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT m FROM Material m WHERE m.id = :id")
  Optional<Material> findByIdForUpdate(@Param("id") Long id);
}
