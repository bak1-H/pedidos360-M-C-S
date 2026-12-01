import { TestBed } from '@angular/core/testing';
import { MapaEntregaComponent } from './mapa-entrega.component';

const mocks = vi.hoisted(() => {
  const mapa = { remove: vi.fn(), fitBounds: vi.fn(), setView: vi.fn() };
  const capa = { addTo: vi.fn() };
  return {
    mapa,
    crearMapa: vi.fn(() => mapa),
    capaDeTeselas: vi.fn(() => capa),
    marcadorCircular: vi.fn(() => capa),
    polilinea: vi.fn(() => capa),
  };
});

vi.mock('leaflet', () => ({
  default: {
    map: mocks.crearMapa,
    tileLayer: mocks.capaDeTeselas,
    circleMarker: mocks.marcadorCircular,
    polyline: mocks.polilinea,
    latLng: (lat: number, lng: number) => ({ lat, lng }),
    latLngBounds: (puntos: unknown[]) => ({ puntos }),
  },
}));

const DIRECCION = 'Av. Libertad 123, Viña del Mar';

function crear(entradas: Record<string, unknown>) {
  TestBed.configureTestingModule({ imports: [MapaEntregaComponent] });
  const fixture = TestBed.createComponent(MapaEntregaComponent);
  fixture.componentRef.setInput('direccionDestino', DIRECCION);
  Object.entries(entradas).forEach(([nombre, valor]) => fixture.componentRef.setInput(nombre, valor));
  return fixture;
}

async function estabilizar(fixture: ReturnType<typeof crear>): Promise<HTMLElement> {
  fixture.detectChanges();
  await fixture.whenStable();
  fixture.detectChanges();
  await fixture.whenStable();
  return fixture.nativeElement as HTMLElement;
}

async function esperarMapa(fixture: ReturnType<typeof crear>, creados = 1): Promise<HTMLElement> {
  fixture.detectChanges();
  await vi.waitFor(() => {
    fixture.detectChanges();
    expect(mocks.crearMapa).toHaveBeenCalledTimes(creados);
  });
  return fixture.nativeElement as HTMLElement;
}

describe('MapaEntregaComponent', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    document.head.querySelectorAll('link[data-leaflet]').forEach((enlace) => enlace.remove());
  });

  it('shows the fallback message and no map when there are no coordinates', async () => {
    const raiz = await estabilizar(crear({}));

    expect(raiz.textContent).toContain('Ubicación no disponible para esta dirección.');
    expect(raiz.querySelector('[role="img"]')).toBeNull();
    expect(mocks.crearMapa).not.toHaveBeenCalled();
  });

  it('keeps the how to get there link even without coordinates', async () => {
    const raiz = await estabilizar(crear({}));

    expect(raiz.querySelector('a')?.textContent).toContain('Cómo llegar');
  });

  it('creates the map with a line between origin and destination when both exist', async () => {
    const raiz = await esperarMapa(
      crear({ latitudOrigen: -33.0, longitudOrigen: -71.5, latitudDestino: -33.02, longitudDestino: -71.55 }),
    );

    expect(raiz.querySelector('[role="img"]')).not.toBeNull();
    expect(mocks.crearMapa).toHaveBeenCalledTimes(1);
    expect(mocks.marcadorCircular).toHaveBeenCalledTimes(2);
    expect(mocks.polilinea).toHaveBeenCalledTimes(1);
    expect(mocks.mapa.fitBounds).toHaveBeenCalledTimes(1);
  });

  it('centers on the destination when the origin is unknown', async () => {
    await esperarMapa(crear({ latitudDestino: -33.02, longitudDestino: -71.55 }));

    expect(mocks.marcadorCircular).toHaveBeenCalledTimes(1);
    expect(mocks.polilinea).not.toHaveBeenCalled();
    expect(mocks.mapa.setView).toHaveBeenCalledTimes(1);
  });

  it('describes the map for assistive technology and encodes the address in the link', async () => {
    const raiz = await esperarMapa(crear({ latitudDestino: -33.02, longitudDestino: -71.55 }));

    expect(raiz.querySelector('[role="img"]')?.getAttribute('aria-label')).toBe(`Mapa de la entrega a ${DIRECCION}`);
    const enlace = raiz.querySelector('a') as HTMLAnchorElement;
    expect(enlace.getAttribute('href')).toBe(
      `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(DIRECCION)}`,
    );
    expect(enlace.getAttribute('target')).toBe('_blank');
    expect(enlace.getAttribute('rel')).toBe('noopener noreferrer');
  });

  it('loads the leaflet stylesheet only once and destroys the map with the component', async () => {
    const primero = crear({ latitudDestino: -33.02, longitudDestino: -71.55 });
    await esperarMapa(primero);
    const segundo = TestBed.createComponent(MapaEntregaComponent);
    segundo.componentRef.setInput('direccionDestino', DIRECCION);
    segundo.componentRef.setInput('latitudDestino', -33.1);
    segundo.componentRef.setInput('longitudDestino', -71.6);
    await esperarMapa(segundo, 2);

    expect(document.head.querySelectorAll('link[data-leaflet]').length).toBe(1);

    primero.destroy();
    expect(mocks.mapa.remove).toHaveBeenCalledTimes(1);
  });

  it('creates the map when the coordinates arrive after the first render', async () => {
    const fixture = crear({});
    await estabilizar(fixture);
    expect(mocks.crearMapa).not.toHaveBeenCalled();

    fixture.componentRef.setInput('latitudDestino', -33.02);
    fixture.componentRef.setInput('longitudDestino', -71.55);

    await esperarMapa(fixture);
    expect(document.head.querySelectorAll('link[data-leaflet]').length).toBe(1);
  });
});
