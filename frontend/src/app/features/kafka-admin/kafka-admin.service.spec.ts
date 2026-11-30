import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { appSettings } from '../../core/config/app-settings';
import { KafkaAdminService } from './kafka-admin.service';

describe('KafkaAdminService', () => {
  const base = `${appSettings.bffApiUrl.replace(/\/$/, '')}/kafka-admin`;
  let servicio: KafkaAdminService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(KafkaAdminService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists topics', () => {
    servicio.listarTopicos().subscribe();

    const req = http.expectOne(`${base}/topicos`);
    expect(req.request.method).toBe('GET');
    req.flush([]);
  });

  it('looks up a topic by encoded name', () => {
    servicio.obtenerTopico('a b/c').subscribe();

    const req = http.expectOne(`${base}/topicos/a%20b%2Fc`);
    expect(req.request.method).toBe('GET');
    req.flush({});
  });

  it('creates a topic', () => {
    const cuerpo = { nombre: 'pedidos.nuevo', particiones: 3, replicas: 1 };
    servicio.crearTopico(cuerpo).subscribe();

    const req = http.expectOne(`${base}/topicos`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(cuerpo);
    req.flush({});
  });

  it('changes the topic configuration with PUT', () => {
    const cuerpo = { establecer: { 'retention.ms': '1000' } };
    servicio.cambiarConfiguracion('t.a', cuerpo).subscribe();

    const req = http.expectOne(`${base}/topicos/t.a/configuracion`);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual(cuerpo);
    req.flush({});
  });

  it('requests the latest messages with the limit', () => {
    servicio.obtenerMensajes('t.a', 50).subscribe();

    const req = http.expectOne((peticion) => peticion.url === `${base}/topicos/t.a/mensajes`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('limite')).toBe('50');
    expect(req.request.params.has('particion')).toBe(false);
    req.flush([]);
  });

  it('adds the partition filter and encodes the topic name', () => {
    servicio.obtenerMensajes('a b', 10, 2).subscribe();

    const req = http.expectOne((peticion) => peticion.url === `${base}/topicos/a%20b/mensajes`);
    expect(req.request.params.get('particion')).toBe('2');
    req.flush([]);
  });

  it('increases partitions', () => {
    servicio.aumentarParticiones('t.a', { total: 6 }).subscribe();

    const req = http.expectOne(`${base}/topicos/t.a/particiones`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ total: 6 });
    req.flush({});
  });

  it('deletes a topic', () => {
    servicio.eliminarTopico('t.a').subscribe();

    const req = http.expectOne(`${base}/topicos/t.a`);
    expect(req.request.method).toBe('DELETE');
    req.flush(null, { status: 204, statusText: 'No Content' });
  });

  it('lists groups and reads one by encoded id', () => {
    servicio.listarGrupos().subscribe();
    http.expectOne(`${base}/grupos`).flush([]);

    servicio.obtenerGrupo('g 1').subscribe();
    const req = http.expectOne(`${base}/grupos/g%201`);
    expect(req.request.method).toBe('GET');
    req.flush({});
  });

  it('resets offsets', () => {
    servicio.resetearOffsets('g1', { destino: 'latest', topico: 't.a' }).subscribe();

    const req = http.expectOne(`${base}/grupos/g1/reset-offsets`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ destino: 'latest', topico: 't.a' });
    req.flush([]);
  });

  it('describes the cluster', () => {
    servicio.describirCluster().subscribe();

    const req = http.expectOne(`${base}/cluster`);
    expect(req.request.method).toBe('GET');
    req.flush({});
  });
});
