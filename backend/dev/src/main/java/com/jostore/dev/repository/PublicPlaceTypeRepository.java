package com.jostore.dev.repository;

import com.jostore.dev.model.address.PublicPlaceType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PublicPlaceTypeRepository extends JpaRepository<PublicPlaceType, UUID> {

  Optional<PublicPlaceType> findByDescriptionIgnoreCase(String description);
}
