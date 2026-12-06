import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { KafkaAdminComponent } from './kafka-admin.component';
import { KafkaAdminService } from './kafka-admin.service';

const cluster = { clusterId: 'abc123', controlador: { id: 1, host: 'kafka', puerto: 9092, rack: null }, brokers: [] };
const topicos = [
  { nombre: 'pedidos.creados', particiones: 3, factorReplicacion: 1, protegido: true },
  { nombre: 'temporal', particiones: 1, factorReplicacion: 1, protegido: false },
];
const detalle = {
  nombre: 'temporal',
  protegido: false,
  particiones: [{ id: 0, lider: 1, replicas: [1], isr: [1] }],
  configuracion: { 'retention.ms': '1000' },
};

function crear(servicio: Partial<KafkaAdminService>) {
  TestBed.configureTestingModule({
    imports: [KafkaAdminComponent],
    providers: [
      {
        provide: KafkaAdminService,
        useValue: {
          describirCluster: () => of(cluster),
          listarTopicos: () => of(topicos),
          listarGrupos: () => of([]),
          ...servicio,
        },
      },
    ],
  });

  const fixture = TestBed.createComponent(KafkaAdminComponent);
  fixture.detectChanges();
  return fixture;
}

function escribir(html: HTMLElement, selector: string, valor: string): void {
  const campo = html.querySelector(selector) as HTMLInputElement;
  campo.value = valor;
  campo.dispatchEvent(new Event('input'));
}

async function enviar(fixture: ReturnType<typeof crear>, selector: string): Promise<HTMLElement> {
  const html = fixture.nativeElement as HTMLElement;
  (html.querySelector(selector) as HTMLFormElement).dispatchEvent(new Event('submit'));
  await fixture.whenStable();
  fixture.detectChanges();
  return html;
}

async function cargada(servicio: Partial<KafkaAdminService>) {
  const fixture = crear(servicio);
  await new Promise((resolver) => setTimeout(resolver));
  await fixture.whenStable();
  fixture.detectChanges();
  return fixture;
}

describe('KafkaAdminComponent', () => {
  it('lists topics and disables deletion of protected ones', async () => {
    const fixture = await cargada({});
    const filas = (fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr');

    expect(filas.length).toBe(2);
    const eliminar = (fila: Element) =>
      Array.from(fila.querySelectorAll('button')).find((boton) => boton.textContent?.trim().startsWith('Eliminar')) as HTMLButtonElement;

    expect(eliminar(filas[0]).disabled).toBe(true);
    expect(eliminar(filas[1]).disabled).toBe(false);
  });

  it('does not call the service when the topic name is invalid', async () => {
    const crearTopico = vi.fn(() => of(topicos[1]));
    const fixture = crear({ crearTopico });
    const html = fixture.nativeElement as HTMLElement;

    escribir(html, '#topico-crear-nombre', 'nombre con espacios');
    await enviar(fixture, '#form-crear-topico');

    expect(crearTopico).not.toHaveBeenCalled();
    expect(html.textContent).toContain('Solo admite letras');
  });

  it('creates a topic with the form values', async () => {
    const crearTopico = vi.fn(() => of(topicos[1]));
    const fixture = crear({ crearTopico });
    const html = fixture.nativeElement as HTMLElement;

    escribir(html, '#topico-crear-nombre', 'nuevo.topico');
    await enviar(fixture, '#form-crear-topico');

    expect(crearTopico).toHaveBeenCalledWith({ nombre: 'nuevo.topico', particiones: 1, replicas: 1 });
    expect(html.textContent).toContain('Tópico nuevo.topico creado.');
  });

  it('asks for confirmation before deleting a topic', async () => {
    const eliminarTopico = vi.fn(() => of(undefined));
    const fixture = await cargada({ eliminarTopico });
    const html = fixture.nativeElement as HTMLElement;

    (Array.from(html.querySelectorAll('tbody tr')[1].querySelectorAll('button')).find((boton) =>
      boton.textContent?.trim().startsWith('Eliminar'),
    ) as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(eliminarTopico).not.toHaveBeenCalled();

    (html.querySelector('.danger-button') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(eliminarTopico).toHaveBeenCalledWith('temporal');
  });

  it('shows the topic detail and applies a configuration change', async () => {
    const obtenerTopico = vi.fn(() => of(detalle));
    const cambiarConfiguracion = vi.fn(() => of(detalle));
    const fixture = await cargada({ obtenerTopico, cambiarConfiguracion });
    const html = fixture.nativeElement as HTMLElement;

    (html.querySelectorAll('tbody tr')[1].querySelectorAll('button')[0] as HTMLButtonElement).click();
    await new Promise((resolver) => setTimeout(resolver));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(html.textContent).toContain('retention.ms');

    escribir(html, '#config-clave', 'retention.ms');
    escribir(html, '#config-valor', '5000');
    await enviar(fixture, '#form-configuracion');

    expect(cambiarConfiguracion).toHaveBeenCalledWith('temporal', { establecer: { 'retention.ms': '5000' } });
  });

  it('surfaces the server message when the operation is rejected', async () => {
    const crearTopico = vi.fn(() =>
      throwError(() => new HttpErrorResponse({ status: 409, error: { mensaje: 'El tópico ya existe' } })),
    );
    const fixture = crear({ crearTopico });
    const html = fixture.nativeElement as HTMLElement;

    escribir(html, '#topico-crear-nombre', 'temporal');
    await enviar(fixture, '#form-crear-topico');

    expect(html.querySelector('[role="alert"]')?.textContent).toContain('El tópico ya existe');
  });

  describe('message viewer', () => {
    const mensajes = [
      {
        particion: 0,
        offset: 12,
        timestamp: '2026-11-30T15:00:00Z',
        clave: 'p1',
        valor: '{"estado":"CREADO"}',
        truncado: false,
        headers: { origen: 'pedidos' },
      },
      { particion: 1, offset: 3, timestamp: '2026-11-30T14:59:00Z', clave: null, valor: 'texto', truncado: true, headers: {} },
    ];

    const botonVerMensajes = (html: HTMLElement) =>
      Array.from(html.querySelectorAll('tbody tr')[1].querySelectorAll('button')).find((boton) =>
        boton.textContent?.trim().startsWith('Ver mensajes'),
      ) as HTMLButtonElement;

    async function abrir(obtenerMensajes: ReturnType<typeof vi.fn>) {
      const fixture = await cargada({ obtenerMensajes: obtenerMensajes as never });
      const html = fixture.nativeElement as HTMLElement;
      botonVerMensajes(html).click();
      await new Promise((resolver) => setTimeout(resolver));
      await fixture.whenStable();
      fixture.detectChanges();
      return { fixture, html };
    }

    it('loads the latest 10 messages of the chosen topic and renders them', async () => {
      const obtenerMensajes = vi.fn(() => of(mensajes));
      const { html } = await abrir(obtenerMensajes);

      expect(obtenerMensajes).toHaveBeenCalledWith('temporal', 10);
      expect(html.querySelector('#mensajes-titulo')?.textContent).toContain('temporal');
      expect(html.textContent).toContain('{"estado":"CREADO"}');
      expect(html.textContent).toContain('Valor truncado a 4 KB.');
      expect(html.textContent).toContain('origen');
    });

    it('reloads with the new limit and on refresh', async () => {
      const obtenerMensajes = vi.fn(() => of(mensajes));
      const { fixture, html } = await abrir(obtenerMensajes);

      const selector = html.querySelector('#mensajes-limite') as HTMLSelectElement;
      selector.value = '50';
      selector.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      (html.querySelector('#mensajes-recargar') as HTMLButtonElement).click();
      await fixture.whenStable();

      expect(obtenerMensajes).toHaveBeenNthCalledWith(2, 'temporal', 50);
      expect(obtenerMensajes).toHaveBeenCalledTimes(3);
    });

    it('pretty prints JSON values only when the toggle is on', async () => {
      const { fixture, html } = await abrir(vi.fn(() => of(mensajes)));

      expect(html.querySelector('pre')?.textContent).toBe('{"estado":"CREADO"}');

      (html.querySelector('#mensajes-json') as HTMLInputElement).click();
      fixture.detectChanges();

      expect(html.querySelector('pre')?.textContent).toBe('{\n  "estado": "CREADO"\n}');
    });

    it('shows the error and keeps the panel when the read fails', async () => {
      const { html } = await abrir(
        vi.fn(() => throwError(() => new HttpErrorResponse({ status: 404, error: { mensaje: 'El tópico no existe' } }))),
      );

      expect(html.querySelector('#mensajes-titulo')).not.toBeNull();
      expect(html.querySelector('[role="alert"]')?.textContent).toContain('El tópico no existe');
    });

    it('shows an empty state for a topic without messages', async () => {
      const { html } = await abrir(vi.fn(() => of([])));

      expect(html.textContent).toContain('Este tópico no tiene mensajes.');
    });
  });
});
