import { defineConfig } from '@playwright/test'

const baseURL = 'http://localhost:5174'
const api = 'http://127.0.0.1:18767'

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  timeout: 60000,
  use: {
    baseURL, channel: 'chrome', viewport: { width: 1366, height: 900 },
    screenshot: 'only-on-failure',
  },
  webServer: [
    {
      cwd: '../backend',
      command: './mvnw -ntp spring-boot:run -Dspring-boot.run.profiles=dev',
      env: {
        PORT: '18767', SERVER_ADDRESS: '127.0.0.1', CORS_ALLOWED_ORIGINS: baseURL,
        SPRING_DATASOURCE_URL: 'jdbc:h2:mem:e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE',
        SPRING_DATASOURCE_USERNAME: 'sa', SPRING_DATASOURCE_PASSWORD: '',
      },
      url: api + '/api/health', timeout: 120000,
    },
    {
      command: 'npm run dev -- --port 5174',
      env: { VITE_API_URL: api, VITE_WS_URL: 'ws://127.0.0.1:18767/ws/telemetry' },
      url: baseURL,
    },
  ],
})
