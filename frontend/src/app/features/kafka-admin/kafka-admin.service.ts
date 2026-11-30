import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { appSettings } from '../../core/config/app-settings';
import {
  AumentarParticionesRequest,
  CambiarConfiguracionRequest,
  Cluster,
  CrearTopicoRequest,
  GrupoDetalle,
  GrupoResumen,
  MensajeKafka,
  OffsetParticion,
  ResetOffsetsRequest,
  TopicoDetalle,
  TopicoResumen,
} from './kafka-admin.models';

@Injectable({
  providedIn: 'root',
})
export class KafkaAdminService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${appSettings.bffApiUrl.replace(/\/$/, '')}/kafka-admin`;

  listarTopicos(): Observable<TopicoResumen[]> {
    return this.http.get<TopicoResumen[]>(`${this.baseUrl}/topicos`);
  }

  obtenerTopico(nombre: string): Observable<TopicoDetalle> {
    return this.http.get<TopicoDetalle>(`${this.baseUrl}/topicos/${encodeURIComponent(nombre)}`);
  }

  crearTopico(request: CrearTopicoRequest): Observable<TopicoResumen> {
    return this.http.post<TopicoResumen>(`${this.baseUrl}/topicos`, request);
  }

  cambiarConfiguracion(nombre: string, request: CambiarConfiguracionRequest): Observable<TopicoDetalle> {
    return this.http.put<TopicoDetalle>(`${this.baseUrl}/topicos/${encodeURIComponent(nombre)}/configuracion`, request);
  }

  aumentarParticiones(nombre: string, request: AumentarParticionesRequest): Observable<TopicoDetalle> {
    return this.http.post<TopicoDetalle>(`${this.baseUrl}/topicos/${encodeURIComponent(nombre)}/particiones`, request);
  }

  eliminarTopico(nombre: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/topicos/${encodeURIComponent(nombre)}`);
  }

  obtenerMensajes(nombre: string, limite: number, particion?: number): Observable<MensajeKafka[]> {
    let params = new HttpParams().set('limite', limite);

    if (particion !== undefined) {
      params = params.set('particion', particion);
    }

    return this.http.get<MensajeKafka[]>(`${this.baseUrl}/topicos/${encodeURIComponent(nombre)}/mensajes`, { params });
  }

  listarGrupos(): Observable<GrupoResumen[]> {
    return this.http.get<GrupoResumen[]>(`${this.baseUrl}/grupos`);
  }

  obtenerGrupo(id: string): Observable<GrupoDetalle> {
    return this.http.get<GrupoDetalle>(`${this.baseUrl}/grupos/${encodeURIComponent(id)}`);
  }

  resetearOffsets(id: string, request: ResetOffsetsRequest): Observable<OffsetParticion[]> {
    return this.http.post<OffsetParticion[]>(`${this.baseUrl}/grupos/${encodeURIComponent(id)}/reset-offsets`, request);
  }

  describirCluster(): Observable<Cluster> {
    return this.http.get<Cluster>(`${this.baseUrl}/cluster`);
  }
}
