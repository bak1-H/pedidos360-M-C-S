export const PATRON_NOMBRE_KAFKA = /^[A-Za-z0-9._-]{1,249}$/;

export const DESTINOS_OFFSETS = ['earliest', 'latest'] as const;
export type DestinoOffsets = (typeof DESTINOS_OFFSETS)[number];

export interface TopicoResumen {
  nombre: string;
  particiones: number;
  factorReplicacion: number;
  protegido: boolean;
}

export interface Particion {
  id: number;
  lider: number | null;
  replicas: number[];
  isr: number[];
}

export interface TopicoDetalle {
  nombre: string;
  protegido: boolean;
  particiones: Particion[];
  configuracion: Record<string, string>;
}

export interface CrearTopicoRequest {
  nombre: string;
  particiones?: number;
  replicas?: number;
  configuracion?: Record<string, string>;
}

export interface CambiarConfiguracionRequest {
  establecer?: Record<string, string>;
  eliminar?: string[];
}

export interface AumentarParticionesRequest {
  total: number;
}

export interface GrupoResumen {
  id: string;
  estado: string;
}

export interface Miembro {
  miembroId: string;
  clienteId: string;
  host: string;
  asignacion: string[];
}

export interface OffsetParticion {
  topico: string;
  particion: number;
  offsetConfirmado: number;
  offsetFinal: number;
  lag: number;
}

export interface GrupoDetalle {
  id: string;
  estado: string;
  miembros: Miembro[];
  offsets: OffsetParticion[];
  lagTotal: number;
}

export interface ResetOffsetsRequest {
  destino: DestinoOffsets;
  topico?: string;
}

export interface Nodo {
  id: number;
  host: string;
  puerto: number;
  rack: string | null;
}

export const LIMITES_MENSAJES = [10, 20, 50, 100] as const;

export interface MensajeKafka {
  particion: number;
  offset: number;
  timestamp: string;
  clave: string | null;
  valor: string | null;
  truncado: boolean;
  headers: Record<string, string | null>;
}

export interface Cluster {
  clusterId: string;
  controlador: Nodo | null;
  brokers: Nodo[];
}
