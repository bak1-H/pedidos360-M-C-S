import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { appSettings } from '../config/app-settings';
import { BffService, CrearPedidoRequest } from './bff.service';

describe('BffService', () => {
  const base = appSettings.bffApiUrl.replace(/\/$/, '');
  let servicio: BffService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(BffService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('updates a pedido with PUT and the request body', () => {
    const request: CrearPedidoRequest = {
      direccionOrigen: 'Origen 1',
      direccionDestino: 'Destino 2',
      detalles: [{ descripcion: 'Caja', cantidad: 1, valorDeclarado: 10 }],
      paquete: { pesoKg: 1, alturaCm: 1, anchoCm: 1, largoCm: 1, tipo: 'CAJA' },
    };

    servicio.actualizarPedido('p1', request).subscribe();

    const req = http.expectOne(`${base}/pedidos/p1`);
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual(request);
    req.flush({ id: 'p1', estado: 'CREADO', direccionOrigen: 'Origen 1', direccionDestino: 'Destino 2' });
  });

  it('deletes a pedido', () => {
    servicio.eliminarPedido('p1').subscribe();

    const req = http.expectOne(`${base}/pedidos/p1`);
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });

  it('deletes an envio', () => {
    servicio.eliminarEnvio('e1').subscribe();

    const req = http.expectOne(`${base}/envios/e1`);
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });

  it('deletes a usuario', () => {
    servicio.eliminarUsuario('u1').subscribe();

    const req = http.expectOne(`${base}/usuarios/u1`);
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });
});
