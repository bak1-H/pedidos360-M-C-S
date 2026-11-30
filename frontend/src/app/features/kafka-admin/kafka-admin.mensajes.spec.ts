import { formatearValor } from './kafka-admin.mensajes';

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
