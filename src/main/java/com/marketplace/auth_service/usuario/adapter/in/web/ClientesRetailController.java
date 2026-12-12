package com.marketplace.auth_service.usuario.adapter.in.web;

import com.marketplace.auth_service.usuario.domain.exception.DocumentoRetailNoDisponibleException;
import com.marketplace.auth_service.shared.adapter.web.ContextoPeticiones;
import com.marketplace.auth_service.shared.adapter.web.Problemas;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.usuario.application.dto.SolicitudClienteRetail;
import com.marketplace.auth_service.usuario.application.port.in.ClientesRetailPort;
import com.marketplace.auth_service.usuario.domain.exception.CuotaNoDisponibleException;
import com.marketplace.auth_service.usuario.domain.exception.VerificacionNoDisponibleException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/usuarios")
public class ClientesRetailController {
    private final ClientesRetailPort clientes;

    public ClientesRetailController(ClientesRetailPort clientes) {
        this.clientes = clientes;
    }

    @PostMapping("/clientes")
    public ResponseEntity<?> registrar(@AuthenticationPrincipal ActorUsuario actor, @Valid @RequestBody Alta cuerpo,
                                       HttpServletRequest peticion) {
        if ((cuerpo.tipoDocumento() == null) != (cuerpo.numeroDocumento() == null)
                || (cuerpo.numeroDocumento() != null && cuerpo.numeroDocumento().isBlank())) {
            return Problemas.respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Datos de entrada inválidos", null);
        }
        var solicitud = new SolicitudClienteRetail(cuerpo.correo(), cuerpo.nombres(), cuerpo.apellidos(),
                cuerpo.celular(), cuerpo.tipoDocumento(), cuerpo.numeroDocumento());
        return switch (clientes.registrar(actor, solicitud, ContextoPeticiones.desde(peticion))) {
            case ClientesRetailPort.Alta.Creada cuenta -> ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("id", cuenta.id(), "estado", "PENDIENTE_VERIFICACION"));
            case ClientesRetailPort.Alta.Rechazo.CORREO -> Problemas.respuesta(HttpStatus.CONFLICT,
                    "CORREO_NO_DISPONIBLE", "No se pudo usar ese correo", null);
            case ClientesRetailPort.Alta.Rechazo.DOCUMENTO -> Problemas.respuesta(HttpStatus.CONFLICT,
                    "DOCUMENTO_NO_DISPONIBLE", "No se pudo usar ese documento", null);
        };
    }

    @PostMapping("/busqueda-documento")
    public ResponseEntity<?> buscar(@AuthenticationPrincipal ActorUsuario actor, @Valid @RequestBody Busqueda cuerpo,
                                    HttpServletRequest peticion) {
        return switch (clientes.buscar(actor, cuerpo.tipoDocumento(), cuerpo.numeroDocumento().strip(),
                ContextoPeticiones.desde(peticion))) {
            case ClientesRetailPort.Busqueda.Encontrado resultado -> ResponseEntity.ok(resultado);
            case ClientesRetailPort.Busqueda.Ausente.NO_ENCONTRADO ->
                    Problemas.respuesta(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", "No encontrado", null);
            case ClientesRetailPort.Busqueda.Limitada limite -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .contentType(Problemas.PROBLEM_JSON)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1,
                            limite.espera().toSeconds() + (limite.espera().getNano() == 0 ? 0 : 1))))
                    .body(Problemas.problema(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADAS_SOLICITUDES",
                            "Demasiadas solicitudes", null));
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> validacion(MethodArgumentNotValidException error) {
        ProblemDetail problema = Problemas.problema(HttpStatus.BAD_REQUEST, "VALIDACION",
                "Datos de entrada inválidos", null);
        problema.setProperty("errores", error.getBindingResult().getFieldErrors().stream()
                .map(campo -> Map.of("campo", campo.getField(), "mensaje", "Valor inválido.")).distinct().toList());
        return ResponseEntity.badRequest().contentType(Problemas.PROBLEM_JSON).body(problema);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> cuerpoInvalido() {
        return Problemas.respuesta(HttpStatus.BAD_REQUEST, "VALIDACION", "Datos de entrada inválidos", null);
    }

    @ExceptionHandler({DocumentoRetailNoDisponibleException.class, CuotaNoDisponibleException.class,
            VerificacionNoDisponibleException.class})
    public ResponseEntity<ProblemDetail> noDisponible() {
        return Problemas.respuesta(HttpStatus.SERVICE_UNAVAILABLE, "NO_DISPONIBLE", "Servicio no disponible", null);
    }

    public record Alta(@NotBlank @Email @Size(max = 254) String correo, @NotBlank @Size(max = 100) String nombres,
                       @NotBlank @Size(max = 100) String apellidos, @Pattern(regexp = "\\+51[0-9]{9}") String celular,
                       @Pattern(regexp = "DNI|CE|PASAPORTE") String tipoDocumento,
                       @Size(max = 20) String numeroDocumento) {
        @Override public String toString() { return "Alta[REDACTADO]"; }
    }

    public record Busqueda(@NotBlank @Pattern(regexp = "DNI|CE|PASAPORTE") String tipoDocumento,
                           @NotBlank @Size(max = 20) String numeroDocumento) {
        @Override public String toString() { return "Busqueda[REDACTADO]"; }
    }
}
