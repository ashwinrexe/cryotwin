import { readFileSync } from 'node:fs'
import { spawn } from 'node:child_process'

// Read only the Neon database setting. Never put credentials in command arguments.
const file = readFileSync(new URL('../.env.local', import.meta.url), 'utf8')
const raw = file.match(/^DATABASE_URL_UNPOOLED=(.+)$/m)?.[1].trim().replace(/^['"]|['"]$/g, '')
if (!raw || !/^postgres(ql)?:\/\//.test(raw)) throw Error('Pull Neon credentials with neon env pull.')
const db = new URL(raw)
const env = {
  ...process.env,
  SPRING_DATASOURCE_URL: 'jdbc:postgresql://' + db.host + db.pathname + '?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory',
  SPRING_DATASOURCE_USERNAME: decodeURIComponent(db.username),
  SPRING_DATASOURCE_PASSWORD: decodeURIComponent(db.password),
}
const child = spawn('./mvnw', ['spring-boot:run'], {
  cwd: new URL('../backend/', import.meta.url), env, stdio: 'inherit',
})
child.on('exit', code => { process.exitCode = code ?? 1 })
