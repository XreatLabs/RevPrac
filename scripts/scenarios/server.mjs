import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { appendFileSync, copyFileSync, cpSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'
import mineflayer from 'mineflayer'

const source = resolve('build/smoke/paper-1.21.11')
const dir = mkdtempSync(resolve('build/scenario-'))
const port = Number(process.env.SCENARIO_PORT || 25748)
console.log('Paper test directory', dir)
for (const path of ['paper-1.21.11.jar', 'cache', 'libraries', 'versions', 'eula.txt']) {
  cpSync(join(source, path), join(dir, path), { recursive: true })
}
export const data = join(dir, 'plugins/RevPrac')
mkdirSync(data, { recursive: true })
const jars = readdirSync('build/libs').filter(name => /^RevPrac-.*\.jar$/.test(name) && !name.endsWith('-sources.jar'))
if (jars.length !== 1) throw Error('Expected one RevPrac jar, found ' + jars)
copyFileSync(join('build/libs', jars[0]), join(dir, 'plugins/RevPrac.jar'))
writeFileSync(join(dir, 'server.properties'), [
  'server-ip=127.0.0.1', 'server-port=' + port, 'online-mode=false', 'enforce-secure-profile=false',
  'level-type=minecraft:flat', 'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":3}],"biome":"minecraft:plains"}', 'spawn-protection=0', 'view-distance=4', 'simulation-distance=3',
  'difficulty=normal', 'max-players=64', 'max-tick-time=60000', 'allow-flight=true'
].join('\n') + '\n')
let config = readFileSync('src/main/resources/config.yml', 'utf8')
  .replace('countdown-ticks: 100', 'countdown-ticks: 30')
  .replace('max-duration-ticks: 12000', 'max-duration-ticks: 360')
  .replace('duel-request-expiry-seconds: 30', 'duel-request-expiry-seconds: 10')
  .replace('matchmaking-period-ticks: 20', 'matchmaking-period-ticks: 5')
if (process.env.POSTGRES_PORT) {
  if (!/^\d+$/.test(process.env.POSTGRES_PORT) || !/^[a-f0-9]{48}$/.test(process.env.POSTGRES_PASSWORD)) {
    throw Error('Use postgres.sh to provision the temporary database')
  }
  config = config.replace('backend: sqlite', 'backend: postgresql')
    .replace('jdbc-url: ""', 'jdbc-url: "jdbc:postgresql://127.0.0.1:' + process.env.POSTGRES_PORT + '/postgres"')
    .replace('username: ""', 'username: "postgres"')
    .replace('password: ""', 'password: "' + process.env.POSTGRES_PASSWORD + '"')
}
writeFileSync(join(data, 'config.yml'), config, { mode: 0o600 })
let server
let output = ''
let crashing = false
const clients = new Set()
export const log = () => output
export async function until (condition, label, timeout = 6000) {
  const end = Date.now() + timeout
  do {
    if (condition()) return
    if (server?.exitCode != null) throw Error('Paper exited unexpectedly')
    await sleep(50)
  } while (Date.now() < end)
  throw Error('Timeout: ' + label + '\n' + output.slice(-1500))
}
export async function start () {
  crashing = false
  output = ''
  const profile = process.env.PROFILE ? ['-XX:StartFlightRecording=filename=server.jfr,settings=profile,dumponexit=true'] : []
  server = spawn('java', [...profile, '-XX:ActiveProcessorCount=4', '-Xms512M', '-Xmx1500M', '-jar', 'paper-1.21.11.jar', 'nogui'], { cwd: dir })
  for (const stream of [server.stdout, server.stderr]) stream.on('data', chunk => {
    output += chunk
    appendFileSync(join(dir, 'scenario.log'), chunk)
    if (/ERROR|Exception/.test(chunk)) console.error(chunk.toString().trim().slice(0, 500))
  })
  await until(() => output.includes('Done (') && output.includes('RevPrac enabled'), 'startup', 100000)
}
export async function stop (crash = false) {
  if (!server || server.exitCode != null || server.signalCode != null) return
  const done = once(server, 'exit')
  crashing = crash
  if (crash) server.kill('SIGKILL')
  else server.stdin.write('stop\n')
  const timer = setTimeout(() => server.kill('SIGKILL'), 30000)
  const [code] = await done
  clearTimeout(timer)
  for (const bot of clients) bot.end()
  clients.clear()
  if (!crash && (code !== 0 || /ERROR|Exception/.test(output))) throw Error('Paper reported errors. See ' + dir + '/scenario.log')
}
export async function consoleCommand (command, expected, timeout) {
  const from = output.length
  server.stdin.write(command + '\n')
  if (expected) await until(() => expected.test(output.slice(from)), command, timeout)
  else await sleep(150)
}
export async function connect (username) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port, username, auth: 'offline', hideErrors: true, version: '1.21.11' })
  clients.add(bot)
  bot.messages = []
  bot.on('messagestr', message => {
    bot.messages.push(message)
    if (process.env.VERBOSE) console.log(username, message)
  })
  bot.on('kicked', reason => console.log(username, 'kicked', JSON.stringify(reason).slice(0, 160)))
  bot.on('error', error => { if (!crashing) console.error(username, error.message) })
  bot.on('end', () => clients.delete(bot))
  await until(() => bot.entity?.position?.y !== undefined && bot.health > 0 && bot.game?.gameMode, 'join ' + username, 20000)
  await sleep(500)
  return bot
}
export async function cmd (bot, command, expected) {
  const from = bot.messages.length
  bot.chat('/' + command)
  await until(() => bot.messages.slice(from).some(line => expected.test(line)), bot.username + ' /' + command + ' ' + expected)
  await sleep(130)
}
