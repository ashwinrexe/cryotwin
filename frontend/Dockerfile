FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
ARG VITE_API_URL=http://localhost:5173
ARG VITE_WS_URL=ws://localhost:5173/ws/telemetry
RUN npm run build

FROM nginx:stable-alpine
ENV BACKEND_PORT=8080
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /build/dist/ /usr/share/nginx/html/
EXPOSE 80
