import { DOCUMENT } from '@angular/common';
import {
  afterRenderEffect,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';

type Leaflet = typeof import('leaflet');

const HOJA_ESTILOS_LEAFLET = 'leaflet.css';
const TILES_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ATRIBUCION =
  '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap</a> contributors';
const COLOR_ORIGEN = '#4a4f5a';
const COLOR_DESTINO = '#c2410c';

@Component({
  selector: 'app-mapa-entrega',
  templateUrl: './mapa-entrega.component.html',
  styleUrl: './mapa-entrega.component.scss',
})
export class MapaEntregaComponent {
  readonly direccionDestino = input.required<string>();
  readonly latitudOrigen = input<number | null | undefined>(null);
  readonly longitudOrigen = input<number | null | undefined>(null);
  readonly latitudDestino = input<number | null | undefined>(null);
  readonly longitudDestino = input<number | null | undefined>(null);

  private readonly documento = inject(DOCUMENT);
  private readonly contenedor = viewChild<ElementRef<HTMLElement>>('contenedor');
  private readonly leaflet = signal<Leaflet | null>(null);
  private cargaIniciada = false;

  protected readonly hayUbicacion = computed(
    () => this.latitudDestino() != null && this.longitudDestino() != null,
  );

  protected readonly etiqueta = computed(() => `Mapa de la entrega a ${this.direccionDestino()}`);

  protected readonly enlaceComoLlegar = computed(
    () =>
      `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(this.direccionDestino())}`,
  );

  constructor() {
    afterRenderEffect(() => {
      if (!this.hayUbicacion() || this.cargaIniciada) {
        return;
      }
      this.cargaIniciada = true;
      void this.cargarLeaflet();
    });

    effect((alLimpiar) => {
      const L = this.leaflet();
      const elemento = this.contenedor()?.nativeElement;
      const latDestino = this.latitudDestino();
      const lngDestino = this.longitudDestino();
      if (!L || !elemento || latDestino == null || lngDestino == null) {
        return;
      }
      const destino = L.latLng(latDestino, lngDestino);
      const latOrigen = this.latitudOrigen();
      const lngOrigen = this.longitudOrigen();
      const origen = latOrigen != null && lngOrigen != null ? L.latLng(latOrigen, lngOrigen) : null;

      const mapa = L.map(elemento);
      L.tileLayer(TILES_URL, { attribution: ATRIBUCION, maxZoom: 19 }).addTo(mapa);
      L.circleMarker(destino, { radius: 9, color: COLOR_DESTINO, fillColor: COLOR_DESTINO, fillOpacity: 0.9 }).addTo(mapa);
      if (origen) {
        L.circleMarker(origen, { radius: 7, color: COLOR_ORIGEN, fillColor: COLOR_ORIGEN, fillOpacity: 0.9 }).addTo(mapa);
        L.polyline([origen, destino], { color: COLOR_ORIGEN, weight: 3, dashArray: '6 6' }).addTo(mapa);
        mapa.fitBounds(L.latLngBounds([origen, destino]), { padding: [24, 24], maxZoom: 16 });
      } else {
        mapa.setView(destino, 15);
      }
      alLimpiar(() => mapa.remove());
    });
  }

  private async cargarLeaflet(): Promise<void> {
    this.cargarHojaDeEstilos();
    const modulo = await import('leaflet');
    this.leaflet.set((modulo as { default?: Leaflet }).default ?? modulo);
  }

  private cargarHojaDeEstilos(): void {
    if (this.documento.querySelector(`link[data-leaflet]`)) {
      return;
    }
    const enlace = this.documento.createElement('link');
    enlace.rel = 'stylesheet';
    enlace.href = HOJA_ESTILOS_LEAFLET;
    enlace.setAttribute('data-leaflet', '');
    this.documento.head.appendChild(enlace);
  }
}
