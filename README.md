# Pedidos360

Pedidos360 es un sistema de microservicios Spring Boot (usuarios, pedidos, envíos, notificaciones y los administradores de RabbitMQ y Kafka) detrás de un BFF y un frontend Angular; se levanta completo con `docker compose up --build` (Docker Desktop con al menos 4 GB de memoria asignada; el `Dockerfile` raíz compila todos los módulos en un solo build de Maven), que incluye `docker-compose.rabbitmq.yml` (clúster RabbitMQ de 2 nodos) y `docker-compose.kafka.yml` (3 ZooKeeper, 3 brokers y Kafka UI en `localhost:8090`) y conecta los servicios a `kafka1:9092,kafka2:9092,kafka3:9092`. Kafka transporta los eventos de dominio de forma asíncrona: pedidos publica en `pedidos360.pedidos.eventos` y envíos en `pedidos360.envios.tracking`, usando el `pedidoId` como clave para conservar el orden por pedido; cada grupo de consumidores procesa por separado, valida el payload, reintenta con backoff exponencial y envía los mensajes inválidos o agotados al tópico `.DLT` correspondiente. RabbitMQ corre como clúster de dos nodos (`rabbitmq` y `rabbitmq2` en local, `rabbit1` y `rabbit2` en `deploy/docker-compose.prod.yml`) con política `ha-all` para las colas de dominio y una DLQ por cola. La seguridad sigue un modelo de gateway: API Gateway y el BFF validan el JWT emitido por Microsoft Entra ID (firma, emisor, audiencia y roles por ruta), mientras que en producción los microservicios internos no publican puertos fuera de la red de Docker y solo aceptan llamadas del BFF autenticadas con el encabezado `X-Internal-Token`, por lo que el JWT no se reenvía ni se vuelve a validar en cada servicio.

| Tópico | Particiones | Réplicas | Cleanup / retención | Productor | Grupos consumidores |
| --- | --- | --- | --- | --- | --- |
| `pedidos360.pedidos.eventos` | 3 | 3 | delete / 7 días | pedidos-service | `notificaciones-analitica`, `pedidos-auditoria` |
| `pedidos360.envios.tracking` | 3 | 3 | compact,delete / 3 días | envios-service | `notificaciones-analitica`, `pedidos-tracking` |
| `pedidos360.pedidos.eventos.DLT` | 3 | 3 | delete / 14 días | pedidos-service, notificaciones-service | `notificaciones-analitica-dlt` |
| `pedidos360.envios.tracking.DLT` | 3 | 3 | delete / 14 días | pedidos-service, notificaciones-service | `pedidos-tracking-dlt`, `notificaciones-analitica-dlt` |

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
| Brokers Kafka (red de Docker) | kafka1:9092, kafka2:9092, kafka3:9092 |

En la nube (EC2 + Caddy) el frontend queda en `https://<ip-publica>.nip.io`, RabbitMQ Management en `/rabbitmq/` y Kafka UI en `/kafka-ui`; la API se consume por API Gateway (`https://<api-id>.execute-api.us-west-2.amazonaws.com/bff`). Las variables de producción están en `.env.example`.

## Comandos

```bash
docker compose -f docker-compose.rabbitmq.yml up -d   # solo el clúster RabbitMQ
docker compose -f docker-compose.kafka.yml up -d      # solo Kafka (3 ZooKeeper, 3 brokers, Kafka UI)
docker compose up -d --build                          # sistema completo
docker compose down                                   # detener todo
mvn -q package -DskipTests                            # compilar el backend
cd frontend && npm ci && npm run build                # compilar el frontend
bash deploy/aws/deploy.sh                             # desplegar en AWS
```
