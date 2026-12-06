package com.marketplace.auth_service.auditoria.adapter.in.web;

import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;
import com.marketplace.auth_service.auditoria.application.port.in.ConsultaAuditoriaPort;
import com.marketplace.auth_service.auditoria.domain.exception.RegistroDiferidoNoDisponibleException;
import com.marketplace.auth_service.auditoria.domain.model.AccionAuditable;
import com.marketplace.auth_service.auditoria.domain.model.Resultado;
import com.marketplace.auth_service.shared.adapter.web.ContextoPeticiones;
import com.marketplace.auth_service.shared.adapter.web.Problemas;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import jakarta.servlet.http.HttpServletRequest;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
public class ConsultaAuditoriaController {
    private final ConsultaAuditoriaPort consulta;

    public ConsultaAuditoriaController(ConsultaAuditoriaPort consulta) {
        this.consulta = consulta;
    }

    @GetMapping(path = "/api/v1/auditoria", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ActividadController.PaginaResponse> consultar(
            @AuthenticationPrincipal ActorUsuario actor,
            @RequestParam(name = "objetivoUsuarioId", required = false) UUID objetivoUsuarioId,
            @RequestParam(name = "actorId", required = false) String actorId,
            @RequestParam(name = "accion", required = false) AccionAuditable accion,
            @RequestParam(name = "resultado", required = false) Resultado resultado,
            @RequestParam(name = "ip", required = false) String ip,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime desde,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime hasta,
            @RequestParam(name = "pagina", defaultValue = "1") int pagina,
            @RequestParam(name = "tamano", defaultValue = "50") int tamano,
            HttpServletRequest peticion) {
        if (pagina < 1 || tamano < 1 || tamano > 200 || (pagina - 1L) * tamano > Integer.MAX_VALUE) {
            throw new FiltroInvalido("Revisa la paginación.");
        }
        if (desde != null && hasta != null && desde.isAfter(hasta)) throw new FiltroInvalido("Revisa el rango de fechas.");
        if (actorId != null && !actorId.matches("[A-Za-z0-9_-]{1,64}")) throw new FiltroInvalido("Revisa el actor.");
        if (ip != null && !ip.matches("[0-9A-Fa-f.:]{1,45}")) throw new FiltroInvalido("Revisa la dirección IP.");

        var filtros = new FiltrosAuditoria(objetivoUsuarioId, actorId, accion == null ? null : accion.name(),
                resultado == null ? null : resultado.name(), ip, desde, hasta, pagina, tamano);
        var datos = consulta.consultar(actor, ContextoPeticiones.desde(peticion), filtros);
        var respuesta = new ActividadController.PaginaResponse(
                datos.registros().stream().map(ActividadController::aRespuesta).toList(), pagina, tamano, datos.total());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(respuesta);
    }

    @ExceptionHandler(FiltroInvalido.class)
    ResponseEntity<ProblemDetail> invalidar(FiltroInvalido error) {
        return Problemas.respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Solicitud inválida", error.getMessage());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> filtroMalformado() {
        return Problemas.respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Solicitud inválida", "Revisa los filtros.");
    }

    @ExceptionHandler(RegistroDiferidoNoDisponibleException.class)
    ResponseEntity<ProblemDetail> auditoriaNoDisponible() {
        return Problemas.respuesta(HttpStatus.SERVICE_UNAVAILABLE, "NO_DISPONIBLE", "Servicio no disponible", null);
    }

    private static final class FiltroInvalido extends RuntimeException {
        private FiltroInvalido(String mensaje) {
            super(mensaje);
        }
    }
}
