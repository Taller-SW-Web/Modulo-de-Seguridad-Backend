package com.marketplace.auth_service.usuario.adapter.in.web;

import com.marketplace.auth_service.autorizacion.application.port.in.AutorizacionPort;
import com.marketplace.auth_service.autorizacion.domain.exception.AccesoDenegadoException;
import com.marketplace.auth_service.configuration.SeguridadConfig;
import com.marketplace.auth_service.identidad.application.dto.AccesoValidado;
import com.marketplace.auth_service.identidad.application.port.in.FirmaPort;
import com.marketplace.auth_service.identidad.domain.exception.TokenNoAplicableException;
import com.marketplace.auth_service.shared.domain.Permiso;
import com.marketplace.auth_service.usuario.application.port.in.ClientesRetailPort;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ClientesRetailController.class)
@ContextConfiguration(classes = ClientesRetailHttpTest.Aplicacion.class)
@Import({SeguridadConfig.class, ClientesRetailController.class})
class ClientesRetailHttpTest {
    @SpringBootConfiguration
    static class Aplicacion {}

    private static final String USUARIOS = "/api/v1/usuarios";
    private static final UUID VENDEDOR = UUID.randomUUID();
    private static final UUID CLIENTE = UUID.randomUUID();
    private static final String DOCUMENTO = """
            {"tipoDocumento":"DNI","numeroDocumento":"45781234"}
            """;

    @Autowired MockMvc http;
    @MockitoBean FirmaPort firma;
    @MockitoBean AutorizacionPort autorizacion;
    @MockitoBean ClientesRetailPort clientes;

    @BeforeEach
    void autenticar() {
        when(firma.validar("acceso")).thenReturn(new AccesoValidado(VENDEDOR, UUID.randomUUID(),
                List.of("VENDEDOR"), List.of(), Instant.now().plusSeconds(900)));
    }

    @Test
    void registrarDevuelveSoloIdentificadorYEstado() throws Exception {
        when(clientes.registrar(any(), any(), any())).thenReturn(new ClientesRetailPort.Alta.Creada(CLIENTE));
        http.perform(post(USUARIOS + "/clientes").header("Authorization", "Bearer acceso")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"correo":"cliente@example.test","nombres":"Ana","apellidos":"Cruz"}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(CLIENTE.toString()))
                .andExpect(jsonPath("$.estado").value("PENDIENTE_VERIFICACION"))
                .andExpect(jsonPath("$.correo").doesNotExist());
    }

    @Test
    void busquedaDevuelveDocumentoEnmascaradoYLimiteConRetryAfter() throws Exception {
        when(clientes.buscar(any(), eq("DNI"), eq("45781234"), any())).thenReturn(
                new ClientesRetailPort.Busqueda.Encontrado(CLIENTE, "Ana Cruz", "*****234", "ACTIVO"),
                new ClientesRetailPort.Busqueda.Limitada(Duration.ofMillis(1500)));
        var peticion = post(USUARIOS + "/busqueda-documento").header("Authorization", "Bearer acceso")
                .contentType(MediaType.APPLICATION_JSON).content(DOCUMENTO);
        http.perform(peticion).andExpect(status().isOk()).andExpect(jsonPath("$.documentoEnmascarado").value("*****234"))
                .andExpect(jsonPath("$.numeroDocumento").doesNotExist());
        http.perform(peticion).andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "2"));
    }

    @Test
    void distingueFaltaDeSesionDeFaltaDePermisoYRechazaCredencialTecnica() throws Exception {
        var ruta = USUARIOS + "/busqueda-documento";
        http.perform(post(ruta).contentType(MediaType.APPLICATION_JSON).content(DOCUMENTO))
                .andExpect(status().isUnauthorized());
        when(firma.validar("servicio")).thenThrow(new TokenNoAplicableException());
        http.perform(post(ruta).header("Authorization", "Bearer servicio")
                        .contentType(MediaType.APPLICATION_JSON).content(DOCUMENTO))
                .andExpect(status().isForbidden());
        doThrow(new AccesoDenegadoException(VENDEDOR, Permiso.CLIENTE_BUSCAR))
                .when(autorizacion).exigirPermiso(any(), eq(Permiso.CLIENTE_BUSCAR));
        http.perform(post(ruta).header("Authorization", "Bearer acceso")
                        .contentType(MediaType.APPLICATION_JSON).content(DOCUMENTO))
                .andExpect(status().isForbidden());
        verifyNoInteractions(clientes);
    }
}
