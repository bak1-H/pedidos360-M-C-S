import { acortarClave, acortarHeader, formatearValor, motivoDlt, resumirValor } from './kafka-admin.mensajes';

describe('formatearValor', () => {
  it('returns the raw value when formatting is off', () => {
    expect(formatearValor('{"a":1}', false)).toBe('{"a":1}');
  });

  it('pretty prints valid JSON when formatting is on', () => {
    expect(formatearValor('{"a":1,"b":[2]}', true)).toBe('{\n  "a": 1,\n  "b": [\n    2\n  ]\n}');
  });

  it('keeps invalid or truncated JSON untouched', () => {
    expect(formatearValor('{"a":1', true)).toBe('{"a":1');
    expect(formatearValor('texto plano', true)).toBe('texto plano');
  });

  it('shows a placeholder for tombstones', () => {
    expect(formatearValor(null, true)).toBe('(sin valor)');
  });
});

describe('resumirValor', () => {
  it('summarizes domain events by type, state and destination', () => {
    const valor = '{"tipo":"PEDIDO_CREADO","estado":"CREADO","direccionDestino":"Av. Apoquindo 3000"}';
    expect(resumirValor(valor)).toBe('PEDIDO_CREADO · CREADO · Av. Apoquindo 3000');
  });

  it('falls back to the raw value for JSON without event fields or invalid JSON', () => {
    expect(resumirValor('{"roto": true}')).toBe('{"roto": true}');
    expect(resumirValor('texto plano')).toBe('texto plano');
  });

  it('shortens long raw values and handles tombstones', () => {
    expect(resumirValor('x'.repeat(200))).toHaveLength(90);
    expect(resumirValor(null)).toBe('(sin valor)');
  });
});

describe('acortarClave', () => {
  it('keeps short keys and shortens long ones', () => {
    expect(acortarClave('p1')).toBe('p1');
    expect(acortarClave('ae123bc4-3e91-47ac-9c2c-ac3028a814a5')).toBe('ae123bc4-3e9…');
    expect(acortarClave(null)).toBe('—');
  });
});

describe('motivoDlt', () => {
  it('extracts the root cause message from the dead letter headers', () => {
    const headers = {
      'kafka_dlt-exception-message':
        'Listener failed; Caused by: com.pedidos360.consumer.PayloadInvalidoException: Campos inválidos en PedidoEventoKafka',
    };
    expect(motivoDlt(headers)).toBe('Campos inválidos en PedidoEventoKafka');
  });

  it('returns null for regular messages', () => {
    expect(motivoDlt({ origen: 'pedidos' })).toBeNull();
  });
});

describe('acortarHeader', () => {
  it('shortens stack traces and keeps short values', () => {
    expect(acortarHeader('a'.repeat(1000))).toHaveLength(300);
    expect(acortarHeader('pedidos')).toBe('pedidos');
  });
});
