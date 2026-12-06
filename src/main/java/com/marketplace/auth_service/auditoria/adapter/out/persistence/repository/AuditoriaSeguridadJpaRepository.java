package com.marketplace.auth_service.auditoria.adapter.out.persistence.repository;

import com.marketplace.auth_service.auditoria.adapter.out.persistence.entity.AuditoriaSeguridadJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.UUID;

public interface AuditoriaSeguridadJpaRepository extends JpaRepository<AuditoriaSeguridadJpaEntity, Long>,
        JpaSpecificationExecutor<AuditoriaSeguridadJpaEntity> {
    boolean existsByRegistroId(UUID registroId);

    Page<AuditoriaSeguridadJpaEntity> findByObjetivoUsuarioIdOrderByFechaDescIdDesc(UUID objetivo, Pageable pagina);
}
