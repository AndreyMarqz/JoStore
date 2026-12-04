package com.jostore.dev.repository;

import com.jostore.dev.model.audit.OperationLog;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OperationLogRepository extends JpaRepository<OperationLog, UUID> {}
