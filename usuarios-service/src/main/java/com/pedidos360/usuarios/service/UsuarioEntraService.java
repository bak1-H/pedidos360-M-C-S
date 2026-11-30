package com.pedidos360.usuarios.service;

import com.pedidos360.usuarios.dto.CrearUsuarioEntraRequest;
import com.pedidos360.usuarios.dto.UsuarioCreadoResponse;
import com.pedidos360.usuarios.dto.UsuarioResponse;
import com.pedidos360.usuarios.exception.RecursoNoEncontradoException;
import com.pedidos360.usuarios.exception.UsuarioDuplicadoException;
import com.pedidos360.usuarios.exception.UsuarioNoEliminableException;
import com.pedidos360.usuarios.exception.UsuarioNoModificableException;
import com.pedidos360.usuarios.graph.GeneradorPassword;
import com.pedidos360.usuarios.graph.GraphClient;
import com.pedidos360.usuarios.graph.ServicioApi;
import com.pedidos360.usuarios.graph.UsuarioGraph;
import com.pedidos360.usuarios.model.Rol;
import com.pedidos360.usuarios.model.Usuario;
import com.pedidos360.usuarios.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UsuarioEntraService {

    private static final Logger log = LoggerFactory.getLogger(UsuarioEntraService.class);

    private final UsuarioRepository usuarioRepository;
    private final GraphClient graphClient;

    public UsuarioCreadoResponse crear(CrearUsuarioEntraRequest request) {
        graphClient.exigirConfigurado();

        String alias = request.alias().toLowerCase(Locale.ROOT);
        String upn = alias + "@" + graphClient.dominioUsuarios();
        if (usuarioRepository.existsByEmailIgnoreCase(upn)) {
            throw new UsuarioDuplicadoException("Ya existe un usuario con el correo " + upn);
        }

        ServicioApi api = graphClient.resolverServicioApi();
        String rolId = api.rolId(request.rol().name());
        String passwordTemporal = GeneradorPassword.generar();

        UsuarioGraph creado = graphClient.crearUsuario(request.nombre().trim(), alias, passwordTemporal);
        try {
            graphClient.asignarRol(creado.id(), api.id(), rolId);
            Usuario guardado = usuarioRepository.save(Usuario.builder()
                    .azureAdObjectId(creado.id())
                    .nombre(request.nombre().trim())
                    .email(creado.userPrincipalName() != null ? creado.userPrincipalName() : upn)
                    .rol(request.rol())
                    .creadoPorApp(true)
                    .build());
            return UsuarioCreadoResponse.desde(UsuarioResponse.desde(guardado), passwordTemporal);
        } catch (RuntimeException ex) {
            revertirCreacion(creado.id());
            throw ex;
        }
    }

    public UsuarioResponse cambiarRol(UUID id, Rol nuevoRol) {
        Usuario usuario = buscar(id);
        if (!usuario.esCreadoPorApp()) {
            throw new UsuarioNoModificableException("Solo se puede cambiar el rol de usuarios creados desde Pedidos360");
        }
        graphClient.exigirConfigurado();

        ServicioApi api = graphClient.resolverServicioApi();
        graphClient.reemplazarRol(usuario.getAzureAdObjectId(), api.id(), api.rolId(nuevoRol.name()));

        usuario.setRol(nuevoRol);
        return UsuarioResponse.desde(usuarioRepository.save(usuario));
    }

    public void eliminar(UUID id) {
        Usuario usuario = buscar(id);
        if (!usuario.esCreadoPorApp()) {
            throw new UsuarioNoEliminableException("Solo se pueden eliminar usuarios creados desde Pedidos360");
        }
        graphClient.exigirConfigurado();

        graphClient.eliminarUsuario(usuario.getAzureAdObjectId());
        usuarioRepository.delete(usuario);
    }

    private Usuario buscar(UUID id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe un usuario con id " + id));
    }

    private void revertirCreacion(String usuarioGraphId) {
        try {
            graphClient.eliminarUsuarioRecienCreado(usuarioGraphId);
        } catch (RuntimeException ex) {
            log.error("No se pudo revertir la creación del usuario {} en Microsoft Entra ID; debe eliminarse a mano",
                    usuarioGraphId);
        }
    }
}
