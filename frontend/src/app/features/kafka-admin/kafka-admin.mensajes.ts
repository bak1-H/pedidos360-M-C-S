export function formatearValor(valor: string | null, formatear: boolean): string {
  if (valor === null) {
    return '(sin valor)';
  }

  if (!formatear) {
    return valor;
  }

  try {
    return JSON.stringify(JSON.parse(valor), null, 2);
  } catch {
    return valor;
  }
}
