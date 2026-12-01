import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import {
  BffService,
  CambioEstadoEnvioDto,
  EnvioResponseDto,
  PedidoConTrackingResponse,
} from '../../core/services/bff.service';
import { cargaEncolada } from '../../shared/carga-encolada';
import { codigoDeError } from '../../shared/errores';
import { MapaEntregaComponent } from '../../shared/mapa-entrega/mapa-entrega.component';
import { etiquetaEstado, referenciaCorta } from '../../shared/referencia';
import { envioFinalizado, transicionesPermitidas } from '../../shared/seguimiento';

const TIPOS_DE_PAQUETE: Record<string, string> = {
  DOCUMENTO: 'Documento',
  CAJA: 'Caja',
  FRAGIL: 'Paquete frágil',
};

function prioridad(estado: string): number {
  if (estado === 'EN_TRANSITO') {
    return 0;
  }

  return envioFinalizado(estado) ? 2 : 1;
}

@Component({
  selector: 'app-envios',
  standalone: true,
  imports: [ReactiveFormsModule, NgTemplateOutlet, MapaEntregaComponent],
  templateUrl: './envios.component.html',
  styleUrl: './envios.component.scss',
})
export class EnviosComponent {
  private readonly auth = inject(AuthService);
  private readonly bff = inject(BffService);
  private readonly fb = inject(FormBuilder);

  protected readonly envios = signal<EnvioResponseDto[]>([]);
  protected readonly envioSeleccionado = signal<EnvioResponseDto | null>(null);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly feedback = signal('');
  protected readonly error = signal('');
  protected readonly errorCarga = signal('');

  protected readonly puedeVerSusEnvios = () => this.auth.hasAnyRole(['REPARTIDOR']);

  protected readonly pedidos = signal<Record<string, PedidoConTrackingResponse['pedido']>>({});
  protected readonly pidiendoMotivo = signal(false);
  protected readonly detalleAbierto = signal<string | null>(null);

  protected readonly enviosOrdenados = computed(() =>
    [...this.envios()].sort((a, b) => prioridad(a.estadoEnvio) - prioridad(b.estadoEnvio)),
  );

  protected readonly actual = computed(() => {
    const primero = this.enviosOrdenados()[0];

    return primero && !envioFinalizado(primero.estadoEnvio) ? primero : null;
  });

  protected readonly siguientes = computed(() =>
    this.enviosOrdenados().filter((envio) => !envioFinalizado(envio.estadoEnvio) && envio !== this.actual()),
  );

  protected readonly terminados = computed(() =>
    this.enviosOrdenados().filter((envio) => envioFinalizado(envio.estadoEnvio)),
  );

  protected readonly numeroDeParada = computed(() => this.terminados().length + 1);

  protected readonly cambioEstadoForm = this.fb.nonNullable.group({
    estadoEnvio: ['', [Validators.required]],
    descripcionEvento: ['', [Validators.required, Validators.minLength(4)]],
  });

  protected readonly referencia = referenciaCorta;

  readonly cargarEnvios = cargaEncolada(() => this.cargarUnaVez());

  constructor() {
    effect(() => {
      const habilitado = this.auth.isAuthenticated() && this.puedeVerSusEnvios();

      untracked(() => {
        if (habilitado) {
          void this.cargarEnvios();
        } else {
          this.envios.set([]);
        }
      });
    });
  }

  async registrar(estado: CambioEstadoEnvioDto['estadoEnvio'], descripcionEvento: string): Promise<void> {
    if (!this.prepararCambio(estado, descripcionEvento)) {
      return;
    }

    await this.guardarEstado();
  }

  pedirMotivo(): void {
    this.prepararCambio('FALLIDO', '');
    this.pidiendoMotivo.set(this.envioSeleccionado() !== null);
  }

  cancelarSeleccion(): void {
    this.envioSeleccionado.set(null);
    this.pidiendoMotivo.set(false);
    this.feedback.set('');
  }

  protected alternarDetalle(envio: EnvioResponseDto): void {
    this.detalleAbierto.update((abierto) => (abierto === envio.id ? null : envio.id));
  }

  protected enlaceTelefono(telefono: string): string {
    return `tel:${telefono.replace(/\s/g, '')}`;
  }

  protected direccion(envio: EnvioResponseDto): string {
    return this.pedidos()[envio.pedidoId]?.direccionDestino ?? `Pedido ${referenciaCorta(envio.pedidoId)}`;
  }

  protected paquete(envio: EnvioResponseDto): string {
    const paquete = this.pedidos()[envio.pedidoId]?.paquete;

    if (!paquete) {
      return '';
    }

    const peso = paquete.pesoKg.toLocaleString('es-CL');

    return `${TIPOS_DE_PAQUETE[paquete.tipo] ?? 'Paquete'} de ${peso} kg`;
  }

  async guardarEstado(): Promise<void> {
    const envio = this.envioSeleccionado();

    if (!envio || this.cambioEstadoForm.invalid || this.saving()) {
      this.cambioEstadoForm.markAllAsTouched();
      return;
    }

    const raw = this.cambioEstadoForm.getRawValue();

    if (!transicionesPermitidas(envio.estadoEnvio).includes(raw.estadoEnvio as CambioEstadoEnvioDto['estadoEnvio'])) {
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.feedback.set('');
    const request: CambioEstadoEnvioDto = {
      estadoEnvio: raw.estadoEnvio as CambioEstadoEnvioDto['estadoEnvio'],
      descripcionEvento: raw.descripcionEvento,
    };

    try {
      await firstValueFrom(this.bff.cambiarEstadoEnvio(envio.id, request));
      this.feedback.set(`Envío ${referenciaCorta(envio.id)} actualizado a ${etiquetaEstado(request.estadoEnvio)}.`);
    } catch (causa) {
      this.error.set(this.mensajeDeFalloAlActualizar(causa));
    }

    this.envioSeleccionado.set(null);
    this.pidiendoMotivo.set(false);

    try {
      await this.cargarEnvios();
    } finally {
      this.saving.set(false);
    }
  }

  private async cargarUnaVez(): Promise<void> {
    this.loading.set(true);

    try {
      const envios = await firstValueFrom(this.bff.obtenerMisEnvios());
      this.envios.set(envios);
      this.errorCarga.set('');
      await this.cargarPedidos(envios);
    } catch {
      this.errorCarga.set('No pudimos cargar tus envíos asignados. Intenta nuevamente.');
    } finally {
      this.loading.set(false);
    }
  }

  private async cargarPedidos(envios: EnvioResponseDto[]): Promise<void> {
    const resultados = await Promise.allSettled(
      envios.map(async (envio) => (await firstValueFrom(this.bff.obtenerPedido(envio.pedidoId))).pedido),
    );
    const cargados: Record<string, PedidoConTrackingResponse['pedido']> = {};

    resultados.forEach((resultado) => {
      if (resultado.status === 'fulfilled') {
        cargados[resultado.value.id] = resultado.value;
      }
    });

    this.pedidos.set(cargados);
  }

  private prepararCambio(estado: CambioEstadoEnvioDto['estadoEnvio'], descripcionEvento: string): boolean {
    const envio = this.actual();

    if (!envio || this.saving() || !transicionesPermitidas(envio.estadoEnvio).includes(estado)) {
      return false;
    }

    this.envioSeleccionado.set(envio);
    this.feedback.set('');
    this.error.set('');
    this.cambioEstadoForm.reset({ estadoEnvio: estado, descripcionEvento });

    return true;
  }

  private mensajeDeFalloAlActualizar(causa: unknown): string {
    switch (codigoDeError(causa)) {
      case 'TRANSICION_INVALIDA':
        return 'El envío ya cambió de estado; se actualizó la lista.';
      case 'SIN_PERMISO':
        return 'Este envío ya no está asignado a ti. Actualizamos tu lista.';
      case 'NO_ENCONTRADO':
        return 'No encontramos ese envío. Actualizamos tu lista.';
      default:
        return 'No pudimos actualizar el envío. Intenta nuevamente; revisamos tu lista para mostrar su estado actual.';
    }
  }
}
