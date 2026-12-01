import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { BffService, EnvioResponseDto } from '../../core/services/bff.service';
import { EnviosComponent } from './envios.component';

const authRepartidor = {
  isAuthenticated: () => true,
  hasAnyRole: () => true,
};

const envio = (id: string, estadoEnvio: string): EnvioResponseDto => ({
  id,
  pedidoId: `p-${id}`,
  repartidorId: 'r1',
  estadoEnvio,
  fechaAsignacion: null,
  fechaEntregaEstimada: null,
});

const contactoCompleto = {
  destinatarioNombre: 'Ana Soto' as string | null,
  destinatarioTelefono: '+56 9 1234 5678' as string | null,
  indicacionesEntrega: 'Depto 302' as string | null,
};

const sinContacto = { destinatarioNombre: null, destinatarioTelefono: null, indicacionesEntrega: null };

const pedidoDe = (id: string, contacto = contactoCompleto) =>
  of({
    pedido: {
      id,
      clienteId: 'c1',
      estado: 'ASIGNADO',
      direccionOrigen: 'Origen 1',
      direccionDestino: `Destino de ${id}`,
      ...contacto,
      latitudOrigen: null,
      longitudOrigen: null,
      latitudDestino: null,
      longitudDestino: null,
      fechaCreacion: '2026-11-25T10:00:00Z',
      detalles: [{ descripcion: 'Notebook', cantidad: 2, valorDeclarado: 10 }],
      paquete: { pesoKg: 1.2, alturaCm: 1, anchoCm: 1, largoCm: 1, tipo: 'CAJA' as const },
    },
    envio: null,
  });

function crear(bff: Partial<BffService>) {
  TestBed.configureTestingModule({
    imports: [EnviosComponent],
    providers: [
      { provide: AuthService, useValue: authRepartidor },
      { provide: BffService, useValue: bff },
    ],
  });

  return TestBed.createComponent(EnviosComponent);
}

async function estabilizar(fixture: ReturnType<typeof crear>): Promise<HTMLElement> {
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

function boton(raiz: HTMLElement, texto: string): HTMLButtonElement | undefined {
  return Array.from(raiz.querySelectorAll('button')).find((b) => b.textContent?.trim() === texto);
}

const lista = [envio('e-fin', 'ENTREGADO'), envio('e-pend', 'PENDIENTE'), envio('e-ruta', 'EN_TRANSITO')];

const base = { obtenerMisEnvios: () => of(lista), obtenerPedido: (id: string) => pedidoDe(id) };

describe('EnviosComponent', () => {
  it('shows the en tránsito envio as the current stop, then pending, then finished', async () => {
    const raiz = await estabilizar(crear(base));

    expect(raiz.querySelector('h1')?.textContent).toContain('Destino de p-e-ruta');
    expect(raiz.querySelector('.parada-actual__numero')?.textContent).toContain('Parada 2 de 3');
    expect(raiz.querySelector('.parada-actual__detalle')?.textContent).toContain('Caja de 1,2 kg');
    const paradas = Array.from(raiz.querySelectorAll('.ruta .parada'));
    expect(paradas[0].textContent).toContain('Destino de p-e-pend');
    expect(paradas[1].textContent).toContain('Entregada');
  });

  it('shows who receives the delivery with a tel link, the notes and the content', async () => {
    const raiz = await estabilizar(crear(base));
    const cabecera = raiz.querySelector('.parada-actual') as HTMLElement;
    const enlace = cabecera.querySelector('a') as HTMLAnchorElement;

    expect(cabecera.textContent).toContain('Recibe: Ana Soto');
    expect(cabecera.textContent).toContain('Depto 302');
    expect(cabecera.textContent).toContain('Notebook x2');
    expect(enlace.getAttribute('href')).toBe('tel:+56912345678');
  });

  it('shows a fallback when the pedido has no contact data', async () => {
    const raiz = await estabilizar(crear({ ...base, obtenerPedido: (id: string) => pedidoDe(id, sinContacto) }));
    const cabecera = raiz.querySelector('.parada-actual') as HTMLElement;

    expect(cabecera.textContent).toContain('Sin datos de contacto');
    expect(cabecera.querySelector('a[href^="tel:"]')).toBeNull();
    expect(cabecera.querySelector('app-mapa-entrega')?.textContent).toContain('Ubicación no disponible');
  });

  it('expands and collapses the detail of a pending stop', async () => {
    const fixture = crear(base);
    const raiz = await estabilizar(fixture);

    expect(raiz.querySelector('.ruta')?.textContent).not.toContain('Recibe: Ana Soto');

    boton(raiz, 'Ver detalle')?.click();
    fixture.detectChanges();

    expect(raiz.querySelector('.ruta')?.textContent).toContain('Recibe: Ana Soto');
    expect(boton(raiz, 'Ocultar detalle')?.getAttribute('aria-expanded')).toBe('true');

    boton(raiz, 'Ocultar detalle')?.click();
    fixture.detectChanges();

    expect(raiz.querySelector('.ruta')?.textContent).not.toContain('Recibe: Ana Soto');
  });

  it('falls back to the order reference when the pedido cannot be loaded', async () => {
    const raiz = await estabilizar(
      crear({ ...base, obtenerPedido: () => throwError(() => new HttpErrorResponse({ status: 502 })) }),
    );

    expect(raiz.querySelector('h1')?.textContent).toContain('Pedido #P-E-RUTA');
  });

  it('offers only the actions that match the current state', async () => {
    const enRuta = await estabilizar(crear(base));

    expect(boton(enRuta, 'Ya la entregué')).toBeDefined();
    expect(boton(enRuta, 'No pude entregarla')).toBeDefined();
    expect(boton(enRuta, 'Salir a entregar')).toBeUndefined();

    TestBed.resetTestingModule();
    const pendiente = await estabilizar(crear({ ...base, obtenerMisEnvios: () => of([lista[1], lista[0]]) }));

    expect(boton(pendiente, 'Salir a entregar')).toBeDefined();
    expect(boton(pendiente, 'Ya la entregué')).toBeUndefined();
  });

  it('shows the empty state without envios', async () => {
    const raiz = await estabilizar(crear({ ...base, obtenerMisEnvios: () => of([]) }));

    expect(raiz.textContent).toContain('No tienes entregas asignadas por ahora.');
  });

  it('delivers the current stop with a fixed description and reloads', async () => {
    const obtenerMisEnvios = vi.fn(() => of(lista));
    const cambiarEstadoEnvio = vi.fn(() => of(envio('e-ruta', 'ENTREGADO')));
    const fixture = crear({ ...base, obtenerMisEnvios, cambiarEstadoEnvio });
    const raiz = await estabilizar(fixture);

    boton(raiz, 'Ya la entregué')?.click();
    await fixture.whenStable();

    expect(cambiarEstadoEnvio).toHaveBeenCalledWith('e-ruta', {
      estadoEnvio: 'ENTREGADO',
      descripcionEvento: 'Entregado al destinatario',
    });
    expect(obtenerMisEnvios).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance['envioSeleccionado']()).toBeNull();
  });

  it('starts the route for a pending stop', async () => {
    const cambiarEstadoEnvio = vi.fn(() => of(envio('e-pend', 'EN_TRANSITO')));
    const fixture = crear({ ...base, obtenerMisEnvios: () => of([lista[1]]), cambiarEstadoEnvio });
    const raiz = await estabilizar(fixture);

    boton(raiz, 'Salir a entregar')?.click();
    await fixture.whenStable();

    expect(cambiarEstadoEnvio).toHaveBeenCalledWith('e-pend', {
      estadoEnvio: 'EN_TRANSITO',
      descripcionEvento: 'Salió a reparto',
    });
  });

  it('asks for a reason before marking a failure and requires at least 4 characters', async () => {
    const cambiarEstadoEnvio = vi.fn(() => of(envio('e-ruta', 'FALLIDO')));
    const fixture = crear({ ...base, cambiarEstadoEnvio });
    const raiz = await estabilizar(fixture);

    boton(raiz, 'No pude entregarla')?.click();
    fixture.detectChanges();
    expect(raiz.querySelector('textarea')).not.toBeNull();

    fixture.componentInstance['cambioEstadoForm'].patchValue({ descripcionEvento: 'no' });
    await fixture.componentInstance.guardarEstado();
    expect(cambiarEstadoEnvio).not.toHaveBeenCalled();

    fixture.componentInstance['cambioEstadoForm'].patchValue({ descripcionEvento: 'Nadie en casa' });
    await fixture.componentInstance.guardarEstado();
    expect(cambiarEstadoEnvio).toHaveBeenCalledWith('e-ruta', {
      estadoEnvio: 'FALLIDO',
      descripcionEvento: 'Nadie en casa',
    });
    expect(fixture.componentInstance['pidiendoMotivo']()).toBe(false);
  });

  it('closes the reason panel on cancel without saving', async () => {
    const cambiarEstadoEnvio = vi.fn();
    const fixture = crear({ ...base, cambiarEstadoEnvio });
    const raiz = await estabilizar(fixture);

    boton(raiz, 'No pude entregarla')?.click();
    fixture.detectChanges();
    boton(raiz, 'Cancelar')?.click();
    fixture.detectChanges();

    expect(raiz.querySelector('textarea')).toBeNull();
    expect(cambiarEstadoEnvio).not.toHaveBeenCalled();
  });

  it('ignores a second action while one is in flight', async () => {
    const cambiarEstadoEnvio = vi.fn(() => of(envio('e-ruta', 'ENTREGADO')));
    const fixture = crear({ ...base, cambiarEstadoEnvio });
    await estabilizar(fixture);

    fixture.componentInstance['saving'].set(true);
    await fixture.componentInstance.registrar('ENTREGADO', 'Entregado al destinatario');

    expect(cambiarEstadoEnvio).not.toHaveBeenCalled();
  });

  it('rejects a transition the current state does not allow', async () => {
    const cambiarEstadoEnvio = vi.fn();
    const fixture = crear({ ...base, cambiarEstadoEnvio });
    await estabilizar(fixture);

    await fixture.componentInstance.registrar('EN_TRANSITO', 'Salió a reparto');

    expect(cambiarEstadoEnvio).not.toHaveBeenCalled();
  });

  const rechazo = (status: number, codigo: string) =>
    new HttpErrorResponse({ status, error: { status, codigo, mensaje: 'rechazo', ruta: '/bff/envios' } });

  async function guardarConFallo(fallo: HttpErrorResponse, listados = vi.fn(() => of(lista))) {
    const cambiarEstadoEnvio = vi.fn(() => throwError(() => fallo));
    const fixture = crear({ ...base, obtenerMisEnvios: listados, cambiarEstadoEnvio });
    const raiz = await estabilizar(fixture);

    await fixture.componentInstance.registrar('ENTREGADO', 'Entregado al destinatario');
    fixture.detectChanges();

    return { raiz, listados, fixture };
  }

  it('explains a forbidden change by codigo and reloads the list', async () => {
    const { raiz, listados } = await guardarConFallo(rechazo(403, 'SIN_PERMISO'));

    expect(raiz.textContent).toContain('ya no está asignado a ti');
    expect(listados).toHaveBeenCalledTimes(2);
  });

  it('explains TRANSICION_INVALIDA and reloads the list', async () => {
    const { raiz, listados } = await guardarConFallo(rechazo(409, 'TRANSICION_INVALIDA'));

    expect(raiz.textContent).toContain('El envío ya cambió de estado; se actualizó la lista');
    expect(listados).toHaveBeenCalledTimes(2);
  });

  it('explains NO_ENCONTRADO', async () => {
    const { raiz } = await guardarConFallo(rechazo(404, 'NO_ENCONTRADO'));

    expect(raiz.textContent).toContain('No encontramos ese envío');
  });

  it('shows a generic retry message for 502 and 504', async () => {
    for (const status of [502, 504]) {
      TestBed.resetTestingModule();
      const { raiz } = await guardarConFallo(rechazo(status, 'ERROR_MICROSERVICIO'));

      expect(raiz.textContent).toContain('No pudimos actualizar el envío. Intenta nuevamente');
    }
  });

  it('keeps the specific message when the reload after a 409 fails', async () => {
    let llamadas = 0;
    const listados = vi.fn(() => {
      llamadas += 1;
      return llamadas === 1 ? of(lista) : throwError(() => new HttpErrorResponse({ status: 502 }));
    });
    const { raiz } = await guardarConFallo(rechazo(409, 'TRANSICION_INVALIDA'), listados);

    expect(raiz.textContent).toContain('El envío ya cambió de estado');
    expect(raiz.textContent).toContain('No pudimos cargar tus envíos asignados');
  });

  it('runs a queued reload right after the one in flight', async () => {
    const obtenerMisEnvios = vi.fn(() => of(lista));
    const fixture = crear({ ...base, obtenerMisEnvios });
    await estabilizar(fixture);
    obtenerMisEnvios.mockClear();

    await Promise.all([
      fixture.componentInstance.cargarEnvios(),
      fixture.componentInstance.cargarEnvios(),
      fixture.componentInstance.cargarEnvios(),
    ]);

    expect(obtenerMisEnvios).toHaveBeenCalledTimes(2);
  });
});
