import assert from 'node:assert/strict'
import { setTimeout as sleep } from 'node:timers/promises'
import { start, stop, connect, cmd, until, consoleCommand as run, log } from './server.mjs'

const pairs = Number(process.env.PAIRS || 6)
assert(Number.isInteger(pairs) && pairs > 0 && pairs <= 16)
try {
  await start()
  await run('forceload add -16 -16 255 16')
  await run('fill -8 139 -8 250 139 8 stone', /Successfully filled/)
  const admin = await connect('Referee')
  await run('op Referee', /operator/)
  for (let i = 0; i < pairs; i++) {
    await run('tp Referee ' + (i * 15 + 0.5) + ' 140 0.5')
    await cmd(admin, 'revprac arena create ring' + i + ' 6', /Saved arena/)
  }
  await run('give Referee diamond_sword')
  await cmd(admin, 'revprac kit save duel ranked', /Saved kit/)
  const bots = []
  for (let i = 0; i < pairs * 2; i++) bots.push(await connect('Player' + i))
  await run('tp @a 6 140 -7')
  const durations = []
  for (let trial = 0; trial < 3; trial++) {
    const started = performance.now()
    await Promise.all(bots.map(b => cmd(b, 'queue join ranked duel', /Joined/)))
    await until(() => bots.every(b => b.heldItem?.name === 'diamond_sword'), 'all players equipped', 16000)
    const paired = performance.now()
    const rings = Map.groupBy(bots, b => Math.round(b.entity.position.x / 15))
    assert.equal(rings.size, pairs)
    await cmd(admin, 'revprac status', new RegExp('Reserved ' + pairs + '.*Queued 0.*Matches ' + pairs + ' ', 's'))
    await sleep(2000)
    await run('mspt', /tick times|mspt/i)
    const drainStart = performance.now()
    await Promise.all([...rings.values()].map(team => {
      assert.equal(team.length, 2)
      return cmd(team[0], 'duel forfeit', /Forfeited/)
    }))
    await until(() => bots.every(b => b.heldItem == null && b.entity.position.z < -6), 'all restored')
    durations.push({ equipMs: Math.round(paired - started), restoreMs: Math.round(performance.now() - drainStart) })
    await cmd(admin, 'revprac status', /Reserved 0.*Queued 0.*Matches 0.*Requests 0/s)
  }
  await cmd(admin, 'revprac metrics', new RegExp('Completed ' + pairs*3 + '.*Cleaned up ' + pairs*3))
  assert.doesNotMatch(log(), /ERROR|Exception|Can't keep up/)
  console.log('PASS', bots.length, 'clients,', pairs*3, 'matches', durations)
} finally {
  await stop()
}
