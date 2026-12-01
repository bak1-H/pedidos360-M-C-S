import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormControl } from '@angular/forms';
import {
  AutocompletarDireccionComponent,
  Coordenadas,
  etiquetaDeSugerencia,
} from './autocompletar-direccion.component';

const RESPUESTA = {
  features: [
    {
      geometry: { coordinates: [-70.62, -33.44] },
      properties: { street: 'Avenida Italia', housenumber: '1234', district: 'Providencia', city: 'Providencia', state: 'Región Metropolitana' },
    },
    {
      geometry: { coordinates: [-70.61, -33.43] },
      properties: { name: 'Plaza', city: 'Santiago' },
    },
  ],
};

function montar() {
  TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
  const fixture = TestBed.createComponent(AutocompletarDireccionComponent);
  const control = new FormControl('', { nonNullable: true });
  const emitidas: (Coordenadas | null)[] = [];
  fixture.componentRef.setInput('control', control);
  fixture.componentRef.setInput('inputId', 'dir');
  fixture.componentInstance.coordenadasCambio.subscribe((valor) => emitidas.push(valor));
  fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController);
  const raiz = fixture.nativeElement as HTMLElement;
  const entrada = raiz.querySelector('input') as HTMLInputElement;

  const escribir = (texto: string) => {
    entrada.value = texto;
    entrada.dispatchEvent(new Event('input'));
  };
  const tecla = (key: string) => entrada.dispatchEvent(new KeyboardEvent('keydown', { key, cancelable: true }));
  const consultas = () => http.match((peticion) => peticion.url.startsWith('https://photon.komoot.io'));

  return { fixture, control, emitidas, http, raiz, entrada, escribir, tecla, consultas };
}

async function mostrarSugerencias(contexto: ReturnType<typeof montar>) {
  contexto.escribir('Avenida Italia 1234');
  await vi.advanceTimersByTimeAsync(300);
  const [peticion] = contexto.consultas();
  peticion.flush(RESPUESTA);
  contexto.fixture.detectChanges();
  return peticion;
}

describe('AutocompletarDireccionComponent', () => {
  beforeEach(() => vi.useFakeTimers());

  afterEach(() => vi.useRealTimers());

  it('does not query below four characters', async () => {
    const contexto = montar();

    contexto.escribir('Ave');
    await vi.advanceTimersByTimeAsync(1000);

    expect(contexto.consultas()).toHaveLength(0);
  });

  it('debounces typing into a single request without credentials', async () => {
    const contexto = montar();

    contexto.escribir('Aven');
    await vi.advanceTimersByTimeAsync(100);
    contexto.escribir('Aveni');
    await vi.advanceTimersByTimeAsync(100);
    contexto.escribir('Avenida');
    await vi.advanceTimersByTimeAsync(300);

    const peticiones = contexto.consultas();
    expect(peticiones).toHaveLength(1);
    expect(peticiones[0].request.params.get('q')).toBe('Avenida');
    expect(peticiones[0].request.params.get('limit')).toBe('5');
    expect(peticiones[0].request.params.has('lang')).toBe(false);
    const cabeceras: HttpHeaders = peticiones[0].request.headers;
    expect(cabeceras.has('Authorization')).toBe(false);
  });

  it('renders suggestions as options with the combobox semantics', async () => {
    const contexto = montar();

    await mostrarSugerencias(contexto);

    const opciones = Array.from(contexto.raiz.querySelectorAll('[role="option"]'));
    expect(opciones.map((opcion) => opcion.textContent?.trim())).toEqual([
      'Avenida Italia 1234, Providencia, Región Metropolitana',
      'Plaza, Santiago',
    ]);
    expect(contexto.entrada.getAttribute('aria-expanded')).toBe('true');
    expect(contexto.entrada.getAttribute('aria-controls')).toBe('dir-lista');
    expect(contexto.raiz.textContent).toContain('© OpenStreetMap contributors');
  });

  it('selects with ArrowDown and Enter, fills the control and stores the coordinates', async () => {
    const contexto = montar();
    await mostrarSugerencias(contexto);

    contexto.tecla('ArrowDown');
    contexto.fixture.detectChanges();
    expect(contexto.entrada.getAttribute('aria-activedescendant')).toBe('dir-opcion-0');
    contexto.tecla('Enter');
    contexto.fixture.detectChanges();

    expect(contexto.control.value).toBe('Avenida Italia 1234, Providencia, Región Metropolitana');
    expect(contexto.emitidas.at(-1)).toEqual({ latitud: -33.44, longitud: -70.62 });
    expect(contexto.entrada.getAttribute('aria-expanded')).toBe('false');
  });

  it('selects with a click on an option', async () => {
    const contexto = montar();
    await mostrarSugerencias(contexto);

    (contexto.raiz.querySelectorAll('[role="option"]')[1] as HTMLElement).click();

    expect(contexto.control.value).toBe('Plaza, Santiago');
    expect(contexto.emitidas.at(-1)).toEqual({ latitud: -33.43, longitud: -70.61 });
  });

  it('drops the stored coordinates when the text is edited manually', async () => {
    const contexto = montar();
    await mostrarSugerencias(contexto);
    contexto.tecla('ArrowDown');
    contexto.tecla('Enter');

    contexto.escribir('Otra calle 99');

    expect(contexto.emitidas.at(-1)).toBeNull();
  });

  it('closes with Escape and shows nothing when the request fails', async () => {
    const contexto = montar();
    await mostrarSugerencias(contexto);

    contexto.tecla('Escape');
    contexto.fixture.detectChanges();
    expect(contexto.entrada.getAttribute('aria-expanded')).toBe('false');

    contexto.escribir('Calle que falla');
    await vi.advanceTimersByTimeAsync(300);
    contexto.consultas()[0].error(new ProgressEvent('error'));
    contexto.fixture.detectChanges();

    expect(contexto.raiz.querySelectorAll('[role="option"]')).toHaveLength(0);
    expect(contexto.entrada.getAttribute('aria-expanded')).toBe('false');
  });
});

describe('etiquetaDeSugerencia', () => {
  it('skips missing and duplicated parts', () => {
    expect(etiquetaDeSugerencia({ name: 'Providencia', city: 'providencia', state: 'RM' })).toBe('Providencia, RM');
    expect(etiquetaDeSugerencia({})).toBe('');
  });
});
