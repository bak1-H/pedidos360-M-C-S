# Pedidos360

Plataforma de pedidos y envíos con microservicios Spring Boot, un BFF, un frontend Angular, RabbitMQ, Kafka y login con Microsoft Entra ID.

## Requisitos

- Docker Desktop encendido, con al menos 4 GB de memoria asignada.
- Git.
- No necesitas Java, Node ni un archivo `.env` para probar en local.

## Probar en local paso a paso

1. Clona el repositorio y entra a la carpeta:
   ```bash
   git clone https://github.com/bak1-H/pedidos360-M-C-S.git
   cd pedidos360-M-C-S
   ```
2. Levanta todo el sistema. La primera vez tarda varios minutos porque compila el backend y el frontend:
   ```bash
   docker compose up -d --build
   ```
3. Revisa que todo esté arriba. Los servicios Spring tardan 1 a 2 minutos más en quedar listos:
   ```bash
   docker compose ps
   ```
4. Abre http://localhost:4200, presiona "Iniciar sesión" y entra con el usuario de prueba de Microsoft Entra ID indicado en `.env.example`.
5. Crea un pedido desde la pantalla de pedidos.
6. Mira el mensaje en RabbitMQ: entra a http://localhost:15672 (usuario `guest`, contraseña `guest`), pestaña Queues, cola `notificaciones.pedido.creado`. El consumidor lo procesa al instante, así que se ve como un pico en el gráfico Message rates.
7. Mira el evento en Kafka: entra a http://localhost:8090, Topics, `pedidos360.pedidos.eventos`, pestaña Messages.
8. Prueba la DLQ: en RabbitMQ abre la cola `notificaciones.pedido.creado`, sección Publish message, envía el payload `{"roto": true}` y revisa el gráfico de la cola `notificaciones.pedido.creado.dlq`: el mensaje inválido se rechaza, llega a la DLQ y su consumidor lo registra.
9. Detén todo al terminar:
   ```bash
   docker compose down
   ```

En local las bases de datos son H2 en memoria, así que los datos se borran al detener los contenedores, y la creación de usuarios en Entra ID desde `/usuarios` está desactivada.

## Puertos y URLs (local)

| Componente | URL / puerto |
| --- | --- |
| Frontend Angular | http://localhost:4200 |
| BFF | http://localhost:8080 |
| usuarios / pedidos / envíos / notificaciones | 8081 / 8082 / 8083 / 8084 |
| rabbit-admin-service / kafka-admin-service | 8085 / 8086 |
| RabbitMQ AMQP | localhost:5672 |
| RabbitMQ Management (nodo 1 / nodo 2) | http://localhost:15672 / http://localhost:15673 (guest / guest) |
| Kafka UI | http://localhost:8090 |
| Brokers Kafka desde el equipo | localhost:29092, localhost:29093, localhost:29094 |

## Levantar solo los clústeres

```bash
docker compose -f docker-compose.rabbitmq.yml up -d   # clúster RabbitMQ de 2 nodos
docker compose -f docker-compose.kafka.yml up -d      # 3 ZooKeeper, 3 brokers y Kafka UI
```

## Compilar sin Docker

```bash
./mvnw clean verify                                    # backend (Java 21)
cd frontend && npm ci && npm run build                 # frontend (Node 22)
```

## Nube

En AWS el frontend queda en `https://<ip-publica>.nip.io`, RabbitMQ Management en `/rabbitmq/` y Kafka UI en `/kafka-ui`, y la API se consume por API Gateway (`https://<api-id>.execute-api.us-west-2.amazonaws.com/bff`). Cada push a `master` pasa por GitHub Actions (CI) y, si queda en verde, se despliega en la EC2 (CD); también se puede desplegar a mano con `bash deploy/aws/deploy.sh`. Las variables de producción están en `.env.example`.

## Arquitectura

Pedidos360 es un sistema de microservicios Spring Boot (usuarios, pedidos, envíos, notificaciones y los administradores de RabbitMQ y Kafka) detrás de un BFF y un frontend Angular; se levanta completo con `docker compose up --build` (Docker Desktop con al menos 4 GB de memoria asignada; el `Dockerfile` raíz compila todos los módulos en un solo build de Maven), que incluye `docker-compose.rabbitmq.yml` (clúster RabbitMQ de 2 nodos) y `docker-compose.kafka.yml` (3 ZooKeeper, 3 brokers y Kafka UI en `localhost:8090`) y conecta los servicios a `kafka1:9092,kafka2:9092,kafka3:9092`. Kafka transporta los eventos de dominio de forma asíncrona: pedidos publica en `pedidos360.pedidos.eventos` y envíos en `pedidos360.envios.tracking`, usando el `pedidoId` como clave para conservar el orden por pedido; cada grupo de consumidores procesa por separado, valida el payload, reintenta con backoff exponencial y envía los mensajes inválidos o agotados al tópico `.DLT` correspondiente. RabbitMQ corre como clúster de dos nodos (`rabbitmq` y `rabbitmq2` en local, `rabbit1` y `rabbit2` en `deploy/docker-compose.prod.yml`) con política `ha-all` para las colas de dominio y una DLQ por cola. La seguridad sigue un modelo de gateway: API Gateway y el BFF validan el JWT emitido por Microsoft Entra ID (firma, emisor, audiencia y roles por ruta), mientras que en producción los microservicios internos no publican puertos fuera de la red de Docker y solo aceptan llamadas del BFF autenticadas con el encabezado `X-Internal-Token`, por lo que el JWT no se reenvía ni se vuelve a validar en cada servicio.

| Tópico | Particiones | Réplicas | Cleanup / retención | Productor | Grupos consumidores |
| --- | --- | --- | --- | --- | --- |
| `pedidos360.pedidos.eventos` | 3 | 3 | delete / 7 días | pedidos-service | `notificaciones-analitica`, `pedidos-auditoria` |
| `pedidos360.envios.tracking` | 3 | 3 | compact,delete / 3 días | envios-service | `notificaciones-analitica`, `pedidos-tracking` |
| `pedidos360.pedidos.eventos.DLT` | 3 | 3 | delete / 14 días | pedidos-service, notificaciones-service | `notificaciones-analitica-dlt` |
| `pedidos360.envios.tracking.DLT` | 3 | 3 | delete / 14 días | pedidos-service, notificaciones-service | `pedidos-tracking-dlt`, `notificaciones-analitica-dlt` |
