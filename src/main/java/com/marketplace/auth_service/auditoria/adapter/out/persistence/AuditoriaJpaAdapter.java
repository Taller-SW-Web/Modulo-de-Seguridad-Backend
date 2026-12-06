package com.marketplace.auth_service.auditoria.adapter.out.persistence;

import com.marketplace.auth_service.auditoria.adapter.out.persistence.mapper.AuditoriaPersistenceMapper;
import com.marketplace.auth_service.auditoria.adapter.out.persistence.repository.AuditoriaSeguridadJpaRepository;
import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;
import com.marketplace.auth_service.auditoria.application.port.out.AuditoriaPersistenciaPort;
import com.marketplace.auth_service.auditoria.application.port.out.ConsultaAuditoriaPersistenciaPort;
import com.marketplace.auth_service.auditoria.domain.model.AccionAuditable;
import com.marketplace.auth_service.auditoria.domain.model.RegistroAuditoria;
import com.marketplace.auth_service.auditoria.domain.model.Resultado;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Repository
public class AuditoriaJpaAdapter implements AuditoriaPersistenciaPort, ConsultaAuditoriaPersistenciaPort {
    private static final List<String> ACCIONES_CATALOGO = Arrays.stream(AccionAuditable.values())
            .map(AccionAuditable::name).toList();
    private final AuditoriaSeguridadJpaRepository registros;

    public AuditoriaJpaAdapter(AuditoriaSeguridadJpaRepository registros) {
        this.registros = registros;
    }

    @Override @Transactional(propagation = Propagation.MANDATORY)
    public long guardar(RegistroAuditoria registro) {
        return registros.saveAndFlush(AuditoriaPersistenceMapper.aEntidad(registro)).getId();
    }

    @Override public boolean existeRegistro(UUID registroId) {
        return registros.existsByRegistroId(registroId);
    }

    @Override public Pagina listarDeObjetivo(UUID objetivo, int pagina, int tamano) {
        var resultado = registros.findByObjetivoUsuarioIdOrderByFechaDescIdDesc(objetivo, PageRequest.of(pagina - 1, tamano));
        return new Pagina(resultado.getContent().stream()
                .flatMap(fila -> AuditoriaPersistenceMapper.aDominio(fila).stream()).toList(),
                resultado.getTotalElements());
    }

    @Override @Transactional(readOnly = true)
    public Pagina listar(FiltrosAuditoria filtros) {
        var paginacion = PageRequest.of(filtros.pagina() - 1, filtros.tamano(), Sort.by(Sort.Direction.DESC, "fecha", "id"));
        var pagina = registros.findAll((fila, consulta, criterio) -> {
            List<Predicate> condiciones = new ArrayList<>();
            condiciones.add(filtros.accion() == null ? fila.get("accion").in(ACCIONES_CATALOGO)
                    : criterio.equal(fila.get("accion"), filtros.accion()));
            if (filtros.objetivoUsuarioId() != null) {
                condiciones.add(criterio.equal(fila.get("objetivoUsuarioId"), filtros.objetivoUsuarioId()));
            }
            if (filtros.actorId() != null) condiciones.add(criterio.equal(fila.get("actorId"), filtros.actorId()));
            if (filtros.resultado() != null) {
                condiciones.add(criterio.equal(fila.get("resultado"), Resultado.valueOf(filtros.resultado())));
            }
            if (filtros.ip() != null) condiciones.add(criterio.equal(fila.get("ip"), filtros.ip()));
            if (filtros.desde() != null) {
                condiciones.add(criterio.greaterThanOrEqualTo(fila.<OffsetDateTime>get("fecha"), filtros.desde()));
            }
            if (filtros.hasta() != null) {
                condiciones.add(criterio.lessThanOrEqualTo(fila.<OffsetDateTime>get("fecha"), filtros.hasta()));
            }
            return criterio.and(condiciones.toArray(Predicate[]::new));
        }, paginacion);
        return new Pagina(pagina.getContent().stream().map(AuditoriaPersistenceMapper::aVistaAdministrativa).toList(),
                pagina.getTotalElements());
    }
}
