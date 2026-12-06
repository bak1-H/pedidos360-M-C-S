import { KeyValuePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, firstValueFrom } from 'rxjs';
import {
  Cluster,
  DESTINOS_OFFSETS,
  GrupoDetalle,
  GrupoResumen,
  LIMITES_MENSAJES,
  MensajeKafka,
  PATRON_NOMBRE_KAFKA,
  TopicoDetalle,
  TopicoResumen,
} from './kafka-admin.models';
import { acortarClave, acortarHeader, formatearValor, motivoDlt, resumirValor } from './kafka-admin.mensajes';
import { KafkaAdminService } from './kafka-admin.service';

const MENSAJE_NOMBRE = 'Solo admite letras, números, punto, guion y guion bajo (máximo 249).';

const vacioAIndefinido = (valor: string): string | undefined => valor.trim() || undefined;

@Component({
  selector: 'app-kafka-admin',
  standalone: true,
  imports: [ReactiveFormsModule, KeyValuePipe],
  templateUrl: './kafka-admin.component.html',
})
export class KafkaAdminComponent {
  private readonly servicio = inject(KafkaAdminService);
  private readonly fb = inject(FormBuilder);

  protected readonly destinosOffsets = DESTINOS_OFFSETS;
  protected readonly mensajeNombre = MENSAJE_NOMBRE;

  protected readonly cargando = signal(false);
  protected readonly ocupado = signal(false);
  protected readonly exito = signal('');
  protected readonly error = signal('');
  protected readonly cluster = signal<Cluster | null>(null);
  protected readonly topicos = signal<TopicoResumen[]>([]);
  protected readonly grupos = signal<GrupoResumen[]>([]);
  protected readonly topicoActivo = signal<TopicoDetalle | null>(null);
  protected readonly grupoActivo = signal<GrupoDetalle | null>(null);
  protected readonly topicoPorEliminar = signal('');

  protected readonly limitesMensajes = LIMITES_MENSAJES;
  protected readonly mensajesTopico = signal('');
  protected readonly mensajes = signal<MensajeKafka[]>([]);
  protected readonly limiteMensajes = signal<number>(10);
  protected readonly cargandoMensajes = signal(false);
  protected readonly errorMensajes = signal('');
  protected readonly jsonFormateado = signal(false);

  protected readonly crearTopicoForm = this.fb.nonNullable.group({
    nombre: ['', [Validators.required, Validators.pattern(PATRON_NOMBRE_KAFKA)]],
    particiones: [1, [Validators.required, Validators.min(1)]],
    replicas: [1, [Validators.required, Validators.min(1)]],
  });

  protected readonly configuracionForm = this.fb.nonNullable.group({
    clave: ['', [Validators.required]],
    valor: [''],
  });

  protected readonly particionesForm = this.fb.nonNullable.group({
    total: [1, [Validators.required, Validators.min(1)]],
  });

  protected readonly resetForm = this.fb.nonNullable.group({
    destino: ['earliest' as (typeof DESTINOS_OFFSETS)[number], [Validators.required]],
    topico: ['', [Validators.pattern(PATRON_NOMBRE_KAFKA)]],
  });

  constructor() {
    void this.cargarTodo();
  }

  protected invalido(control: AbstractControl): boolean {
    return control.invalid && (control.dirty || control.touched);
  }

  protected async cargarTodo(): Promise<void> {
    this.cargando.set(true);
    this.error.set('');

    try {
      const [cluster, topicos, grupos] = await Promise.all([
        firstValueFrom(this.servicio.describirCluster()),
        firstValueFrom(this.servicio.listarTopicos()),
        firstValueFrom(this.servicio.listarGrupos()),
      ]);
      this.cluster.set(cluster);
      this.topicos.set(topicos);
      this.grupos.set(grupos);
    } catch (fallo) {
      this.error.set(this.mensajeDeError(fallo));
    } finally {
      this.cargando.set(false);
    }
  }

  protected verTopico(nombre: string): Promise<void> {
    return this.ejecutar(null, () => this.servicio.obtenerTopico(nombre), (detalle) => {
      this.mostrarTopico(detalle);
      return '';
    });
  }

  protected crearTopico(): Promise<void> {
    const valores = this.crearTopicoForm.getRawValue();

    return this.ejecutar(
      this.crearTopicoForm,
      () => this.servicio.crearTopico(valores),
      () => `Tópico ${valores.nombre} creado.`,
      true,
    );
  }

  protected verMensajes(nombre: string): Promise<void> {
    this.mensajesTopico.set(nombre);
    this.mensajes.set([]);

    return this.cargarMensajes();
  }

  protected recargarMensajes(): Promise<void> {
    return this.cargarMensajes();
  }

  protected cambiarLimiteMensajes(valor: string): Promise<void> {
    this.limiteMensajes.set(Number(valor));

    return this.cargarMensajes();
  }

  protected alternarJson(): void {
    this.jsonFormateado.update((activo) => !activo);
  }

  protected cerrarMensajes(): void {
    this.mensajesTopico.set('');
    this.mensajes.set([]);
    this.errorMensajes.set('');
  }

  protected valorMostrado(mensaje: MensajeKafka): string {
    return formatearValor(mensaje.valor, this.jsonFormateado());
  }

  protected resumenMensaje(mensaje: MensajeKafka): string {
    return resumirValor(mensaje.valor);
  }

  protected claveCorta(mensaje: MensajeKafka): string {
    return acortarClave(mensaje.clave);
  }

  protected motivoMensaje(mensaje: MensajeKafka): string | null {
    return motivoDlt(mensaje.headers);
  }

  protected headerCorto(valor: string | null): string {
    return acortarHeader(valor);
  }

  protected fechaMensaje(valor: string): string {
    const fecha = new Date(valor);

    return Number.isNaN(fecha.getTime()) ? valor : fecha.toLocaleString('es-CL', { hour12: false });
  }

  protected pedirEliminar(nombre: string): void {
    this.topicoPorEliminar.set(nombre);
  }

  protected cancelarEliminar(): void {
    this.topicoPorEliminar.set('');
  }

  protected eliminarTopico(): Promise<void> {
    const nombre = this.topicoPorEliminar();

    return this.ejecutar(
      null,
      () => this.servicio.eliminarTopico(nombre),
      () => {
        this.topicoPorEliminar.set('');
        if (this.topicoActivo()?.nombre === nombre) {
          this.topicoActivo.set(null);
        }
        return `Tópico ${nombre} eliminado.`;
      },
      true,
    );
  }

  protected aplicarConfiguracion(): Promise<void> {
    const { clave, valor } = this.configuracionForm.getRawValue();
    const nombre = this.topicoActivo()?.nombre ?? '';

    return this.ejecutar(
      this.configuracionForm,
      () => this.servicio.cambiarConfiguracion(nombre, { establecer: { [clave.trim()]: valor } }),
      (detalle) => {
        this.mostrarTopico(detalle);
        return `Configuración ${clave.trim()} actualizada.`;
      },
    );
  }

  protected quitarConfiguracion(): Promise<void> {
    const { clave } = this.configuracionForm.getRawValue();
    const nombre = this.topicoActivo()?.nombre ?? '';

    return this.ejecutar(
      this.configuracionForm,
      () => this.servicio.cambiarConfiguracion(nombre, { eliminar: [clave.trim()] }),
      (detalle) => {
        this.mostrarTopico(detalle);
        return `Configuración ${clave.trim()} restablecida.`;
      },
    );
  }

  protected aumentarParticiones(): Promise<void> {
    const { total } = this.particionesForm.getRawValue();
    const nombre = this.topicoActivo()?.nombre ?? '';

    return this.ejecutar(
      this.particionesForm,
      () => this.servicio.aumentarParticiones(nombre, { total }),
      (detalle) => {
        this.mostrarTopico(detalle);
        return `Tópico ${nombre} ahora tiene ${total} particiones.`;
      },
      true,
    );
  }

  protected verGrupo(id: string): Promise<void> {
    return this.ejecutar(null, () => this.servicio.obtenerGrupo(id), (detalle) => {
      this.grupoActivo.set(detalle);
      return '';
    });
  }

  protected async resetearOffsets(): Promise<void> {
    const valores = this.resetForm.getRawValue();
    const id = this.grupoActivo()?.id ?? '';

    await this.ejecutar(
      this.resetForm,
      () => this.servicio.resetearOffsets(id, { destino: valores.destino, topico: vacioAIndefinido(valores.topico) }),
      (offsets) => `Offsets de ${id} reiniciados en ${offsets.length} particiones.`,
    );

    if (this.exito()) {
      const mensaje = this.exito();
      await this.verGrupo(id);
      this.exito.set(mensaje);
    }
  }

  private async cargarMensajes(): Promise<void> {
    const nombre = this.mensajesTopico();

    if (!nombre) {
      return;
    }

    this.cargandoMensajes.set(true);
    this.errorMensajes.set('');

    try {
      const recibidos = await firstValueFrom(this.servicio.obtenerMensajes(nombre, this.limiteMensajes()));

      if (this.mensajesTopico() === nombre) {
        this.mensajes.set(recibidos);
      }
    } catch (fallo) {
      if (this.mensajesTopico() === nombre) {
        this.errorMensajes.set(this.mensajeDeError(fallo));
      }
    } finally {
      this.cargandoMensajes.set(false);
    }
  }

  protected claseEstadoGrupo(estado: string): string {
    switch (estado) {
      case 'Stable':
        return 'badge-success';
      case 'Dead':
        return 'badge-error';
      case 'Empty':
        return '';
      default:
        return 'badge-warning';
    }
  }

  private mostrarTopico(detalle: TopicoDetalle): void {
    this.topicoActivo.set(detalle);
    this.particionesForm.setValue({ total: detalle.particiones.length });
  }

  private async ejecutar<T>(
    formulario: FormGroup | null,
    accion: () => Observable<T>,
    alExito: (respuesta: T) => string,
    recargar = false,
  ): Promise<void> {
    this.exito.set('');
    this.error.set('');

    if (formulario?.invalid) {
      formulario.markAllAsTouched();
      return;
    }

    this.ocupado.set(true);

    try {
      this.exito.set(alExito(await firstValueFrom(accion())));
      if (recargar) {
        this.topicos.set(await firstValueFrom(this.servicio.listarTopicos()));
      }
    } catch (fallo) {
      this.error.set(this.mensajeDeError(fallo));
    } finally {
      this.ocupado.set(false);
    }
  }

  private mensajeDeError(fallo: unknown): string {
    if (fallo instanceof HttpErrorResponse) {
      const mensaje = fallo.error?.mensaje ?? fallo.error?.message;

      if (typeof mensaje === 'string' && mensaje) {
        return mensaje;
      }

      if (fallo.status === 403) {
        return 'No tienes permiso para administrar Kafka. Se requiere el rol ADMIN.';
      }
    }

    return 'No pudimos completar la operación. Revisa tu conexión e intenta nuevamente.';
  }
}
