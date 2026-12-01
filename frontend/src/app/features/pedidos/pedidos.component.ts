import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import {
  BffService,
  CrearPedidoRequest,
  EventoEnvioDto,
  PedidoConTrackingResponse,
  PedidoResponseDto,
} from '../../core/services/bff.service';
import { AutocompletarDireccionComponent, Coordenadas } from '../../shared/autocompletar-direccion/autocompletar-direccion.component';
import { cargaEncolada } from '../../shared/carga-encolada';
import { PATRON_TELEFONO } from '../../shared/contacto';
import { MapaEntregaComponent } from '../../shared/mapa-entrega/mapa-entrega.component';
import { etiquetaEstado, fechaLegible, referenciaCorta } from '../../shared/referencia';
import {
  EnviosCargados,
  EnviosPorPedido,
  cargarEnviosPorPedido,
  enviosDesdeListado,
  estadoEfectivo,
} from '../../shared/seguimiento';

interface Parada {
  clase: 'hecha' | 'actual' | 'fallida' | 'pendiente';
  nombre: string;
  detalle: string;
}

@Component({
  selector: 'app-pedidos',
  standalone: true,
  imports: [ReactiveFormsModule, MapaEntregaComponent, AutocompletarDireccionComponent],
  templateUrl: './pedidos.component.html',
  styleUrl: './pedidos.component.scss',
})
export class PedidosComponent {
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);
  private destruido = false;
  private readonly bff = inject(BffService);
  private readonly fb = inject(FormBuilder);

  protected readonly pedidos = signal<PedidoResponseDto[]>([]);
  protected readonly selectedPedido = signal<PedidoConTrackingResponse | null>(null);
  protected readonly envios = signal<EnviosPorPedido>({});
  protected readonly loading = signal(false);
  protected readonly cargandoDetalle = signal(false);
  protected readonly submitting = signal(false);
  protected readonly feedback = signal('');
  protected readonly error = signal('');
  protected readonly errorCarga = signal('');
  protected readonly paso = signal<1 | 2>(1);
  protected readonly activoDetalle = signal<PedidoConTrackingResponse | null>(null);
  protected readonly coordenadasOrigen = signal<Coordenadas | null>(null);
  protected readonly coordenadasDestino = signal<Coordenadas | null>(null);

  protected readonly barras = [3, 1, 2, 1, 4, 1, 1, 2, 3, 1, 2, 2, 1, 4, 1, 2, 1, 1, 3, 2, 1, 2, 4, 1, 1, 3, 1, 2, 2, 1, 3, 1, 1, 4, 2, 1, 2, 1, 3, 1];

  protected readonly activo = computed(() => {
    const prioridad = ['EN_TRANSITO', 'DESPACHADO', 'ASIGNADO', 'CREADO'];
    const lista = this.pedidos();

    for (const estado of prioridad) {
      const encontrado = lista.find((pedido) => this.estadoDe(pedido) === estado);

      if (encontrado) {
        return encontrado;
      }
    }

    return null;
  });

  protected readonly titular = computed(() => {
    const pedido = this.activo();

    if (!pedido) {
      return '¿Qué quieres enviar hoy?';
    }

    switch (this.estadoDe(pedido)) {
      case 'EN_TRANSITO':
        return `Tu pedido va en camino a ${pedido.direccionDestino}`;
      case 'CREADO':
        return `Recibimos tu pedido para ${pedido.direccionDestino}`;
      default:
        return `Tu pedido ya tiene repartidor para ${pedido.direccionDestino}`;
    }
  });

  protected readonly isAdmin = () => this.auth.hasAnyRole(['ADMIN']);
  protected readonly puedeCrear = () => this.auth.hasAnyRole(['CLIENTE']);

  protected readonly enCamino = computed(() => this.contar('EN_TRANSITO'));
  protected readonly entregados = computed(() => this.contar('ENTREGADO'));
  protected readonly fallidos = computed(() => this.contar('FALLIDO'));
  protected readonly otros = computed(
    () => this.pedidos().length - this.enCamino() - this.entregados() - this.fallidos(),
  );

  protected readonly tiposPaquete = [
    { valor: 'DOCUMENTO', etiqueta: 'Documento' },
    { valor: 'CAJA', etiqueta: 'Caja' },
    { valor: 'FRAGIL', etiqueta: 'Frágil' },
  ];

  protected readonly pedidoForm = this.fb.nonNullable.group({
    direccionOrigen: ['', [Validators.required, Validators.minLength(5)]],
    direccionDestino: ['', [Validators.required, Validators.minLength(5)]],
    descripcion: ['', [Validators.required, Validators.minLength(3)]],
    destinatarioNombre: ['', [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)]],
    destinatarioTelefono: ['', [Validators.required, Validators.pattern(PATRON_TELEFONO)]],
    indicacionesEntrega: ['', [Validators.maxLength(200)]],
    cantidad: [1, [Validators.required, Validators.min(1)]],
    valorDeclarado: [15000, [Validators.required, Validators.min(0)]],
    pesoKg: [1, [Validators.required, Validators.min(0.1)]],
    alturaCm: [10, [Validators.required, Validators.min(1)]],
    anchoCm: [10, [Validators.required, Validators.min(1)]],
    largoCm: [10, [Validators.required, Validators.min(1)]],
    tipoPaquete: ['CAJA', [Validators.required]],
  });

  protected readonly referencia = referenciaCorta;
  protected readonly fecha = fechaLegible;
  protected readonly estadoLegible = etiquetaEstado;
  protected readonly estadoEfectivo = estadoEfectivo;

  readonly cargarPedidos = cargaEncolada(() => this.cargarUnaVez());

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.destruido = true;
    });

    effect(() => {
      const authenticated = this.auth.isAuthenticated();

      untracked(() => {
        if (authenticated) {
          void this.cargarPedidos();
        } else {
          this.pedidos.set([]);
          this.envios.set({});
          this.selectedPedido.set(null);
        }
      });
    });
  }

  estadoDe(pedido: PedidoResponseDto): string {
    return estadoEfectivo(pedido, this.envios()[pedido.id]);
  }

  continuar(): void {
    const campos = [
      'tipoPaquete',
      'direccionOrigen',
      'direccionDestino',
      'destinatarioNombre',
      'destinatarioTelefono',
      'indicacionesEntrega',
      'descripcion',
    ] as const;
    campos.forEach((campo) => this.pedidoForm.controls[campo].markAsTouched());

    if (campos.some((campo) => this.pedidoForm.controls[campo].invalid)) {
      return;
    }

    this.paso.set(2);
  }

  volver(): void {
    this.paso.set(1);
  }

  invalido(
    campo:
      | 'direccionOrigen'
      | 'direccionDestino'
      | 'descripcion'
      | 'destinatarioNombre'
      | 'destinatarioTelefono'
      | 'indicacionesEntrega',
  ): boolean {
    const control = this.pedidoForm.controls[campo];
    return control.touched && control.invalid;
  }

  paradas(estado: string, detalle: PedidoConTrackingResponse | null): Parada[] {
    const nivel: Record<string, number> = { CREADO: 0, ASIGNADO: 1, DESPACHADO: 1, EN_TRANSITO: 2, ENTREGADO: 3, FALLIDO: 3 };

    if (estado === 'CANCELADO') {
      return [
        { clase: 'hecha', nombre: 'Recibido', detalle: detalle ? fechaLegible(detalle.pedido.fechaCreacion, '') : '' },
        { clase: 'fallida', nombre: 'Pedido cancelado', detalle: '' },
      ];
    }

    const actual = nivel[estado] ?? 0;
    const nombres = [
      'Recibido',
      'Repartidor asignado',
      'En camino',
      estado === 'FALLIDO' ? 'No se pudo entregar' : 'Entregado',
    ];
    const detalles = [
      detalle ? fechaLegible(detalle.pedido.fechaCreacion, '') : '',
      detalle?.envio ? fechaLegible(detalle.envio.fechaAsignacion, '') : '',
      '',
      '',
    ];

    return nombres.map((nombre, indice) => {
      let clase: Parada['clase'] = 'pendiente';

      if (indice < actual || (indice === actual && estado === 'ENTREGADO')) {
        clase = 'hecha';
      } else if (indice === actual) {
        clase = estado === 'FALLIDO' ? 'fallida' : 'actual';
      }

      return { clase, nombre, detalle: detalles[indice] };
    });
  }

  claseFila(estado: string): string {
    switch (estado) {
      case 'ENTREGADO':
        return 'fila-estado--ok';
      case 'FALLIDO':
      case 'CANCELADO':
        return 'fila-estado--fail';
      case 'CREADO':
        return '';
      default:
        return 'fila-estado--curso';
    }
  }

  fechaCorta(valor: string | undefined): string {
    const fecha = valor ? new Date(valor) : null;

    if (!fecha || Number.isNaN(fecha.getTime())) {
      return '';
    }

    return fecha.toLocaleDateString('es-CL', { day: 'numeric', month: 'short' }).replace('.', '');
  }

  frase(pedido: PedidoResponseDto): string {
    const estado = etiquetaEstado(this.estadoDe(pedido));
    const fecha = this.fechaCorta(pedido.fechaCreacion);

    return fecha ? `${estado}, pedido del ${fecha}` : estado;
  }

  etiquetaTipo(tipo: string): string {
    return this.tiposPaquete.find((item) => item.valor === tipo)?.etiqueta ?? tipo;
  }

  async crearPedido(): Promise<void> {
    if (this.paso() === 1) {
      this.continuar();
      return;
    }

    if (this.pedidoForm.invalid || this.submitting()) {
      this.pedidoForm.markAllAsTouched();
      return;
    }

    this.submitting.set(true);
    this.feedback.set('');
    this.error.set('');

    const raw = this.pedidoForm.getRawValue();
    const request: CrearPedidoRequest = {
      direccionOrigen: raw.direccionOrigen,
      direccionDestino: raw.direccionDestino,
      destinatarioNombre: raw.destinatarioNombre.trim(),
      destinatarioTelefono: raw.destinatarioTelefono.trim(),
      indicacionesEntrega: raw.indicacionesEntrega.trim() || null,
      detalles: [
        {
          descripcion: raw.descripcion,
          cantidad: raw.cantidad,
          valorDeclarado: raw.valorDeclarado,
        },
      ],
      paquete: {
        pesoKg: raw.pesoKg,
        alturaCm: raw.alturaCm,
        anchoCm: raw.anchoCm,
        largoCm: raw.largoCm,
        tipo: raw.tipoPaquete as CrearPedidoRequest['paquete']['tipo'],
      },
      latitudOrigen: this.coordenadasOrigen()?.latitud ?? null,
      longitudOrigen: this.coordenadasOrigen()?.longitud ?? null,
      latitudDestino: this.coordenadasDestino()?.latitud ?? null,
      longitudDestino: this.coordenadasDestino()?.longitud ?? null,
    };

    try {
      await firstValueFrom(this.bff.crearPedido(request));
      this.pedidoForm.reset({
        direccionOrigen: '',
        direccionDestino: '',
        descripcion: '',
        destinatarioNombre: '',
        destinatarioTelefono: '',
        indicacionesEntrega: '',
        cantidad: 1,
        valorDeclarado: 15000,
        pesoKg: 1,
        alturaCm: 10,
        anchoCm: 10,
        largoCm: 10,
        tipoPaquete: 'CAJA',
      });
      this.coordenadasOrigen.set(null);
      this.coordenadasDestino.set(null);
      this.paso.set(1);
      this.feedback.set('Pedido creado. Ya puedes seguir su estado en la lista.');
      await this.cargarPedidos();
    } catch {
      this.error.set('No pudimos crear el pedido. Revisa los datos e intenta de nuevo.');
    } finally {
      this.submitting.set(false);
    }
  }

  async verDetalle(id: string): Promise<void> {
    if (this.cargandoDetalle()) {
      return;
    }

    this.cargandoDetalle.set(true);
    this.error.set('');

    try {
      this.selectedPedido.set(await firstValueFrom(this.bff.obtenerPedido(id)));
    } catch {
      this.error.set('No pudimos cargar el seguimiento de este pedido.');
    } finally {
      this.cargandoDetalle.set(false);
    }
  }

  historialDe(detalle: PedidoConTrackingResponse): EventoEnvioDto[] {
    return detalle.envio?.historial ?? [];
  }

  cerrarDetalle(): void {
    this.selectedPedido.set(null);
  }

  private async cargarUnaVez(): Promise<void> {
    if (this.destruido) {
      return;
    }

    this.loading.set(true);

    try {
      const { pedidos, seguimiento } = await this.obtenerPedidosConEnvios();

      if (this.destruido) {
        return;
      }

      this.pedidos.set(pedidos);
      this.envios.set(seguimiento.envios);
      this.errorCarga.set(
        seguimiento.sinVerificar.length
          ? 'No pudimos verificar el envío de algunos pedidos; se muestra su estado registrado. Actualiza para volver a intentarlo.'
          : '',
      );
      await this.refrescarDetalleAbierto();
      await this.cargarDetalleActivo();
    } catch {
      if (!this.destruido) {
        this.errorCarga.set('No pudimos cargar tus pedidos. Intenta nuevamente.');
      }
    } finally {
      if (!this.destruido) {
        this.loading.set(false);
      }
    }
  }

  private async obtenerPedidosConEnvios(): Promise<{ pedidos: PedidoResponseDto[]; seguimiento: EnviosCargados }> {
    if (this.isAdmin()) {
      const [pedidos, envios] = await Promise.all([
        firstValueFrom(this.bff.obtenerPedidos()),
        firstValueFrom(this.bff.obtenerEnvios()),
      ]);

      return { pedidos, seguimiento: { envios: enviosDesdeListado(pedidos, envios), sinVerificar: [] } };
    }

    const pedidos = await firstValueFrom(this.bff.obtenerMisPedidos());

    return { pedidos, seguimiento: await cargarEnviosPorPedido(this.bff, pedidos, () => this.destruido) };
  }

  private async cargarDetalleActivo(): Promise<void> {
    const pedido = this.activo();

    if (this.isAdmin() || !pedido || this.destruido) {
      this.activoDetalle.set(null);
      return;
    }

    try {
      const detalle = await firstValueFrom(this.bff.obtenerPedido(pedido.id));

      if (!this.destruido) {
        this.activoDetalle.set(detalle);
      }
    } catch {
      if (!this.destruido) {
        this.activoDetalle.set(null);
      }
    }
  }

  private contar(estado: string): number {
    return this.pedidos().filter((pedido) => this.estadoDe(pedido) === estado).length;
  }

  private async refrescarDetalleAbierto(): Promise<void> {
    const abierto = this.selectedPedido();

    if (!abierto) {
      return;
    }

    try {
      const actualizado = await firstValueFrom(this.bff.obtenerPedido(abierto.pedido.id));

      if (!this.destruido) {
        this.selectedPedido.set(actualizado);
      }
    } catch {
      if (!this.destruido) {
        this.selectedPedido.set(null);
      }
    }
  }
}
