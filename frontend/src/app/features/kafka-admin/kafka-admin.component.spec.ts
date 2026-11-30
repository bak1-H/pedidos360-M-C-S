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
    expect((filas[0].querySelectorAll('button')[1] as HTMLButtonElement).disabled).toBe(true);
    expect((filas[1].querySelectorAll('button')[1] as HTMLButtonElement).disabled).toBe(false);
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

    (html.querySelectorAll('tbody tr')[1].querySelectorAll('button')[1] as HTMLButtonElement).click();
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
});
