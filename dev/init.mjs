// Generate local runtime files only. No Docker, network or database operations.
import { randomBytes } from 'node:crypto'
import { chmodSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { hashSync } from 'bcryptjs'

process.chdir(fileURLToPath(new URL('.', import.meta.url)))
const home = '.local'
mkdirSync(home, { recursive: true, mode: 0o700 })
const secret = (bytes = 18) => randomBytes(bytes).toString('hex')
const save = (name, text, flag = 'w') =>
  writeFileSync(home + '/' + name, text + '\n', { mode: 0o600, flag })

// Reuse the same credentials, project name and port offset after a git pull.
const state = home + '/identity.json'
if (!existsSync(state)) {
  if (existsSync(home + '/compose.env')) throw Error('请先找回原 identity.json，避免连接到新的空库。')
  const offset = Number(process.argv[2] ?? 0)
  if (!Number.isInteger(offset) || offset < 0 || offset > 30000) throw Error('端口偏移须为 0–30000 的整数')
  const id = { offset, instance: secret(5), login: secret(9), token: secret(32) }
  for (const service of ['db', 'root', 'redis', 'mq', 'graph', 'mongo']) id[service] = secret()
  save('identity.json', JSON.stringify(id, null, 2), 'wx')
}
const id = JSON.parse(readFileSync(state, 'utf8'))
if (process.argv[2] && Number(process.argv[2]) !== id.offset) {
  throw Error('此目录已初始化。复用原端口请省略偏移参数，另建环境请使用独立克隆。')
}
const ports = { mysql: 13306, redis: 16379, mq: 15673, graph: 17687, mongo: 27018,
  main: 8080, quality: 8083, ai: 8087, ui: 32001 }
for (const key of Object.keys(ports)) ports[key] += id.offset
const env = ['QD_INSTANCE=' + id.instance]
for (const service of ['db', 'root', 'redis', 'mq', 'graph', 'mongo']) {
  env.push('QD_' + service.toUpperCase() + '_PASSWORD=' + id[service])
}
for (const service of ['mysql', 'redis', 'mq', 'graph', 'mongo']) {
  env.push('QD_' + service.toUpperCase() + '_PORT=' + ports[service])
}
save('compose.env', env.join('\n'))
if (!existsSync(home + '/02-local.sql')) {
  save('02-local.sql', `USE qdata;
UPDATE system_user SET password='${hashSync(id.login, 10)}' WHERE user_id=1 AND user_name='admin';
UPDATE system_user SET status='1' WHERE user_id<>1;
UPDATE system_job SET status='1';
UPDATE quartz_job SET status='1';`, 'wx')
}
// Linux containers read this single bind-mounted file as the mysql user.
// The containing directory stays private and the SQL contains only a password hash.
if (process.platform !== 'win32') chmodSync(home + '/02-local.sql', 0o644)
save('application.properties', `server.address=127.0.0.1
spring.quartz.auto-startup=false
qdata.mask.multiple=true
qdata.embedded-redis.enabled=false
user.password.universalPassword=
token.secret=${id.token}
mysql.url=jdbc:mysql://127.0.0.1:${ports.mysql}/qdata?useUnicode=true&characterEncoding=utf8&zeroDateTimeBehavior=convertToNull&useSSL=true&serverTimezone=GMT%2B8
mysql.username=qdev
mysql.password=${id.db}
spring.redis.port=${ports.redis}
spring.redis.password=${id.redis}
spring.data.redis.port=${ports.redis}
spring.data.redis.password=${id.redis}
ds.redis.port=${ports.redis}
ds.redis.password=${id.redis}
ds.redis.database=1
spring.rabbitmq.port=${ports.mq}
spring.rabbitmq.username=qdev
spring.rabbitmq.password=${id.mq}
spring.data.neo4j.uri=bolt://127.0.0.1:${ports.graph}
spring.data.neo4j.username=neo4j
spring.data.neo4j.password=${id.graph}
spring.neo4j.uri=bolt://127.0.0.1:${ports.graph}
spring.neo4j.authentication.username=neo4j
spring.neo4j.authentication.password=${id.graph}
spring.data.mongodb.uri=mongodb://qdev:${id.mongo}@127.0.0.1:${ports.mongo}/data?authSource=admin
ds.base_url=http://127.0.0.1:1/disabled
ds.quality_url=http://127.0.0.1:${ports.quality}/quality/qualityTaskExecutor/runExecuteTask
ds.mc_url=http://127.0.0.1:${ports.main}/mc/taskExecutor/runExecuteTask
path.quality_url=http://127.0.0.1:${ports.quality}/quality/qualityTaskExecutor
path.mc_url=http://127.0.0.1:${ports.main}/mc/taskExecutor`)
const flags = readFileSync('java.args', 'utf8').trim()
for (const service of ['main', 'quality', 'ai']) {
  const scheduler = service === 'main' && process.env.QDATA_DEV_QUARTZ === '1' ? `
-Dspring.quartz.auto-startup=true
-Dspring.quartz.job-store-type=jdbc
-Dspring.quartz.jdbc.initialize-schema=never
-Dspring.quartz.scheduler-name=QDataMain
-Dspring.quartz.properties.org.quartz.jobStore.tablePrefix=qrtz_
-Dqdata.quality.scheduler=QUARTZ` : ''
  save(service + '.args', flags + '\n-Dserver.port=' + ports[service] + scheduler)
}
save('ui.env', `QDATA_UI_PORT=${ports.ui}
QDATA_MAIN_PORT=${ports.main}
QDATA_AI_PORT=${ports.ai}
VITE_APP_WEBSOCKET_API=ws://127.0.0.1:${ports.main}`)
console.log('qdata-dev-' + id.instance, ports)
console.log('本地账号 admin，首次密码见 dev/.local/identity.json 的 login 字段。切勿分享该文件。')
