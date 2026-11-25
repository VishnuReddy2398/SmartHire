# ==============================================================================
# SmartHire AI - Frontend Multi-stage Production Dockerfile
# ==============================================================================
FROM node:20-alpine AS build
WORKDIR /app

COPY package*.json ./
RUN npm ci --prefer-offline --no-audit

COPY . .
RUN npm run build -- --configuration production

# Production Nginx runtime
FROM nginx:1.25-alpine
COPY --from=build /app/dist/smarthire-frontend/browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=3s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://localhost:80/ || exit 1

CMD ["nginx", "-g", "daemon off;"]
