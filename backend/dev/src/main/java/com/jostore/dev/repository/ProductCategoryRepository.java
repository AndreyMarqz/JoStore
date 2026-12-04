package com.jostore.dev.repository;

import com.jostore.dev.model.product.ProductCategory;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductCategoryRepository extends JpaRepository<ProductCategory, UUID> {
  List<ProductCategory> findByActiveTrueOrderByNameAsc();

  List<ProductCategory> findByIdInAndActiveTrue(Collection<UUID> ids);
}
