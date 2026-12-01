import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { BffService, EnvioResponseDto, PedidoResponseDto, UsuarioDto } from '../../core/services/bff.service';
import { AdminComponent } from './admin.component';

const authAdmin = {
  isAuthenticated: () => true,
  hasAnyRole: () => true,
};

const usuarios: UsuarioDto[] = [
  { id: 'r1', azureAdObjectId: 'a', nombre: 'Rita Repartidora', email: 'r@x.com', rol: 'REPARTIDOR', fechaCreacion: '', creadoPorApp: false },
  { id: 'c1', azureAdObjectId: 'b', nombre: 'Carlos Cliente', email: 'c@x.com', rol: 'CLIENTE', fechaCreacion: '', creadoPorApp: false },
];

const pedido = (id: string, estado = 'CREADO'): PedidoResponseDto => ({
  id,
  estado,
  direccionOrigen: 'Origen',
  direccionDestino: 'Destino',
});

const envio = (pedidoId: string, estadoEnvio: string): EnvioResponseDto => ({
  id: `e-${pedidoId}`,
  pedidoId,
  repartidorId: 'r1',
  estadoEnvio,
  fechaAsignacion: null,
  fechaEntregaEstimada: null,
});

const rechazo = (status: number, codigo: string) =>
  new HttpErrorResponse({ status, error: { status, codigo, mensaje: 'rechazo', ruta: '/bff/envios' } });

function crear(bff: Partial<BffService>) {
  TestBed.configureTestingModule({
    imports: [AdminComponent],
    providers: [
      provideRouter([]),
      provideHttpClient(),
      provideHttpClientTesting(),
      { provide: AuthService, useValue: authAdmin },
      { provide: BffService, useValue: bff },
    ],
  });

  return TestBed.createComponent(AdminComponent);
}

async function estabilizar(fixture: ReturnType<typeof crear>): Promise<HTMLElement> {
  await fixture.whenStable();
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

function idsEnEspera(raiz: HTMLElement): string[] {
  return Array.from(raiz.querySelectorAll('.esperan li[data-pedido]')).map((fila) => fila.getAttribute('data-pedido') ?? '');
}

function valoresDeSelect(raiz: HTMLElement, indice: number): string[] {
  return Array.from(raiz.querySelectorAll('select')[indice].querySelectorAll('option'))
    .map((opcion) => opcion.value)
    .filter(Boolean);
}

describe('AdminComponent', () => {
  const pedidos = [
    pedido('p1'),
    pedido('p2'),
    pedido('p3'),
    pedido('p4', 'CANCELADO'),
    pedido('p5'),
    pedido('p6', 'DESPACHADO'),
  ];
  let listado: EnvioResponseDto[];
  let obtenerEnvios: ReturnType<typeof vi.fn>;
  let obtenerPedido: ReturnType<typeof vi.fn>;

  const bffBase = (): Partial<BffService> => ({
    obtenerUsuarios: () => of(usuarios),
    obtenerPedidos: () => of(pedidos),
    obtenerEnvios: obtenerEnvios as never,
    obtenerPedido: obtenerPedido as never,
  });

  beforeEach(() => {
    listado = [envio('p2', 'PENDIENTE'), envio('p3', 'ENTREGADO'), envio('p5', 'FALLIDO'), envio('p6', 'EN_TRANSITO')];
    obtenerEnvios = vi.fn(() => of(listado));
    obtenerPedido = vi.fn();
  });

  it('does not write results once the component is destroyed', async () => {
    const usuariosPendientes = new Subject<UsuarioDto[]>();
    const fixture = crear({ ...bffBase(), obtenerUsuarios: () => usuariosPendientes });
    fixture.detectChanges();

    fixture.destroy();
    usuariosPendientes.next(usuarios);
    usuariosPendientes.complete();
    await new Promise((resolver) => setTimeout(resolver));

    const componente = fixture.componentInstance as unknown as { usuarios: () => UsuarioDto[]; pedidos: () => unknown[] };
    expect(componente.usuarios()).toEqual([]);
    expect(componente.pedidos()).toEqual([]);
  });

  it('builds the envio map from a single call to the envios listing', async () => {
    await estabilizar(crear(bffBase()));

    expect(obtenerEnvios).toHaveBeenCalledTimes(1);
    expect(obtenerPedido).not.toHaveBeenCalled();
  });

  it('offers only CREADO pedidos without any envio, excluding FALLIDO ones', async () => {
    const raiz = await estabilizar(crear(bffBase()));

    expect(idsEnEspera(raiz)).toEqual(['p1']);
  });

  it('lists only repartidores in the selector', async () => {
    const raiz = await estabilizar(crear(bffBase()));

    expect(valoresDeSelect(raiz, 0)).toEqual(['r1']);
  });

  it('shows a FALLIDO envio as Fallido even though the pedido is still CREADO and counts it', async () => {
    const fixture = crear(bffBase());
    const raiz = await estabilizar(fixture);
    const fila = Array.from(raiz.querySelectorAll('.pedidos-lista li')).find((tr) => tr.textContent?.includes('#P5'));

    expect(fila?.textContent).toContain('Fallido');
    expect(fila?.querySelector('.fila-estado--fail')).not.toBeNull();
    expect(fixture.componentInstance['fallidos']()).toBe(1);
  });

  it('prefers the envio state when it disagrees with the pedido state', async () => {
    const raiz = await estabilizar(crear(bffBase()));
    const filas = Array.from(raiz.querySelectorAll('.pedidos-lista li')).map((tr) => tr.textContent ?? '');

    expect(filas.find((texto) => texto.includes('#P6'))).toContain('En tránsito');
    expect(filas.find((texto) => texto.includes('#P2'))).toContain('Asignado');
  });

  it('writes a sentence in the headline from the pedidos waiting for a repartidor', async () => {
    const raiz = await estabilizar(crear(bffBase()));

    expect(raiz.querySelector('h1')?.textContent).toContain('1 pedido espera repartidor');
  });

  it('summarizes each repartidor route in words', async () => {
    const raiz = await estabilizar(crear(bffBase()));
    const fila = raiz.querySelector('.ruta-fila');

    expect(fila?.textContent).toContain('Rita Repartidora');
    expect(fila?.textContent).toContain('1 sin entregar');
    expect(fila?.querySelectorAll('.parada').length).toBe(4);
  });

  it('assigns a pedido with the repartidor chosen in its own row', async () => {
    const crearEnvio = vi.fn(() => of(envio('p1', 'PENDIENTE')));
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);

    const selector = raiz.querySelector('.esperan select') as HTMLSelectElement;
    selector.value = 'r1';
    selector.dispatchEvent(new Event('change'));
    (raiz.querySelector('.esperan li button') as HTMLButtonElement).click();
    await estabilizar(fixture);

    expect(crearEnvio).toHaveBeenCalledWith({ pedidoId: 'p1', repartidorId: 'r1', fechaEntregaEstimada: null });
  });

  it('asks to choose a repartidor before assigning from a row', async () => {
    const crearEnvio = vi.fn(() => of(envio('p1', 'PENDIENTE')));
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);

    (raiz.querySelector('.esperan li button') as HTMLButtonElement).click();
    await estabilizar(fixture);

    expect(crearEnvio).not.toHaveBeenCalled();
    expect(raiz.textContent).toContain('Elige un repartidor para el pedido #P1');
  });

  it('removes the assigned pedido from the options after a successful assignment', async () => {
    const crearEnvio = vi.fn(() => {
      listado = [...listado, envio('p1', 'PENDIENTE')];
      return of(envio('p1', 'PENDIENTE'));
    });
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);

    fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });
    await fixture.componentInstance.crearEnvio();
    fixture.detectChanges();

    expect(crearEnvio).toHaveBeenCalledTimes(1);
    expect(idsEnEspera(raiz)).toEqual([]);
    expect(raiz.textContent).toContain('asignado correctamente');
  });

  it('explains ENVIO_DUPLICADO by codigo, reloads and keeps the message', async () => {
    const crearEnvio = vi.fn(() => {
      listado = [...listado, envio('p1', 'PENDIENTE')];
      return throwError(() => rechazo(409, 'ENVIO_DUPLICADO'));
    });
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);

    fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });
    await fixture.componentInstance.crearEnvio();
    fixture.detectChanges();

    expect(raiz.textContent).toContain('Este pedido ya tiene un envío asignado');
    expect(obtenerEnvios).toHaveBeenCalledTimes(2);
    expect(idsEnEspera(raiz)).toEqual([]);
    expect(fixture.componentInstance['saving']()).toBe(false);
  });

  it('explains PEDIDO_NO_ASIGNABLE by codigo and reloads', async () => {
    const crearEnvio = vi.fn(() => throwError(() => rechazo(409, 'PEDIDO_NO_ASIGNABLE')));
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);

    fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });
    await fixture.componentInstance.crearEnvio();
    fixture.detectChanges();

    expect(raiz.textContent).toContain('El pedido ya no está disponible para asignar');
    expect(obtenerEnvios).toHaveBeenCalledTimes(2);
  });

  it('shows a generic retry message for 502 and 504 without a business codigo', async () => {
    for (const status of [502, 504]) {
      TestBed.resetTestingModule();
      const crearEnvio = vi.fn(() => throwError(() => rechazo(status, 'ERROR_MICROSERVICIO')));
      const fixture = crear({ ...bffBase(), crearEnvio });
      const raiz = await estabilizar(fixture);

      fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });
      await fixture.componentInstance.crearEnvio();
      fixture.detectChanges();

      expect(raiz.textContent).toContain('No pudimos asignar el envío. Intenta nuevamente.');
    }
  });

  it('keeps the specific message when the follow-up reload fails', async () => {
    const crearEnvio = vi.fn(() => throwError(() => rechazo(409, 'ENVIO_DUPLICADO')));
    const fixture = crear({ ...bffBase(), crearEnvio });
    const raiz = await estabilizar(fixture);
    obtenerEnvios.mockImplementation(() => throwError(() => new HttpErrorResponse({ status: 502 })));

    fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });
    await fixture.componentInstance.crearEnvio();
    fixture.detectChanges();

    expect(raiz.textContent).toContain('Este pedido ya tiene un envío asignado');
    expect(raiz.textContent).toContain('No pudimos cargar la información de la operación');
  });

  it('runs a queued reload right after the one in flight instead of dropping it', async () => {
    const fixture = crear(bffBase());
    await estabilizar(fixture);
    obtenerEnvios.mockClear();

    const primera = fixture.componentInstance.cargarDatos();
    const segunda = fixture.componentInstance.cargarDatos();
    const tercera = fixture.componentInstance.cargarDatos();
    await Promise.all([primera, segunda, tercera]);

    expect(obtenerEnvios).toHaveBeenCalledTimes(2);
  });

  it('ignores a submit while another one is in flight', async () => {
    const crearEnvio = vi.fn(() => of(envio('p1', 'PENDIENTE')));
    const fixture = crear({ ...bffBase(), crearEnvio });
    await estabilizar(fixture);
    fixture.componentInstance['saving'].set(true);
    fixture.componentInstance['envioForm'].patchValue({ pedidoId: 'p1', repartidorId: 'r1' });

    await fixture.componentInstance.crearEnvio();

    expect(crearEnvio).not.toHaveBeenCalled();
  });

  it('filters finished pedidos', async () => {
    const fixture = crear(bffBase());
    const raiz = await estabilizar(fixture);

    fixture.componentInstance.seleccionarFiltro('finalizado');
    fixture.detectChanges();

    const texto = Array.from(raiz.querySelectorAll('.pedidos-lista li'))
      .map((fila) => fila.textContent)
      .join(' ');
    expect(texto).toContain('Entregado');
    expect(texto).toContain('Cancelado');
    expect(texto).toContain('Fallido');
    expect(texto).not.toContain('Creado');
  });

  describe('deletion and edition', () => {
    const detalle = {
      pedido: {
        id: 'p1',
        clienteId: 'c1',
        estado: 'CREADO',
        direccionOrigen: 'Origen',
        direccionDestino: 'Destino',
        destinatarioNombre: 'Ana Soto' as string | null,
        destinatarioTelefono: '+56 9 1234 5678' as string | null,
        indicacionesEntrega: null as string | null,
        fechaCreacion: '',
        detalles: [{ descripcion: 'Caja', cantidad: 2, valorDeclarado: 100 }],
        paquete: { pesoKg: 2, alturaCm: 3, anchoCm: 4, largoCm: 5, tipo: 'CAJA' as const },
      },
      envio: null,
    };

    function botones(raiz: HTMLElement, texto: string): HTMLButtonElement[] {
      return Array.from(raiz.querySelectorAll('button')).filter((b) => b.textContent?.trim().startsWith(texto));
    }

    async function pulsar(fixture: ReturnType<typeof crear>, boton: HTMLButtonElement | undefined): Promise<HTMLElement> {
      boton?.click();
      return estabilizar(fixture);
    }

    it('offers delete only for CREADO or CANCELADO pedidos and edit only for CREADO ones', async () => {
      const raiz = await estabilizar(crear(bffBase()));

      expect(botones(raiz, 'Editar').length).toBe(4);
      expect(botones(raiz, 'Eliminar pedido').length).toBe(5);
    });

    it('offers delete envio only for PENDIENTE or FALLIDO envios', async () => {
      const raiz = await estabilizar(crear(bffBase()));

      expect(botones(raiz, 'Eliminar envío').length).toBe(2);
    });

    it('asks for confirmation and deletes the pedido only after confirming', async () => {
      const eliminarPedido = vi.fn(() => of(undefined));
      const fixture = crear({ ...bffBase(), eliminarPedido });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Eliminar pedido')[0]);

      expect(eliminarPedido).not.toHaveBeenCalled();
      expect(raiz.textContent).toContain('¿Eliminar el pedido #P1?');

      raiz = await pulsar(fixture, botones(raiz, 'Confirmar eliminación')[0]);

      expect(eliminarPedido).toHaveBeenCalledWith('p1');
      expect(raiz.textContent).toContain('Se eliminó el pedido #P1.');
    });

    it('deletes the envio by its own id', async () => {
      const eliminarEnvio = vi.fn(() => of(undefined));
      const fixture = crear({ ...bffBase(), eliminarEnvio });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Eliminar envío')[0]);
      await pulsar(fixture, botones(raiz, 'Confirmar eliminación')[0]);

      expect(eliminarEnvio).toHaveBeenCalledWith('e-p2');
    });

    it('cancels a pending deletion without calling the service', async () => {
      const eliminarPedido = vi.fn(() => of(undefined));
      const fixture = crear({ ...bffBase(), eliminarPedido });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Eliminar pedido')[0]);
      raiz = await pulsar(fixture, botones(raiz, 'Cancelar')[0]);

      expect(eliminarPedido).not.toHaveBeenCalled();
      expect(raiz.textContent).not.toContain('¿Eliminar el pedido');
    });

    it('shows a conflict message when the backend rejects the deletion', async () => {
      const eliminarPedido = vi.fn(() => throwError(() => rechazo(409, 'CONFLICTO')));
      const fixture = crear({ ...bffBase(), eliminarPedido });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Eliminar pedido')[0]);
      raiz = await pulsar(fixture, botones(raiz, 'Confirmar eliminación')[0]);

      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('No se puede eliminar en el estado actual');
    });

    it('loads the pedido and saves the edited addresses and package keeping the detalles', async () => {
      const actualizarPedido = vi.fn(() => of({ ...pedido('p1') }));
      const fixture = crear({ ...bffBase(), obtenerPedido: (() => of(detalle)) as never, actualizarPedido });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Editar')[0]);

      const origen = raiz.querySelector('#edicion-origen') as HTMLInputElement;
      expect(origen.value).toBe('Origen');
      origen.value = 'Nuevo origen 123';
      origen.dispatchEvent(new Event('input'));

      (raiz.querySelector('form.form-grid.page-card-soft') as HTMLFormElement).dispatchEvent(new Event('submit'));
      await estabilizar(fixture);

      expect(actualizarPedido).toHaveBeenCalledWith('p1', {
        direccionOrigen: 'Nuevo origen 123',
        direccionDestino: 'Destino',
        destinatarioNombre: 'Ana Soto',
        destinatarioTelefono: '+56 9 1234 5678',
        indicacionesEntrega: null,
        detalles: [{ descripcion: 'Caja', cantidad: 2, valorDeclarado: 100 }],
        paquete: { pesoKg: 2, alturaCm: 3, anchoCm: 4, largoCm: 5, tipo: 'CAJA' },
        latitudOrigen: null,
        longitudOrigen: null,
        latitudDestino: null,
        longitudDestino: null,
      });
    });

    it('loads an old pedido without contact data as empty fields and refuses to save it until they are filled', async () => {
      const actualizarPedido = vi.fn(() => of(pedido('p1')));
      const antiguo = {
        ...detalle,
        pedido: { ...detalle.pedido, destinatarioNombre: null, destinatarioTelefono: null, indicacionesEntrega: null },
      };
      const fixture = crear({ ...bffBase(), obtenerPedido: (() => of(antiguo)) as never, actualizarPedido });
      let raiz = await estabilizar(fixture);

      raiz = await pulsar(fixture, botones(raiz, 'Editar')[0]);

      const nombre = raiz.querySelector('input[formControlName="destinatarioNombre"]') as HTMLInputElement;
      expect(nombre.value).toBe('');
      (raiz.querySelector('form.form-grid.page-card-soft') as HTMLFormElement).dispatchEvent(new Event('submit'));
      await estabilizar(fixture);

      expect(actualizarPedido).not.toHaveBeenCalled();
    });
  });
});
