import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { BffService, EnvioResponseDto, PedidoResponseDto } from '../../core/services/bff.service';
import { PedidosComponent } from './pedidos.component';

const pedido = (id: string, estado = 'CREADO'): PedidoResponseDto => ({
  id,
  estado,
  direccionOrigen: 'Origen',
  direccionDestino: 'Destino',
});

const pedidoCompleto = (id: string) =>
  ({
    ...pedido(id),
    detalles: [{ descripcion: 'Caja', cantidad: 1, valorDeclarado: 10 }],
    paquete: { pesoKg: 1, alturaCm: 10, anchoCm: 10, largoCm: 10, tipo: 'CAJA' },
  }) as never;

const envio = (pedidoId: string, estadoEnvio: string): EnvioResponseDto => ({
  id: `e-${pedidoId}`,
  pedidoId,
  repartidorId: 'r1',
  estadoEnvio,
  fechaAsignacion: null,
  fechaEntregaEstimada: null,
});

function crear(rol: 'ADMIN' | 'CLIENTE', bff: Partial<BffService>) {
  TestBed.configureTestingModule({
    imports: [PedidosComponent],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      {
        provide: AuthService,
        useValue: { isAuthenticated: () => true, hasAnyRole: (roles: string[]) => roles.includes(rol) },
      },
      { provide: BffService, useValue: bff },
    ],
  });

  return TestBed.createComponent(PedidosComponent);
}

async function estabilizar(fixture: ReturnType<typeof crear>): Promise<HTMLElement> {
  await fixture.whenStable();
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('PedidosComponent cleanup', () => {
  it('starts no further batches and writes nothing once destroyed', async () => {
    const muchos = Array.from({ length: 13 }, (_, indice) => pedido(`m${indice}`));
    const respuestas: Subject<{ pedido: never; envio: null }>[] = [];
    const obtenerPedido = vi.fn(() => {
      const respuesta = new Subject<{ pedido: never; envio: null }>();
      respuestas.push(respuesta);
      return respuesta;
    });
    const fixture = crear('CLIENTE', { obtenerMisPedidos: () => of(muchos), obtenerPedido: obtenerPedido as never });
    fixture.detectChanges();
    await vi.waitFor(() => expect(obtenerPedido).toHaveBeenCalledTimes(6));

    fixture.destroy();
    respuestas.forEach((respuesta) => {
      respuesta.next({ pedido: pedidoCompleto('x'), envio: null });
      respuesta.complete();
    });
    await new Promise((resolver) => setTimeout(resolver));

    expect(obtenerPedido).toHaveBeenCalledTimes(6);
    const componente = fixture.componentInstance as unknown as { pedidos: () => unknown[] };
    expect(componente.pedidos()).toEqual([]);
  });
});

describe('PedidosComponent', () => {
  const lista = [pedido('p1'), pedido('p2'), pedido('p3'), pedido('p4'), pedido('p5', 'DESPACHADO')];
  const detalle: Record<string, EnvioResponseDto | null> = {
    p1: null,
    p2: envio('p2', 'EN_TRANSITO'),
    p3: envio('p3', 'ENTREGADO'),
    p4: envio('p4', 'FALLIDO'),
    p5: null,
  };

  const bff = (): Partial<BffService> => ({
    obtenerMisPedidos: () => of(lista),
    obtenerPedidos: () => of(lista),
    obtenerEnvios: () => of(Object.values(detalle).filter((valor): valor is EnvioResponseDto => valor !== null)),
    obtenerPedido: (id: string) => of({ pedido: pedidoCompleto(id), envio: detalle[id] }),
  });

  it('shows the state of the envio instead of the stale pedido state', async () => {
    const raiz = await estabilizar(crear('CLIENTE', bff()));
    const filas = Array.from(raiz.querySelectorAll('.lista-filas li')).map((fila) => fila.textContent);

    expect(filas[0]).toContain('Creado');
    expect(filas[1]).toContain('En tránsito');
    expect(filas[2]).toContain('Entregado');
    expect(filas[3]).toContain('Fallido');
    expect(filas[4]).toContain('Despachado');
  });

  it('counts en camino, entregados, fallidos and otros so they add up to the total', async () => {
    const fixture = crear('CLIENTE', bff());
    await estabilizar(fixture);
    const instancia = fixture.componentInstance;

    expect(instancia['enCamino']()).toBe(1);
    expect(instancia['entregados']()).toBe(1);
    expect(instancia['fallidos']()).toBe(1);
    expect(instancia['otros']()).toBe(2);
  });

  it('loads the envios of an admin with a single listing call and no per-pedido lookups', async () => {
    const obtenerEnvios = vi.fn(bff().obtenerEnvios as never);
    const obtenerPedido = vi.fn();
    const raiz = await estabilizar(crear('ADMIN', { ...bff(), obtenerEnvios, obtenerPedido }));

    expect(obtenerEnvios).toHaveBeenCalledTimes(1);
    expect(obtenerPedido).not.toHaveBeenCalled();
    expect(Array.from(raiz.querySelectorAll('.lista-filas li'))[1].textContent).toContain('En tránsito');
  });

  it('falls back to the registered pedido state and warns when a lookup could not be verified', async () => {
    const obtenerPedido = (id: string) =>
      id === 'p2' ? throwError(() => new Error('fallo')) : of({ pedido: pedidoCompleto(id), envio: detalle[id] });
    const raiz = await estabilizar(crear('CLIENTE', { ...bff(), obtenerPedido: obtenerPedido as never }));
    const filas = Array.from(raiz.querySelectorAll('.lista-filas li')).map((fila) => fila.textContent);

    expect(filas[1]).toContain('Creado');
    expect(raiz.textContent).toContain('No pudimos verificar el envío de algunos pedidos');
  });

  it('runs a queued reload right after the one in flight', async () => {
    const obtenerMisPedidos = vi.fn(() => of(lista));
    const fixture = crear('CLIENTE', { ...bff(), obtenerMisPedidos });
    await estabilizar(fixture);
    await fixture.componentInstance.cargarPedidos();
    obtenerMisPedidos.mockClear();

    await Promise.all([
      fixture.componentInstance.cargarPedidos(),
      fixture.componentInstance.cargarPedidos(),
      fixture.componentInstance.cargarPedidos(),
    ]);

    expect(obtenerMisPedidos).toHaveBeenCalledTimes(2);
  });

  it('uses the admin empty message for admins', async () => {
    const raiz = await estabilizar(
      crear('ADMIN', { ...bff(), obtenerPedidos: () => of([]), obtenerEnvios: () => of([]) }),
    );

    expect(raiz.textContent).toContain('No hay pedidos registrados');
    expect(raiz.textContent).not.toContain('Todavía no tienes pedidos');
  });

  it('blocks the first step until the recipient name and a valid phone are filled', async () => {
    const fixture = crear('CLIENTE', bff());
    await estabilizar(fixture);
    const instancia = fixture.componentInstance;
    instancia['pedidoForm'].patchValue({
      direccionOrigen: 'Calle Origen 123',
      direccionDestino: 'Calle Destino 456',
      descripcion: 'Notebook',
    });

    instancia.continuar();
    expect(instancia['paso']()).toBe(1);

    instancia['pedidoForm'].patchValue({ destinatarioNombre: 'Ana Soto', destinatarioTelefono: '12345' });
    instancia.continuar();
    expect(instancia['paso']()).toBe(1);

    instancia['pedidoForm'].patchValue({ destinatarioTelefono: '+56 9 1234 5678' });
    instancia.continuar();
    expect(instancia['paso']()).toBe(2);
  });

  it('sends the recipient data and leaves empty notes as null', async () => {
    const crearPedido = vi.fn(() => of(pedido('nuevo')));
    const fixture = crear('CLIENTE', { ...bff(), crearPedido });
    await estabilizar(fixture);
    const instancia = fixture.componentInstance;
    instancia['pedidoForm'].patchValue({
      direccionOrigen: 'Calle Origen 123',
      direccionDestino: 'Calle Destino 456',
      descripcion: 'Notebook',
      destinatarioNombre: 'Ana Soto',
      destinatarioTelefono: '912345678',
    });
    instancia['paso'].set(2);

    await instancia.crearPedido();

    expect(crearPedido).toHaveBeenCalledWith(
      expect.objectContaining({
        destinatarioNombre: 'Ana Soto',
        destinatarioTelefono: '912345678',
        indicacionesEntrega: null,
      }),
    );
  });

  it('sends the selected coordinates and nulls for addresses typed by hand', async () => {
    const crearPedido = vi.fn(() => of(pedido('nuevo')));
    const fixture = crear('CLIENTE', { ...bff(), crearPedido });
    const raiz = await estabilizar(fixture);
    const instancia = fixture.componentInstance;
    instancia['pedidoForm'].patchValue({
      direccionOrigen: 'Calle Origen 123',
      direccionDestino: 'Calle Destino 456',
      descripcion: 'Notebook',
      destinatarioNombre: 'Ana Soto',
      destinatarioTelefono: '912345678',
    });
    instancia['coordenadasOrigen'].set({ latitud: -33.4, longitud: -70.6 });
    instancia['coordenadasDestino'].set({ latitud: -33.5, longitud: -70.7 });
    const destino = raiz.querySelector('#pedido-destino') as HTMLInputElement;
    destino.value = 'Calle Destino 789';
    destino.dispatchEvent(new Event('input'));
    instancia['paso'].set(2);

    await instancia.crearPedido();

    expect(crearPedido).toHaveBeenCalledWith(
      expect.objectContaining({
        latitudOrigen: -33.4,
        longitudOrigen: -70.6,
        latitudDestino: null,
        longitudDestino: null,
      }),
    );
  });

  it('shows the failure reason prominently in the tracking history', async () => {
    const fallido: EnvioResponseDto = {
      ...envio('p4', 'FALLIDO'),
      historial: [
        { estado: 'PENDIENTE', descripcion: 'Envio creado', timestamp: '2026-11-25T10:00:00' },
        { estado: 'FALLIDO', descripcion: 'Nadie en casa', timestamp: '2026-11-25T12:00:00' },
      ],
    };
    const fixture = crear('CLIENTE', {
      ...bff(),
      obtenerPedido: (id: string) => of({ pedido: pedidoCompleto(id), envio: id === 'p4' ? fallido : detalle[id] }),
    });
    const raiz = await estabilizar(fixture);

    await fixture.componentInstance.verDetalle('p4');
    fixture.detectChanges();
    const historial = raiz.querySelector('.historial-envio') as HTMLElement;

    expect(historial.querySelectorAll('li').length).toBe(2);
    expect(historial.querySelector('.historial-envio__motivo')?.textContent).toContain(
      'No se pudo entregar: Nadie en casa',
    );
    expect(historial.textContent).toContain('Envio creado');
  });

  it('ignores a second detail request while one is loading', async () => {
    const obtenerPedido = vi.fn((id: string) => of({ pedido: pedidoCompleto(id), envio: detalle[id] }));
    const fixture = crear('CLIENTE', { ...bff(), obtenerPedido });
    await estabilizar(fixture);
    obtenerPedido.mockClear();
    fixture.componentInstance['cargandoDetalle'].set(true);

    await fixture.componentInstance.verDetalle('p1');

    expect(obtenerPedido).not.toHaveBeenCalled();
  });
});
