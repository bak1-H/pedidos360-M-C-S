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

const LARGO_RESUMEN = 90;

export function resumirValor(valor: string | null): string {
  if (valor === null) {
    return '(sin valor)';
  }

  try {
    const evento = JSON.parse(valor);
    const campos = [evento?.tipo, evento?.estado ?? evento?.estadoEnvio, evento?.direccionDestino];
    const partes = campos.filter((campo): campo is string => typeof campo === 'string' && campo.length > 0);
    if (partes.length) {
      return partes.join(' · ');
    }
  } catch {
    return recortar(valor, LARGO_RESUMEN);
  }
  return recortar(valor, LARGO_RESUMEN);
}

export function acortarClave(clave: string | null): string {
  return clave === null ? '—' : recortar(clave, 13);
}

function recortar(texto: string, largo: number): string {
  return texto.length > largo ? `${texto.slice(0, largo - 1)}…` : texto;
}
