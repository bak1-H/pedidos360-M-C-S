import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { appSettings } from '../../core/config/app-settings';
import { BffService, RolUsuario, UsuarioCreadoDto, UsuarioDto } from '../../core/services/bff.service';
import { cargaEncolada } from '../../shared/carga-encolada';
import { codigoDeError } from '../../shared/errores';
import { fechaLegible } from '../../shared/referencia';

export const PATRON_ALIAS = /^[A-Za-z0-9]([A-Za-z0-9._-]{0,62}[A-Za-z0-9])?$/;

export const ROLES_USUARIO: { valor: RolUsuario; etiqueta: string }[] = [
  { valor: 'CLIENTE', etiqueta: 'Cliente' },
  { valor: 'REPARTIDOR', etiqueta: 'Repartidor' },
  { valor: 'ADMIN', etiqueta: 'Administrador' },
];

export const MOTIVO_SIN_ELIMINAR = 'Solo se pueden eliminar usuarios creados desde Pedidos360.';

export const MOTIVO_SIN_CAMBIAR_ROL = 'Solo se puede cambiar el rol de usuarios creados desde Pedidos360.';

@Component({
  selector: 'app-usuarios',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './usuarios.component.html',
})
export class UsuariosComponent {
  private readonly auth = inject(AuthService);
  private readonly bff = inject(BffService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private destruido = false;
  private temporizadorCopia: ReturnType<typeof setTimeout> | undefined;

  protected readonly dominio = appSettings.userDomain;
  protected readonly roles = ROLES_USUARIO;
  protected readonly motivoSinEliminar = MOTIVO_SIN_ELIMINAR;
  protected readonly motivoSinCambiarRol = MOTIVO_SIN_CAMBIAR_ROL;
  protected readonly fecha = fechaLegible;

  protected readonly usuarios = signal<UsuarioDto[]>([]);
  protected readonly loading = signal(false);
  protected readonly saving = signal(false);
  protected readonly errorCarga = signal('');
  protected readonly error = signal('');
  protected readonly feedback = signal('');
  protected readonly credenciales = signal<UsuarioCreadoDto | null>(null);
  protected readonly confirmando = signal<string | null>(null);
  protected readonly copiado = signal('');

  protected readonly usuarioForm = this.fb.nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(150)]],
    alias: ['', [Validators.required, Validators.pattern(PATRON_ALIAS)]],
    rol: ['CLIENTE' as RolUsuario, [Validators.required]],
  });

  private readonly aliasActual = signal('');

  protected readonly correoPrevisto = computed(() => {
    const alias = this.aliasActual().trim().toLowerCase();

    return `${alias || 'alias'}@${this.dominio}`;
  });

  readonly cargarDatos = cargaEncolada(() => this.cargarUnaVez());

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.destruido = true;
      clearTimeout(this.temporizadorCopia);
    });

    this.usuarioForm.controls.alias.valueChanges.subscribe((valor) => this.aliasActual.set(valor));

    effect(() => {
      const esAdmin = this.auth.isAuthenticated() && this.auth.hasAnyRole(['ADMIN']);

      untracked(() => {
        if (esAdmin) {
          void this.cargarDatos();
        } else {
          this.usuarios.set([]);
        }
      });
    });
  }

  protected etiquetaRol(rol: string): string {
    return ROLES_USUARIO.find((opcion) => opcion.valor === rol)?.etiqueta ?? rol;
  }

  protected invalido(control: { invalid: boolean; dirty: boolean; touched: boolean }): boolean {
    return control.invalid && (control.dirty || control.touched);
  }

  async crearUsuario(): Promise<void> {
    if (this.usuarioForm.invalid || this.saving()) {
      this.usuarioForm.markAllAsTouched();
      return;
    }

    this.saving.set(true);
    this.limpiarMensajes();

    const { nombre, alias, rol } = this.usuarioForm.getRawValue();

    try {
      const creado = await firstValueFrom(
        this.bff.crearUsuario({ nombre: nombre.trim(), alias: alias.trim(), rol }),
      );
      this.credenciales.set(creado);
      this.usuarioForm.reset({ nombre: '', alias: '', rol: 'CLIENTE' });
      this.aliasActual.set('');
    } catch (causa) {
      this.error.set(this.mensajeDeFallo(causa, 'crear'));
    }

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  descartarCredenciales(): void {
    this.credenciales.set(null);
  }

  async cambiarRol(usuario: UsuarioDto, selector: HTMLSelectElement): Promise<void> {
    const rol = selector.value as RolUsuario;

    if (!this.puedeEliminar(usuario) || rol === usuario.rol || this.saving()) {
      selector.value = usuario.rol;
      return;
    }

    this.saving.set(true);
    this.limpiarMensajes();

    try {
      await firstValueFrom(this.bff.cambiarRolUsuario(usuario.id, rol));
      this.feedback.set(`Ahora ${usuario.nombre} tiene el rol ${this.etiquetaRol(rol)}.`);
    } catch (causa) {
      selector.value = usuario.rol;
      this.error.set(this.mensajeDeFallo(causa, 'rol'));
    }

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  puedeEliminar(usuario: UsuarioDto): boolean {
    return usuario.creadoPorApp === true;
  }

  pedirEliminar(usuario: UsuarioDto): void {
    if (!this.puedeEliminar(usuario) || this.saving()) {
      return;
    }

    this.limpiarMensajes();
    this.confirmando.set(usuario.id);
  }

  cancelarEliminar(): void {
    this.confirmando.set(null);
  }

  async confirmarEliminar(usuario: UsuarioDto): Promise<void> {
    if (this.confirmando() !== usuario.id || this.saving()) {
      return;
    }

    this.saving.set(true);
    this.limpiarMensajes();

    try {
      await firstValueFrom(this.bff.eliminarUsuario(usuario.id));
      this.feedback.set(`Se eliminó a ${usuario.nombre}.`);
    } catch (causa) {
      this.error.set(this.mensajeDeFallo(causa, 'eliminar'));
    }

    this.confirmando.set(null);

    try {
      await this.cargarDatos();
    } finally {
      this.saving.set(false);
    }
  }

  async copiar(texto: string, etiqueta: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(texto);
      this.copiado.set(`Copiado al portapapeles: ${etiqueta.toLowerCase()}.`);
    } catch {
      this.copiado.set(`No pudimos copiar ${etiqueta.toLowerCase()}. Selecciona el texto y cópialo a mano.`);
    }

    clearTimeout(this.temporizadorCopia);
    this.temporizadorCopia = setTimeout(() => this.copiado.set(''), 3000);
  }

  private limpiarMensajes(): void {
    this.error.set('');
    this.feedback.set('');
  }

  private async cargarUnaVez(): Promise<void> {
    if (this.destruido) {
      return;
    }

    this.loading.set(true);

    try {
      const usuarios = await firstValueFrom(this.bff.obtenerUsuarios());

      if (this.destruido) {
        return;
      }

      this.usuarios.set(usuarios);
      this.errorCarga.set('');
    } catch {
      if (!this.destruido) {
        this.errorCarga.set('No pudimos cargar los usuarios. Intenta nuevamente.');
      }
    } finally {
      if (!this.destruido) {
        this.loading.set(false);
      }
    }
  }

  private mensajeDeFallo(causa: unknown, accion: 'crear' | 'rol' | 'eliminar'): string {
    switch (codigoDeError(causa)) {
      case 'USUARIO_DUPLICADO':
        return 'Ya existe un usuario con ese alias. Elige otro.';
      case 'GRAPH_NO_CONFIGURADO':
        return 'La integración con Microsoft Entra ID no está configurada en este entorno.';
      case 'GRAPH_ERROR':
        return 'Microsoft Entra ID rechazó la operación. Intenta nuevamente en unos minutos.';
      case 'USUARIO_NO_ELIMINABLE':
        return MOTIVO_SIN_ELIMINAR;
      case 'USUARIO_NO_MODIFICABLE':
        return MOTIVO_SIN_CAMBIAR_ROL;
      case 'CONFLICTO':
        return 'No puedes cambiar el rol ni eliminar tu propio usuario.';
      case 'NO_ENCONTRADO':
        return 'Ese usuario ya no existe. Actualizamos la lista.';
      default:
        return accion === 'crear'
          ? 'No pudimos crear el usuario. Revisa los datos e intenta nuevamente.'
          : accion === 'rol'
            ? 'No pudimos cambiar el rol. Intenta nuevamente.'
            : 'No pudimos eliminar el usuario. Intenta nuevamente.';
    }
  }
}
