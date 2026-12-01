import { HttpClient, HttpParams } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Subject, catchError, distinctUntilChanged, map, of, switchMap, timer } from 'rxjs';

export interface Coordenadas {
  latitud: number;
  longitud: number;
}

export interface SugerenciaDireccion {
  etiqueta: string;
  coordenadas: Coordenadas;
}

interface PropiedadesPhoton {
  name?: string;
  street?: string;
  housenumber?: string;
  district?: string;
  city?: string;
  state?: string;
}

interface RespuestaPhoton {
  features: { geometry: { coordinates: [number, number] }; properties: PropiedadesPhoton }[];
}

const URL_PHOTON = 'https://photon.komoot.io/api/';
const MINIMO_CARACTERES = 4;
const ESPERA_MS = 300;
const MAXIMO_SUGERENCIAS = 5;
const CENTRO_CHILE = { lat: '-33.45', lon: '-70.66' };
const CAJA_CHILE = '-75.7,-56.0,-66.4,-17.5';

export function etiquetaDeSugerencia(propiedades: PropiedadesPhoton): string {
  const calle = [propiedades.street ?? propiedades.name, propiedades.housenumber].filter(Boolean).join(' ');
  const partes = [calle, propiedades.district, propiedades.city, propiedades.state].filter(
    (parte): parte is string => !!parte,
  );

  return partes.filter((parte, indice) => partes.findIndex((otra) => otra.toLowerCase() === parte.toLowerCase()) === indice).join(', ');
}

@Component({
  selector: 'app-autocompletar-direccion',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './autocompletar-direccion.component.html',
  styleUrl: './autocompletar-direccion.component.scss',
})
export class AutocompletarDireccionComponent {
  readonly control = input.required<FormControl<string>>();
  readonly inputId = input.required<string>();
  readonly placeholder = input('');
  readonly coordenadasCambio = output<Coordenadas | null>();

  private readonly http = inject(HttpClient);
  private readonly consultas = new Subject<string>();

  protected readonly sugerencias = signal<SugerenciaDireccion[]>([]);
  protected readonly abierto = signal(false);
  protected readonly activa = signal(-1);
  protected readonly expandido = computed(() => this.abierto() && this.sugerencias().length > 0);
  protected readonly listaId = computed(() => `${this.inputId()}-lista`);
  protected readonly opcionActivaId = computed(() => (this.expandido() && this.activa() >= 0 ? this.opcionId(this.activa()) : null));

  constructor() {
    const suscripcion = this.consultas
      .pipe(
        map((texto) => texto.trim()),
        distinctUntilChanged(),
        switchMap((texto) =>
          texto.length < MINIMO_CARACTERES ? of([]) : timer(ESPERA_MS).pipe(switchMap(() => this.buscar(texto))),
        ),
      )
      .subscribe((resultado) => {
        this.sugerencias.set(resultado);
        this.activa.set(-1);
        this.abierto.set(resultado.length > 0);
      });

    inject(DestroyRef).onDestroy(() => suscripcion.unsubscribe());
  }

  protected opcionId(indice: number): string {
    return `${this.inputId()}-opcion-${indice}`;
  }

  protected alEscribir(texto: string): void {
    this.coordenadasCambio.emit(null);
    this.consultas.next(texto);
  }

  protected alPresionarTecla(evento: KeyboardEvent): void {
    const total = this.sugerencias().length;

    switch (evento.key) {
      case 'ArrowDown':
      case 'ArrowUp':
        if (!total) {
          return;
        }
        evento.preventDefault();
        this.abierto.set(true);
        this.activa.update((actual) =>
          evento.key === 'ArrowDown' ? (actual + 1) % total : (actual <= 0 ? total : actual) - 1,
        );
        break;
      case 'Enter':
        if (this.expandido() && this.activa() >= 0) {
          evento.preventDefault();
          this.elegir(this.sugerencias()[this.activa()]);
        }
        break;
      case 'Escape':
        if (this.expandido()) {
          evento.preventDefault();
          this.cerrar();
        }
        break;
    }
  }

  protected elegir(sugerencia: SugerenciaDireccion): void {
    this.control().setValue(sugerencia.etiqueta);
    this.control().markAsDirty();
    this.coordenadasCambio.emit(sugerencia.coordenadas);
    this.descartar();
  }

  protected descartar(): void {
    this.consultas.next('');
  }

  protected cerrar(): void {
    this.abierto.set(false);
    this.activa.set(-1);
  }

  private buscar(texto: string) {
    const params = new HttpParams()
      .set('q', texto)
      .set('limit', MAXIMO_SUGERENCIAS)
      .set('lat', CENTRO_CHILE.lat)
      .set('lon', CENTRO_CHILE.lon)
      .set('bbox', CAJA_CHILE);

    return this.http.get<RespuestaPhoton>(URL_PHOTON, { params }).pipe(
      map((respuesta) =>
        respuesta.features
          .slice(0, MAXIMO_SUGERENCIAS)
          .map((feature) => ({
            etiqueta: etiquetaDeSugerencia(feature.properties),
            coordenadas: { latitud: feature.geometry.coordinates[1], longitud: feature.geometry.coordinates[0] },
          }))
          .filter((sugerencia) => sugerencia.etiqueta),
      ),
      catchError(() => of([])),
    );
  }
}
