# Pedidos360 Frontend

Aplicación Angular que inicia sesión con Microsoft Entra ID (MSAL) y consume el BFF. En local corre en http://localhost:4200 y llama al BFF en http://localhost:8080; en la nube se publica detrás de Caddy y llama a API Gateway (`API_BASE_URL`, ver `.env.example` en la raíz).

```bash
npm ci
npm start                    # http://localhost:4200 (requiere el backend levantado)
npm run build                # build de producción en dist/
npm test -- --watch=false    # pruebas unitarias
```

Con Docker se levanta junto al backend desde la raíz con `docker compose up -d --build`.
