import { setup } from './setup.mjs'
import { copyFileSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs"
import assert from 'node:assert/strict'
import { setTimeout as sleep } from 'node:timers/promises'
import { stop, connect, cmd, until, log, data } from './server.mjs'

const lobby = bot => Math.abs(bot.entity.position.x - 40.5) < 1
const armed = bot => bot.heldItem?.name === 'netherite_sword'
const summary = (bot, from, pattern) => bot.messages.slice(from).some(m => pattern.test(m))
async function fight (winner, loser, result = /Victory vs/) {
  const from = winner.messages.length
  await until(() => armed(winner) && armed(loser), 'both kits applied')
  assert.equal(loser.inventory.slots[5]?.name, 'iron_helmet')
  await until(() => Object.keys(loser.entity.effects).length > 0, 'kit effect applied')
  await sleep(1750)
  for (let i = 0; i < 14 && armed(winner); i++) {
    const target = winner.players[loser.username]?.entity
    if (!target) break
    await winner.lookAt(target.position.offset(0, 1.3, 0), true)
    winner.setControlState('forward', target.position.distanceTo(winner.entity.position) > 2.4)
    winner.attack(target)
    await sleep(680)
    winner.setControlState('forward', false)
  }
  await until(() => summary(winner, from, result), 'PvP victory')
  await until(() => [winner, loser].every(b => lobby(b) && b.heldItem?.name === 'apple' && b.heldItem.count === 3 && !b.inventory.slots[5] && Object.keys(b.entity.effects).length === 0 && b.health > 0), 'restored inventories and locations')
}
try {
  const bots = await setup()
  const [a,b,c] = bots
  let d = bots[3]
  const messagesFile = data + '/messages.yml'
  const defaults = readFileSync(messagesFile, 'utf8')
  assert.match(defaults, /duel:/)
  writeFileSync(messagesFile, `shared:
  prefix: '<accent>Practice</accent> | '
duel:
  invite: '{prefix}{player} offers {kit} on {arena} {accept} {decline}'
button:
  accept: '<good>[Play]</good>'
queue:
  idle: 'Ready to train'
admin:
  messages-reloaded: 'Chat updated'
`)
  await cmd(a, 'revprac reload messages', /Chat updated/)
  await cmd(a, 'duel Fern alpha blade', /Sent duel/)
  await until(() => summary(b, 0, /Practice \| Rook offers blade on alpha \[Play\]  ?\[Decline\]/), 'custom invitation')
  writeFileSync(messagesFile, "queue:\n  idle: 'Broken {typo}'\n")
  await cmd(a, 'revprac reload messages', /Previous messages are still active/)
  await cmd(c, 'queue status', /Ready to train/)
  writeFileSync(messagesFile, defaults)
  await cmd(a, 'revprac reload messages', /Reloaded messages.yml/)
  await cmd(c, 'queue status', /not in a queue/)
  console.log('PASS custom invitation, invalid reload rollback and default restoration with a pending duel')
  await cmd(b, 'duel accept Rook', /Accepted duel/)
  await fight(a, b)
  await cmd(a, 'stats summary blade', /Played 1.*Wins 1.*Losses 0/)
  console.log('PASS lethal sword combat and restoration')
  await cmd(a, 'duel request Iris missing blade', /unknown arena/i)
  await cmd(b, 'duel rematch Rook', /Sent duel/)
  await cmd(a, 'duel accept Fern', /Accepted duel/)
  await cmd(c, 'duel spectate Rook', /Wait for the fight/)
  await sleep(1700)
  await cmd(c, 'duel spectate Rook', /Spectating/)
  await until(() => c.game.gameMode === 'spectator', 'spectator mode')
  await cmd(c, 'duel leave', /Stopped spectating/)
  await until(() => lobby(c) && c.game.gameMode === 'survival', 'spectator restored')
  await cmd(a, 'revprac reload registries', /clear queues and reservations/)
  await cmd(b, 'duel forfeit', /Forfeited duel/)
  await cmd(a, 'duel Fern alpha blade', /Sent duel/)
  await cmd(b, 'duel deny Rook', /Declined/)
  await cmd(a, 'duel Fern alpha blade', /Sent duel/)
  await cmd(a, 'duel cancel Fern', /Cancelled/)
  await cmd(b, 'queue join ranked bridge', /disabled/)
  await cmd(b, 'queue join unranked blade', /Joined/)
  await cmd(b, 'queue join unranked blade', /busy/)
  await cmd(b, 'queue status', /Queued for unranked blade/)
  await cmd(b, 'queue leave', /Left queue/)
  console.log('PASS rematch, spectator, reload guard, forfeit, deny, cancel and queue commands')
  await cmd(a, 'queue join ranked blade', /Joined/)
  await cmd(a, 'duel Iris beta blade', /busy/)
  await cmd(b, 'queue join ranked blade', /Joined/)
  await cmd(c, 'queue join unranked blade', /Joined/)
  await cmd(d, 'queue join unranked blade', /Joined/)
  await until(() => [a,b,c,d].every(armed), 'two concurrent fights')
  await cmd(a, 'revprac status', /Reserved 2.*Queued 0.*Matches 2/s)
  await Promise.all([fight(a,b), fight(c,d)])
  await cmd(a, 'stats summary blade', /Rating 1016.*Played 3.*Wins 3.*Losses 0/s)
  await cmd(b, 'stats summary blade', /Rating 984/)
  await cmd(c, 'stats summary blade', /Rating 1000/)
  await cmd(a, 'stats history', /Win vs Fern.*blade.*Ranked/)
  await cmd(a, 'records summary Fern blade', /Rating 984/)
  await cmd(a, 'records history Fern', /Loss vs Rook/)
  await cmd(a, 'records export Fern', /Exported/)
  mkdirSync(data + '/imports/player-records', { recursive: true })
  const file = readdirSync(data + '/exports/player-records')[0]
  copyFileSync(data + '/exports/player-records/' + file, data + '/imports/player-records/' + file)
  await cmd(a, 'records import ' + file, /Imported/)
  await cmd(a, 'records import ' + file, /Imported/)
  await cmd(b, 'stats summary blade', /Rating 984.*Played 3.*Wins 0.*Losses 3/s)
  console.log('PASS concurrent ranked and casual fights, Elo, stats, history, export and repeat import')
  await cmd(c, 'duel Gale beta blade', /Sent duel/)
  await cmd(d, 'duel accept Iris', /Accepted duel/)
  d.quit()
  await until(() => lobby(c), 'quit settles')
  d = await connect('Gale')
  await until(() => lobby(d) && d.heldItem?.name === 'apple', 'quit restoration')
  console.log('PASS disconnect and rejoin')
  for (const [leader, member] of [[a,b],[c,d]]) {
    await cmd(leader, 'party create', /Party created/)
    await cmd(leader, 'party invite ' + member.username, /Invited/)
    await cmd(member, 'party join ' + leader.username, /Joined party/)
    await cmd(member, 'party status', /Leader /)
    await cmd(member, 'party queue blade', /Only the party leader/)
    await cmd(leader, 'party queue blade', /Party queued/)
    if (leader === a) {
      await cmd(leader, 'party dequeue', /Party left queue/)
      await cmd(leader, 'party queue blade', /Party queued/)
    }
    await cmd(member, 'queue join ranked blade', /busy/)
  }
  await until(() => [a,b,c,d].every(armed), '2v2 kits')
  await sleep(1700)
  const before = a.messages.length
  const teammate = a.players.Fern.entity
  await a.lookAt(teammate.position.offset(0, 1, 0), true)
  a.attack(teammate)
  await sleep(250)
  assert.equal(b.health, 20)
  await cmd(d, 'party forfeit', /Forfeited party/)
  assert(armed(c))
  await fight(a,c,/Victory.*Party match/)
  await until(() => summary(a,before,/Victory.*Party match/) && [a,b,c,d].every(lobby), 'team victory')
  await cmd(a, 'party leave', /Left party/)
  await cmd(b, 'party status', /Leader Fern/)
  await cmd(b, 'party disband', /disbanded/)
  await cmd(c, 'party disband', /disbanded/)
  console.log('PASS party invitations, 2v2, eliminations, promotion and disband')
  await cmd(b, 'tournament create cup blade 4', /Only staff/)
  await cmd(a, 'tournament create mini blade 2', /Opened/)
  await cmd(a, 'tournament cancel', /Cancelled/)
  await cmd(a, 'tournament create cup blade 4', /Opened/)
  for (const bot of [a,b,c,d]) await cmd(bot, 'tournament join', /Registered/)
  await cmd(a, 'tournament start', /Started bracket/)
  for (const [winner,loser] of [[a,b],[c,d],[a,c]]) {
    await until(() => armed(winner) && armed(loser), 'bracket pair')
    if (winner === a && loser === c) await fight(a,c,/Rook advances/ )
    else await cmd(loser, 'tournament leave', /Left tournament/)
    await until(() => lobby(loser), 'elimination')
  }
  await until(() => a.messages.some(m => /Tournament winner: Rook/.test(m)), 'champion')
  await cmd(a, 'tournament status', /Completed.*Winner  Rook/s)
  console.log('PASS tournament permissions, semifinals, final and champion')
  await cmd(a, 'revprac season create spring', /Created season/)
  await cmd(a, 'revprac season activate spring', /Activated season/)
  await cmd(a, 'stats history', /No matches this season/)
  await cmd(a, 'revprac season activate default', /Activated season/)
  await cmd(a, 'stats summary blade', /Rating 1016/)
  await cmd(a, 'revprac integrations', /Integrations/)
  await cmd(a, 'revprac metrics', /Completed [1-9]/)
  await cmd(a, 'revprac audit 4', /season activate/)
  await cmd(a, 'revprac status', /Reserved 0.*Queued 0.*Matches 0.*Requests 0/s)
  assert.doesNotMatch(log(), /ERROR|Exception/)
  console.log('PASS seasons, diagnostics, audit, metrics and cleanup')
} finally {
  await stop()
}
