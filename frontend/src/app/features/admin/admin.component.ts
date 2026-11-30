import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import {
  BffService,
  CrearPedidoRequest,
  DetallePedidoDto,
  EnvioRequestDto,
  PedidoResponseDto,
  UsuarioDto,
} from '../../core/services/bff.service';
import { cargaEncolada } from '../../shared/carga-encolada';
import { codigoDeError } from '../../shared/errores';
import { etiquetaEstado, fechaLegible, referenciaCorta } from '../../shared/referencia';
import {
  EnviosPorPedido,
  GrupoEstado,
  claseEstado,
  enviosDesdeListado,
  esAsignable,
  estadoEfectivo,
  grupoEstado,
} from '../../shared/seguimiento';

export type FiltroPedidos = GrupoEstado | 'todos';

export interface EliminacionPendiente {
  tipo: 'pedido' | 'envio' | 'usuario';
  id: string;
  descripcion: string;
}

@Component({
  selector: 'app-admin',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './admin.component.html',
})
export class AdminComponent {
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private destruido = false;
  private readonly bff = inject(BffService);
  private readonly fb = inject(FormBuilder);

  protected readonly usuarios = signal<UsuarioDto[]>([]);
  protected readonly pedidos = signal<PedidoResponseDto[]>([]);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly feedback = signal('');
  protected readonly error = signal('');
  protected readonly errorCarga = signal('');

  protected readonly repartidores = computed(() =>
    this.usuarios().filter((usuario) => usuario.rol === 'REPARTIDOR'),
  );

  protected readonly envios = signal<EnviosPorPedido>({});
  protected readonly eliminacion = signal<EliminacionPendiente | null>(null);
  protected readonly pedidoEnEdicion = signal<string | null>(null);
  private detallesEnEdicion: DetallePedidoDto[] = [];
  protected readonly filtro = signal<FiltroPedidos>('todos');

  protected readonly filtros: { valor: FiltroPedidos; etiqueta: string }[] = [
    { valor: 'todos', etiqueta: 'Todos' },
    { valor: 'sin-asignar', etiqueta: 'Sin asignar' },
    { valor: 'en-curso', etiqueta: 'En curso' },
    { valor: 'finalizado', etiqueta: 'Finalizados' },
  ];

  protected readonly pedidosAsignables = computed(() =>
    this.pedidos().filter((pedido) => esAsignable(pedido, this.envios())),
  );

  protected readonly fallidos = computed(
    () => this.pedidos().filter((pedido) => this.estadoDe(pedido) === 'FALLIDO').length,
  );

  protected readonly pedidosFiltrados = computed(() => {
    const filtro = this.filtro();

    return this.pedidos().filter(
      (pedido) => filtro === 'todos' || grupoEstado(this.estadoDe(pedido)) === filtro,
    );
  });

  protected readonly envioForm = this.fb.nonNullable.group({
    pedidoId: ['', [Validators.required]],
    repartidorId: ['', [Validators.required]],
    fechaEntregaEstimada: [''],
  });

  protected readonly tiposPaquete = [
    { valor: 'DOCUMENTO', etiqueta: 'Documento' },
    { valor: 'CAJA', etiqueta: 'Caja' },
    { valor: 'FRAGIL', etiqueta: 'Frágil' },
  ];

  protected readonly edicionForm = this.fb.nonNullable.group({
    direccionOrigen: ['', [Validators.required, Validators.minLength(5)]],
    direccionDestino: ['', [Validators.required, Validators.minLength(5)]],
    pesoKg: [1, [Validators.required, Validators.min(0.1)]],
    alturaCm: [10, [Validators.required, Validators.min(1)]],
    anchoCm: [10, [Validators.required, Validators.min(1)]],
    largoCm: [10, [Validators.required, Validators.min(1)]],
    tipoPaquete: ['CAJA', [Validators.required]],
  });

  protected readonly referencia = referenciaCorta;
  protected readonly fecha = fechaLegible;
  protected readonly estadoLegible = etiquetaEstado;
  protected readonly claseBadge = claseEstado;

  readonly cargarDatos = cargaEncolada(() => this.cargarUnaVez());

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.destruido = true;
    });

    effect(() => {
      const esAdmin = this.auth.isAuthenticated() && this.auth.hasAnyRole(['ADMIN']);

      untracked(() => {
        if (esAdmin) {
          void this.cargarDatos();
        } else {
          this.usuarios.set([]);
          this.pedidos.set([]);
          this.envios.set({});
        }
      });
    });
  }

  estadoDe(pedido: PedidoResponseDto): string {
    return estadoEfectivo(pedido, this.envios()[pedido.id]);
  }

  repartidorDe(pedido: PedidoResponseDto): string {
    const repartidorId = this.envios()[pedido.id]?.repartidorId;

    if (!repartidorId) {
      return 'Sin asignar';
    }

    return this.usuarios().find((usuario) => usuario.id === repartidorId)?.nombre ?? referenciaCorta(repartidorId);
  }

  puedeEditar(pedido: PedidoResponseDto): boolean {
    return pedido.estado === 'CREADO';
  }

  puedeEliminarPedido(pedido: PedidoResponseDto): boolean {
    return pedido.estado === 'CREADO' || pedido.estado === 'CANCELADO';
  }

  puedeEliminarEnvio(pedido: PedidoResponseDto): boolean {
    const estado = this.envios()[pedido.id]?.estadoEnvio;

    return estado === 'PENDIENTE' || estado === 'FALLIDO';
  }

  pedirEliminarPedido(pedido: PedidoResponseDto): void {
    this.pedirEliminacion({ tipo: 'pedido', id: pedido.id, descripcion: `el pedido ${referenciaCorta(pedido.id)}` });
  }

  pedirEliminarEnvio(pedido: PedidoResponseDto): void {
    const envio = this.envios()[pedido.id];

    if (envio) {
      this.pedirEliminacion({
        tipo: 'envio',
        id: envio.id,
        descripcion: `el envío ${referenciaCorta(envio.id)} del pedido ${referenciaCorta(pedido.id)}`,
      });
    }
  }

  pedirEliminarUsuario(usuario: UsuarioDto): void {
    this.pedirEliminacion({ tipo: 'usuario', id: usuario.id, descripcion: `al usuario ${usuario.nombre}` });
  }

  cancelarEliminacion(): void {
    this.eliminacion.set(null);
  }

  async confirmarEliminacion(): Promise<void> {
    const pendiente = this.eliminacion();

    if (!pendiente || this.saving()) {
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.feedback.set('');

    try {
      await firstValueFrom(this.eliminar(pendiente));
      this.feedback.set(`Se eliminó ${pendiente.descripcion}.`);
    } catch (causa) {
      this.error.set(this.mensajeDeFalloAlEliminar(causa));
    }

    this.eliminacion.set(null);

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  async editarPedido(pedido: PedidoResponseDto): Promise<void> {
    if (this.saving()) {
      return;
    }

    this.error.set('');
    this.feedback.set('');

    try {
      const { pedido: detalle } = await firstValueFrom(this.bff.obtenerPedido(pedido.id));
      this.detallesEnEdicion = detalle.detalles.map((item) => ({
        descripcion: item.descripcion,
        cantidad: item.cantidad,
        valorDeclarado: item.valorDeclarado,
      }));
      this.edicionForm.reset({
        direccionOrigen: detalle.direccionOrigen,
        direccionDestino: detalle.direccionDestino,
        pesoKg: detalle.paquete.pesoKg,
        alturaCm: detalle.paquete.alturaCm,
        anchoCm: detalle.paquete.anchoCm,
        largoCm: detalle.paquete.largoCm,
        tipoPaquete: detalle.paquete.tipo,
      });
      this.pedidoEnEdicion.set(pedido.id);
    } catch {
      this.error.set('No pudimos cargar el pedido para editarlo. Intenta nuevamente.');
    }
  }

  cancelarEdicion(): void {
    this.pedidoEnEdicion.set(null);
  }

  async guardarEdicion(): Promise<void> {
    const id = this.pedidoEnEdicion();

    if (!id || this.edicionForm.invalid || this.saving()) {
      this.edicionForm.markAllAsTouched();
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.feedback.set('');

    const raw = this.edicionForm.getRawValue();
    const request: CrearPedidoRequest = {
      direccionOrigen: raw.direccionOrigen,
      direccionDestino: raw.direccionDestino,
      detalles: this.detallesEnEdicion,
      paquete: {
        pesoKg: raw.pesoKg,
        alturaCm: raw.alturaCm,
        anchoCm: raw.anchoCm,
        largoCm: raw.largoCm,
        tipo: raw.tipoPaquete as CrearPedidoRequest['paquete']['tipo'],
      },
    };

    try {
      await firstValueFrom(this.bff.actualizarPedido(id, request));
      this.feedback.set(`Pedido ${referenciaCorta(id)} actualizado.`);
      this.pedidoEnEdicion.set(null);
    } catch (causa) {
      this.error.set(this.mensajeDeFalloAlEditar(causa));
    }

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  seleccionarFiltro(valor: string): void {
    this.filtro.set(valor as FiltroPedidos);
  }

  etiquetaPedido(pedido: PedidoResponseDto): string {
    return `${referenciaCorta(pedido.id)} · ${pedido.direccionOrigen} → ${pedido.direccionDestino}`;
  }

  async crearEnvio(): Promise<void> {
    if (this.envioForm.invalid || this.saving()) {
      this.envioForm.markAllAsTouched();
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.feedback.set('');

    const raw = this.envioForm.getRawValue();
    const request: EnvioRequestDto = {
      pedidoId: raw.pedidoId,
      repartidorId: raw.repartidorId,
      fechaEntregaEstimada: raw.fechaEntregaEstimada || null,
    };

    try {
      await firstValueFrom(this.bff.crearEnvio(request));
      this.envioForm.reset({ pedidoId: '', repartidorId: '', fechaEntregaEstimada: '' });
      this.feedback.set(`Pedido ${referenciaCorta(request.pedidoId)} asignado correctamente.`);
    } catch (causa) {
      this.error.set(this.mensajeDeFalloAlAsignar(causa));
    }

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  private async cargarUnaVez(): Promise<void> {
    if (this.destruido) {
      return;
    }

    this.loading.set(true);

    try {
      const [usuarios, pedidos, envios] = await Promise.all([
        firstValueFrom(this.bff.obtenerUsuarios()),
        firstValueFrom(this.bff.obtenerPedidos()),
        firstValueFrom(this.bff.obtenerEnvios()),
      ]);

      if (this.destruido) {
        return;
      }

      this.usuarios.set(usuarios);
      this.pedidos.set(pedidos);
      this.envios.set(enviosDesdeListado(pedidos, envios));
      this.errorCarga.set('');
      this.descartarSeleccionObsoleta();
    } catch {
      if (!this.destruido) {
        this.errorCarga.set('No pudimos cargar la información de la operación. Intenta nuevamente.');
      }
    } finally {
      if (!this.destruido) {
        this.loading.set(false);
      }
    }
  }

  private pedirEliminacion(pendiente: EliminacionPendiente): void {
    this.feedback.set('');
    this.error.set('');
    this.eliminacion.set(pendiente);
  }

  private eliminar(pendiente: EliminacionPendiente): Observable<void> {
    switch (pendiente.tipo) {
      case 'pedido':
        return this.bff.eliminarPedido(pendiente.id);
      case 'envio':
        return this.bff.eliminarEnvio(pendiente.id);
      case 'usuario':
        return this.bff.eliminarUsuario(pendiente.id);
    }
  }

  private mensajeDeFalloAlEliminar(causa: unknown): string {
    switch (codigoDeError(causa)) {
      case 'CONFLICTO':
        return 'No se puede eliminar en el estado actual o se trata de tu propio usuario. Actualizamos la información.';
      case 'ENVIO_NO_ELIMINABLE':
        return 'Solo se puede eliminar un envío pendiente o fallido. Actualizamos la información.';
      case 'NO_ENCONTRADO':
        return 'Ese registro ya no existe. Actualizamos la información.';
      default:
        return 'No pudimos completar la eliminación. Intenta nuevamente.';
    }
  }

  private mensajeDeFalloAlEditar(causa: unknown): string {
    switch (codigoDeError(causa)) {
      case 'CONFLICTO':
        return 'El pedido ya no está en estado Creado, por eso no se puede editar.';
      case 'NO_ENCONTRADO':
        return 'Ese pedido ya no existe. Actualizamos la información.';
      default:
        return 'No pudimos guardar los cambios. Revisa los datos e intenta nuevamente.';
    }
  }

  private mensajeDeFalloAlAsignar(causa: unknown): string {
    switch (codigoDeError(causa)) {
      case 'ENVIO_DUPLICADO':
        return 'Este pedido ya tiene un envío asignado.';
      case 'PEDIDO_NO_ASIGNABLE':
        return 'El pedido ya no está disponible para asignar.';
      default:
        return 'No pudimos asignar el envío. Intenta nuevamente.';
    }
  }

  private descartarSeleccionObsoleta(): void {
    const { pedidoId, repartidorId } = this.envioForm.getRawValue();

    if (pedidoId && !this.pedidosAsignables().some((pedido) => pedido.id === pedidoId)) {
      this.envioForm.controls.pedidoId.reset('');
    }

    if (repartidorId && !this.repartidores().some((repartidor) => repartidor.id === repartidorId)) {
      this.envioForm.controls.repartidorId.reset('');
    }
  }
}
