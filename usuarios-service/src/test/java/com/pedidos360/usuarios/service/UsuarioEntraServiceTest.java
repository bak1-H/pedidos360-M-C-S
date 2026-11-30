package com.pedidos360.usuarios.service;

import com.pedidos360.usuarios.dto.CrearUsuarioEntraRequest;
import com.pedidos360.usuarios.dto.UsuarioCreadoResponse;
import com.pedidos360.usuarios.dto.UsuarioResponse;
import com.pedidos360.usuarios.exception.RecursoNoEncontradoException;
import com.pedidos360.usuarios.exception.UsuarioDuplicadoException;
import com.pedidos360.usuarios.exception.UsuarioNoEliminableException;
import com.pedidos360.usuarios.exception.UsuarioNoModificableException;
import com.pedidos360.usuarios.graph.GraphClient;
import com.pedidos360.usuarios.graph.GraphException;
import com.pedidos360.usuarios.graph.GraphNoConfiguradoException;
import com.pedidos360.usuarios.graph.GraphProperties;
import com.pedidos360.usuarios.graph.ServicioApi;
import com.pedidos360.usuarios.graph.UsuarioGraph;
import com.pedidos360.usuarios.model.Rol;
import com.pedidos360.usuarios.model.Usuario;
import com.pedidos360.usuarios.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioEntraServiceTest {

    private static final ServicioApi API = new ServicioApi("sp-1", Map.of("ADMIN", "r-admin", "CLIENTE", "r-cliente"));

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private GraphClient graphClient;

    private UsuarioEntraService service;

    @BeforeEach
    void preparar() {
        service = new UsuarioEntraService(usuarioRepository, graphClient);
    }

    private void graphListoParaCrear() {
        when(graphClient.dominioUsuarios()).thenReturn("dominio.test");
        when(graphClient.resolverServicioApi()).thenReturn(API);
        when(graphClient.crearUsuario(any(), any(), any()))
                .thenReturn(new UsuarioGraph("oid-nuevo", "ana@dominio.test"));
    }

    private Usuario usuario(boolean creadoPorApp) {
        return Usuario.builder()
                .id(UUID.randomUUID())
                .azureAdObjectId("oid-1")
                .nombre("Ana")
                .email("ana@dominio.test")
                .rol(Rol.CLIENTE)
                .creadoPorApp(creadoPorApp)
                .build();
    }

    @Test
    void creaElUsuarioEnEntraLeAsignaElRolYLoGuardaComoCreadoPorApp() {
        graphListoParaCrear();
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        UsuarioCreadoResponse respuesta = service.crear(new CrearUsuarioEntraRequest("  Ana Soto ", "Ana", Rol.ADMIN));

        ArgumentCaptor<String> password = ArgumentCaptor.forClass(String.class);
        verify(graphClient).crearUsuario(any(), any(), password.capture());
        verify(graphClient).asignarRol("oid-nuevo", "sp-1", "r-admin");
        assertThat(respuesta.azureAdObjectId()).isEqualTo("oid-nuevo");
        assertThat(respuesta.email()).isEqualTo("ana@dominio.test");
        assertThat(respuesta.nombre()).isEqualTo("Ana Soto");
        assertThat(respuesta.rol()).isEqualTo(Rol.ADMIN);
        assertThat(respuesta.creadoPorApp()).isTrue();
        assertThat(respuesta.passwordTemporal()).isEqualTo(password.getValue()).hasSize(20);
    }

    @Test
    void siFallaLaAsignacionDeRolBorraElUsuarioDeEntraYNoGuarda() {
        graphListoParaCrear();
        doThrow(new GraphException(502, "fallo")).when(graphClient).asignarRol(any(), any(), any());

        assertThatThrownBy(() -> service.crear(new CrearUsuarioEntraRequest("Ana", "ana", Rol.ADMIN)))
                .isInstanceOf(GraphException.class);

        verify(graphClient).eliminarUsuarioRecienCreado("oid-nuevo");
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void siFallaElGuardadoLocalBorraElUsuarioDeEntra() {
        graphListoParaCrear();
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(new IllegalStateException("base caida"));

        assertThatThrownBy(() -> service.crear(new CrearUsuarioEntraRequest("Ana", "ana", Rol.ADMIN)))
                .isInstanceOf(IllegalStateException.class);

        verify(graphClient).eliminarUsuarioRecienCreado("oid-nuevo");
    }

    @Test
    void unFalloAlRevertirNoOcultaElErrorOriginal() {
        graphListoParaCrear();
        doThrow(new GraphException(502, "fallo original")).when(graphClient).asignarRol(any(), any(), any());
        doThrow(new GraphException(502, "fallo al borrar")).when(graphClient).eliminarUsuarioRecienCreado("oid-nuevo");

        assertThatThrownBy(() -> service.crear(new CrearUsuarioEntraRequest("Ana", "ana", Rol.ADMIN)))
                .hasMessage("fallo original");
    }

    @Test
    void unCorreoLocalDuplicadoSeRechazaSinTocarGraph() {
        when(graphClient.dominioUsuarios()).thenReturn("dominio.test");
        when(usuarioRepository.existsByEmailIgnoreCase("ana@dominio.test")).thenReturn(true);

        assertThatThrownBy(() -> service.crear(new CrearUsuarioEntraRequest("Ana", "ANA", Rol.ADMIN)))
                .isInstanceOf(UsuarioDuplicadoException.class);

        verify(graphClient, never()).crearUsuario(any(), any(), any());
    }

    @Test
    void unDuplicadoDetectadoPorGraphSePropagaYNoGuarda() {
        when(graphClient.dominioUsuarios()).thenReturn("dominio.test");
        when(graphClient.resolverServicioApi()).thenReturn(API);
        when(graphClient.crearUsuario(any(), any(), any())).thenThrow(new UsuarioDuplicadoException("ya existe"));

        assertThatThrownBy(() -> service.crear(new CrearUsuarioEntraRequest("Ana", "ana", Rol.ADMIN)))
                .isInstanceOf(UsuarioDuplicadoException.class);

        verify(usuarioRepository, never()).save(any());
        verify(graphClient, never()).eliminarUsuario(any());
    }

    @Test
    void cambiarElRolReemplazaLaAsignacionEnEntraYActualizaLaBase() {
        Usuario existente = usuario(true);
        when(usuarioRepository.findById(existente.getId())).thenReturn(Optional.of(existente));
        when(graphClient.resolverServicioApi()).thenReturn(API);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        UsuarioResponse respuesta = service.cambiarRol(existente.getId(), Rol.ADMIN);

        verify(graphClient).reemplazarRol("oid-1", "sp-1", "r-admin");
        assertThat(respuesta.rol()).isEqualTo(Rol.ADMIN);
    }

    @Test
    void siEntraRechazaElCambioDeRolLaBaseNoSeToca() {
        Usuario existente = usuario(true);
        when(usuarioRepository.findById(existente.getId())).thenReturn(Optional.of(existente));
        when(graphClient.resolverServicioApi()).thenReturn(API);
        doThrow(new GraphException(502, "fallo")).when(graphClient).reemplazarRol(any(), any(), any());

        assertThatThrownBy(() -> service.cambiarRol(existente.getId(), Rol.ADMIN)).isInstanceOf(GraphException.class);

        assertThat(existente.getRol()).isEqualTo(Rol.CLIENTE);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void noSePuedeCambiarElRolDeUsuariosQueNoSeCrearonDesdeLaApp() {
        Usuario externo = usuario(false);
        when(usuarioRepository.findById(externo.getId())).thenReturn(Optional.of(externo));

        assertThatThrownBy(() -> service.cambiarRol(externo.getId(), Rol.CLIENTE))
                .isInstanceOf(UsuarioNoModificableException.class)
                .hasMessage("Solo se puede cambiar el rol de usuarios creados desde Pedidos360");

        verify(graphClient, never()).reemplazarRol(any(), any(), any());
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void soloSeEliminanLosUsuariosCreadosDesdeLaApp() {
        Usuario externo = usuario(false);
        when(usuarioRepository.findById(externo.getId())).thenReturn(Optional.of(externo));

        assertThatThrownBy(() -> service.eliminar(externo.getId()))
                .isInstanceOf(UsuarioNoEliminableException.class)
                .hasMessage("Solo se pueden eliminar usuarios creados desde Pedidos360");

        verify(graphClient, never()).eliminarUsuario(any());
        verify(usuarioRepository, never()).delete(any());
    }

    @Test
    void unUsuarioSinMarcaDeOrigenSeTrataComoNoCreadoPorLaApp() {
        Usuario antiguo = usuario(false);
        antiguo.setCreadoPorApp(null);
        when(usuarioRepository.findById(antiguo.getId())).thenReturn(Optional.of(antiguo));

        assertThatThrownBy(() -> service.eliminar(antiguo.getId())).isInstanceOf(UsuarioNoEliminableException.class);
        assertThat(UsuarioResponse.desde(antiguo).creadoPorApp()).isFalse();
    }

    @Test
    void eliminaDeEntraYLuegoDeLaBaseUnUsuarioCreadoPorLaApp() {
        Usuario propio = usuario(true);
        when(usuarioRepository.findById(propio.getId())).thenReturn(Optional.of(propio));

        service.eliminar(propio.getId());

        verify(graphClient).eliminarUsuario("oid-1");
        verify(usuarioRepository).delete(propio);
    }

    @Test
    void siGraphFallaAlEliminarLaFilaLocalSeConserva() {
        Usuario propio = usuario(true);
        when(usuarioRepository.findById(propio.getId())).thenReturn(Optional.of(propio));
        doThrow(new GraphException(502, "fallo")).when(graphClient).eliminarUsuario("oid-1");

        assertThatThrownBy(() -> service.eliminar(propio.getId())).isInstanceOf(GraphException.class);

        verify(usuarioRepository, never()).delete(any());
    }

    @Test
    void eliminarUnUsuarioInexistenteLanzaNoEncontrado() {
        UUID id = UUID.randomUUID();
        when(usuarioRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.eliminar(id)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    void sinConfiguracionDeGraphCrearCambiarRolYEliminarDevuelven503() {
        GraphClient sinConfigurar = new GraphClient(RestClient.builder(),
                new GraphProperties("", "", "", "", "", null, null, null), Clock.systemUTC());
        UsuarioEntraService servicio = new UsuarioEntraService(usuarioRepository, sinConfigurar);
        Usuario propio = usuario(true);
        when(usuarioRepository.findById(propio.getId())).thenReturn(Optional.of(propio));

        assertThatThrownBy(() -> servicio.crear(new CrearUsuarioEntraRequest("Ana", "ana", Rol.ADMIN)))
                .isInstanceOf(GraphNoConfiguradoException.class)
                .hasMessageContaining("no está configurada");
        assertThatThrownBy(() -> servicio.cambiarRol(propio.getId(), Rol.ADMIN))
                .isInstanceOf(GraphNoConfiguradoException.class);
        assertThatThrownBy(() -> servicio.eliminar(propio.getId()))
                .isInstanceOf(GraphNoConfiguradoException.class);

        verify(usuarioRepository, never()).save(any());
        verify(usuarioRepository, never()).delete(any());
    }
}
