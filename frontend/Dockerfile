# ==============================================================================
# SmartHire AI - Frontend Multi-stage Production Dockerfile
# ==============================================================================
FROM node:20-alpine AS build
WORKDIR /app

COPY package*.json ./
RUN npm ci --prefer-offline --no-audit

COPY . .
RUN npm run build -- --configuration production

# Unprivileged non-root Nginx runtime (listens on 8080)
FROM nginxinc/nginx-unprivileged:1.25-alpine
COPY --from=build /app/dist/smarthire-frontend/browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://127.0.0.1:8080/ || exit 1

CMD ["nginx", "-g", "daemon off;"]
