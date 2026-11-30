import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { appSettings } from '../../core/config/app-settings';
import { BffService, UsuarioCreadoDto, UsuarioDto } from '../../core/services/bff.service';
import { MOTIVO_SIN_CAMBIAR_ROL, MOTIVO_SIN_ELIMINAR, UsuariosComponent } from './usuarios.component';

const authAdmin = {
  isAuthenticated: () => true,
  hasAnyRole: () => true,
};

const usuarios: UsuarioDto[] = [
  {
    id: 'u1',
    azureAdObjectId: 'oid-1',
    nombre: 'Ana Soto',
    email: 'ana@cloudpruebita.onmicrosoft.com',
    rol: 'REPARTIDOR',
    fechaCreacion: '2026-11-01T10:00:00',
    creadoPorApp: true,
  },
  {
    id: 'u2',
    azureAdObjectId: 'oid-2',
    nombre: 'Luis Paz',
    email: 'luis@externo.com',
    rol: 'ADMIN',
    fechaCreacion: '2026-10-01T10:00:00',
    creadoPorApp: false,
  },
];

const rechazo = (status: number, codigo: string) =>
  new HttpErrorResponse({ status, error: { status, codigo, mensaje: 'rechazo' } });

function crear(bff: Partial<BffService>) {
  TestBed.configureTestingModule({
    imports: [UsuariosComponent],
    providers: [
      { provide: AuthService, useValue: authAdmin },
      { provide: BffService, useValue: { obtenerUsuarios: () => of(usuarios), ...bff } },
    ],
  });

  return TestBed.createComponent(UsuariosComponent);
}

async function estabilizar(fixture: ReturnType<typeof crear>): Promise<HTMLElement> {
  await fixture.whenStable();
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

function botones(raiz: HTMLElement, texto: string): HTMLButtonElement[] {
  return Array.from(raiz.querySelectorAll('button')).filter((b) => b.textContent?.trim().startsWith(texto));
}

function escribir(raiz: HTMLElement, selector: string, valor: string): void {
  const campo = raiz.querySelector(selector) as HTMLInputElement;
  campo.value = valor;
  campo.dispatchEvent(new Event('input'));
}

describe('UsuariosComponent', () => {
  it('lists the usuarios with their origin, object id and copy button', async () => {
    const raiz = await estabilizar(crear({}));
    const filas = Array.from(raiz.querySelectorAll('tbody tr'));

    expect(filas.length).toBe(2);
    expect(filas[0].textContent).toContain('oid-1');
    expect(filas[0].querySelector('.badge-info')?.textContent).toContain('Pedidos360');
    expect(filas[1].textContent).toContain('Entra');
    expect(botones(raiz, 'Copiar').length).toBe(2);
  });

  it('previews alias@domain while typing the alias', async () => {
    const fixture = crear({});
    const raiz = await estabilizar(fixture);

    expect(raiz.querySelector('#alias-previsto')?.textContent).toContain(`alias@${appSettings.userDomain}`);

    escribir(raiz, 'input[formcontrolname="alias"]', 'Ana.Soto');
    fixture.detectChanges();

    expect(raiz.querySelector('#alias-previsto')?.textContent).toContain(`ana.soto@${appSettings.userDomain}`);
  });

  it('rejects aliases that end with a dot or a hyphen', async () => {
    const fixture = crear({});
    await estabilizar(fixture);
    const alias = fixture.componentInstance['usuarioForm'].controls.alias;

    for (const invalido of ['ana.', 'ana-', '.ana', 'con espacio']) {
      alias.setValue(invalido);
      expect(alias.valid).toBe(false);
    }
    for (const valido of ['a', 'ana.soto', 'ana-2']) {
      alias.setValue(valido);
      expect(alias.valid).toBe(true);
    }
  });

  it('marks the rol selector of non-app usuarios as aria-disabled with an explanation and ignores changes', async () => {
    const cambiarRolUsuario = vi.fn(() => of(usuarios[1]));
    const fixture = crear({ cambiarRolUsuario });
    const raiz = await estabilizar(fixture);
    const propio = raiz.querySelector('select[aria-label="Rol de Ana Soto"]') as HTMLSelectElement;
    const externo = raiz.querySelector('select[aria-label="Rol de Luis Paz"]') as HTMLSelectElement;

    expect(propio.getAttribute('aria-disabled')).toBeNull();
    expect(externo.getAttribute('aria-disabled')).toBe('true');
    expect(externo.title).toBe(MOTIVO_SIN_CAMBIAR_ROL);
    expect(raiz.textContent).toContain(MOTIVO_SIN_CAMBIAR_ROL);

    externo.value = 'CLIENTE';
    externo.dispatchEvent(new Event('change'));
    await estabilizar(fixture);

    expect(cambiarRolUsuario).not.toHaveBeenCalled();
    expect(externo.value).toBe('ADMIN');
  });

  it('does not submit an invalid form', async () => {
    const crearUsuario = vi.fn();
    const fixture = crear({ crearUsuario });
    await estabilizar(fixture);
    fixture.componentInstance['usuarioForm'].patchValue({ nombre: 'Ana', alias: 'con espacio' });

    await fixture.componentInstance.crearUsuario();

    expect(crearUsuario).not.toHaveBeenCalled();
  });

  it('creates a usuario and shows the temporary password until it is dismissed', async () => {
    const creado: UsuarioCreadoDto = { ...usuarios[0], id: 'u3', passwordTemporal: 'Temporal-123' };
    const crearUsuario = vi.fn(() => of(creado));
    const fixture = crear({ crearUsuario });
    let raiz = await estabilizar(fixture);

    fixture.componentInstance['usuarioForm'].patchValue({ nombre: ' Ana Soto ', alias: 'ana', rol: 'REPARTIDOR' });
    await fixture.componentInstance.crearUsuario();
    raiz = await estabilizar(fixture);

    expect(crearUsuario).toHaveBeenCalledWith({ nombre: 'Ana Soto', alias: 'ana', rol: 'REPARTIDOR' });
    expect(raiz.querySelector('.password-temporal')?.textContent).toContain('Temporal-123');
    expect(raiz.textContent).toContain('no se volverá a mostrar');
    expect(fixture.componentInstance['usuarioForm'].getRawValue().alias).toBe('');

    botones(raiz, 'Cerrar aviso')[0].click();
    fixture.detectChanges();

    expect(raiz.querySelector('.password-temporal')).toBeNull();
    expect(raiz.textContent).not.toContain('Temporal-123');
  });

  it('copies the temporary password to the clipboard', async () => {
    const escribirPortapapeles = vi.fn(() => Promise.resolve());
    Object.defineProperty(navigator, 'clipboard', { value: { writeText: escribirPortapapeles }, configurable: true });
    const crearUsuario = vi.fn(() => of({ ...usuarios[0], passwordTemporal: 'Temporal-123' }));
    const fixture = crear({ crearUsuario });
    await estabilizar(fixture);
    fixture.componentInstance['usuarioForm'].patchValue({ nombre: 'Ana', alias: 'ana' });
    await fixture.componentInstance.crearUsuario();
    const raiz = await estabilizar(fixture);

    botones(raiz, 'Copiar contraseña')[0].click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(escribirPortapapeles).toHaveBeenCalledWith('Temporal-123');
    expect(raiz.textContent).toContain('Copiado al portapapeles: contraseña.');
  });

  it('shows a friendly message for a duplicated alias and for Graph not configured', async () => {
    const crearUsuario = vi
      .fn()
      .mockReturnValueOnce(throwError(() => rechazo(409, 'USUARIO_DUPLICADO')))
      .mockReturnValueOnce(throwError(() => rechazo(503, 'GRAPH_NO_CONFIGURADO')));
    const fixture = crear({ crearUsuario });
    const raiz = await estabilizar(fixture);
    fixture.componentInstance['usuarioForm'].patchValue({ nombre: 'Ana', alias: 'ana' });

    await fixture.componentInstance.crearUsuario();
    fixture.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('Ya existe un usuario con ese alias');

    await fixture.componentInstance.crearUsuario();
    fixture.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('no está configurada');
    expect(raiz.querySelector('.password-temporal')).toBeNull();
  });

  it('changes the rol inline and reloads the list', async () => {
    const cambiarRolUsuario = vi.fn(() => of({ ...usuarios[0], rol: 'ADMIN' }));
    const obtenerUsuarios = vi.fn(() => of(usuarios));
    const fixture = crear({ cambiarRolUsuario, obtenerUsuarios });
    const raiz = await estabilizar(fixture);
    const selector = raiz.querySelector('select[aria-label="Rol de Ana Soto"]') as HTMLSelectElement;

    selector.value = 'ADMIN';
    selector.dispatchEvent(new Event('change'));
    await estabilizar(fixture);

    expect(cambiarRolUsuario).toHaveBeenCalledWith('u1', 'ADMIN');
    expect(obtenerUsuarios).toHaveBeenCalledTimes(2);
    expect(raiz.textContent).toContain('Ahora Ana Soto tiene el rol Administrador.');
  });

  it('restores the selector when the rol change is rejected', async () => {
    const cambiarRolUsuario = vi.fn(() => throwError(() => rechazo(409, 'CONFLICTO')));
    const fixture = crear({ cambiarRolUsuario });
    const raiz = await estabilizar(fixture);
    const selector = raiz.querySelector('select[aria-label="Rol de Ana Soto"]') as HTMLSelectElement;

    selector.value = 'CLIENTE';
    selector.dispatchEvent(new Event('change'));
    await estabilizar(fixture);

    expect(selector.value).toBe('REPARTIDOR');
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('No puedes cambiar el rol');
  });

  it('keeps delete enabled only for usuarios created from the app and explains why', async () => {
    const raiz = await estabilizar(crear({}));
    const eliminar = botones(raiz, 'Eliminar');

    expect(eliminar.length).toBe(2);
    expect(eliminar[0].getAttribute('aria-disabled')).toBeNull();
    expect(eliminar[1].getAttribute('aria-disabled')).toBe('true');
    expect(eliminar[1].title).toBe(MOTIVO_SIN_ELIMINAR);
    expect(raiz.textContent).toContain(MOTIVO_SIN_ELIMINAR);
  });

  it('ignores a click on the disabled delete of a non-app usuario', async () => {
    const eliminarUsuario = vi.fn(() => of(undefined));
    const fixture = crear({ eliminarUsuario });
    const raiz = await estabilizar(fixture);

    botones(raiz, 'Eliminar')[1].click();
    fixture.detectChanges();

    expect(botones(raiz, 'Confirmar').length).toBe(0);
    expect(eliminarUsuario).not.toHaveBeenCalled();
  });

  it('asks inline for confirmation before deleting', async () => {
    const eliminarUsuario = vi.fn(() => of(undefined));
    const fixture = crear({ eliminarUsuario });
    let raiz = await estabilizar(fixture);

    botones(raiz, 'Eliminar')[0].click();
    raiz = await estabilizar(fixture);
    expect(eliminarUsuario).not.toHaveBeenCalled();
    expect(raiz.textContent).toContain('¿Eliminar a Ana Soto?');

    botones(raiz, 'Confirmar')[0].click();
    raiz = await estabilizar(fixture);

    expect(eliminarUsuario).toHaveBeenCalledWith('u1');
    expect(raiz.textContent).toContain('Se eliminó a Ana Soto.');
  });

  it('cancels a pending deletion without calling the service', async () => {
    const eliminarUsuario = vi.fn(() => of(undefined));
    const fixture = crear({ eliminarUsuario });
    let raiz = await estabilizar(fixture);

    botones(raiz, 'Eliminar')[0].click();
    raiz = await estabilizar(fixture);
    botones(raiz, 'Cancelar')[0].click();
    raiz = await estabilizar(fixture);

    expect(eliminarUsuario).not.toHaveBeenCalled();
    expect(raiz.textContent).not.toContain('¿Eliminar a Ana Soto?');
  });

  it('shows the service rejection when the delete fails', async () => {
    const eliminarUsuario = vi.fn(() => throwError(() => rechazo(409, 'USUARIO_NO_ELIMINABLE')));
    const fixture = crear({ eliminarUsuario });
    let raiz = await estabilizar(fixture);

    botones(raiz, 'Eliminar')[0].click();
    raiz = await estabilizar(fixture);
    botones(raiz, 'Confirmar')[0].click();
    raiz = await estabilizar(fixture);

    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(MOTIVO_SIN_ELIMINAR);
  });
});
