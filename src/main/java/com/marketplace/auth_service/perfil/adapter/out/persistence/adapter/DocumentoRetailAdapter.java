package com.marketplace.auth_service.perfil.adapter.out.persistence.adapter;

import com.marketplace.auth_service.perfil.adapter.out.crypto.ProtectorDocumentoAesGcm;
import com.marketplace.auth_service.perfil.application.port.in.DocumentoRetailPort;
import com.marketplace.auth_service.perfil.domain.model.DocumentoEnmascarado;
import com.marketplace.auth_service.perfil.domain.model.TipoDocumento;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;

public final class DocumentoRetailAdapter implements DocumentoRetailPort {
    private final JdbcTemplate jdbc;
    private final ObjectProvider<ProtectorDocumentoAesGcm> criptografia;

    public DocumentoRetailAdapter(JdbcTemplate jdbc, ObjectProvider<ProtectorDocumentoAesGcm> criptografia) {
        this.jdbc = jdbc;
        this.criptografia = criptografia;
    }

    @Override
    public boolean guardar(UUID id, String tipo, String numero) {
        var protegido = protector().cifrar(TipoDocumento.valueOf(tipo), numero);
        return jdbc.update("""
                insert into perfil_cliente(usuario_id, tipo_documento, documento_cifrado, documento_key_id, documento_hmac)
                values (?, cast(? as tipo_documento), ?, ?, ?)
                on conflict (documento_hmac) do nothing
                """, id, tipo, protegido.cifrado(), protegido.keyId(), protegido.hmac()) == 1;
    }

    @Override
    public Optional<UUID> identificar(String tipo, String numero) {
        String huella = protector().huella(TipoDocumento.valueOf(tipo), numero);
        return jdbc.query("""
                select usuario_id from perfil_cliente where documento_hmac = ?
                """, (fila, indice) -> fila.getObject("usuario_id", UUID.class), huella).stream().findFirst();
    }

    @Override
    public String enmascarar(String numero) {
        return numero.length() < 3 ? "*****" : DocumentoEnmascarado.de(numero);
    }

    private ProtectorDocumentoAesGcm protector() {
        var disponible = criptografia.getIfAvailable();
        if (disponible == null) throw new NoDisponible();
        return disponible;
    }
}
