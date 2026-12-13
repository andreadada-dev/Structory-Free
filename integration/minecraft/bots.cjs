'use strict';
const assert = require('node:assert/strict');
const mineflayer = require('@wp2508/mineflayer');
const [version, port, edition, phase] = process.argv.slice(2);
const premium = edition === 'premium';
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
const active = new Set();

function event(bot, name, timeout = 25000) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => finish(new Error('Timeout ' + bot.username + ' ' + name)), timeout);
    function finish(err, value) {
      clearTimeout(timer);
      bot.removeListener(name, onEvent);
      bot.removeListener('error', onError);
      bot.removeListener('kicked', onKick);
      if (err) reject(err); else resolve(value);
    }
    const onEvent = value => finish(null, value);
    const onError = err => finish(err);
    const onKick = reason => finish(new Error('Kicked: ' + JSON.stringify(reason)));
    bot.once(name, onEvent);
    bot.once('error', onError);
    bot.once('kicked', onKick);
  });
}

async function connect(username) {
  // Native protocol of the selected server, not ViaVersion or an API mock.
  const bot = mineflayer.createBot({
    host: '127.0.0.1', port: Number(port), username,
    version, auth: 'offline', hideErrors: false
  });
  active.add(bot);
  bot.on('error', err => console.error(username, err));
  bot.on('kicked', reason => console.error(username, 'kicked', JSON.stringify(reason)));
  await event(bot, 'spawn', 90000);
  await delay(800);
  console.log('CLIENT JOIN', username, version);
  return bot;
}

async function stage(bot, name) {
  await new Promise((resolve, reject) => {
    const pass = 'STRUCTORY_E2E PASS ' + name;
    const fail = 'STRUCTORY_E2E FAIL ' + name;
    const timer = setTimeout(() => finish(new Error('No result for ' + bot.username + ':' + name)), 45000);
    function finish(err) {
      clearTimeout(timer);
      bot.removeListener('messagestr', message);
      bot.removeListener('end', ended);
      if (err) reject(err); else resolve();
    }
    function message(line) {
      if (line.includes(fail)) finish(new Error(line));
      else if (line.includes(pass)) finish();
    }
    function ended() { finish(new Error(bot.username + ' disconnected during ' + name)); }
    bot.on('messagestr', message);
    bot.once('end', ended);
    bot.chat('/e2e ' + name);
  });
  console.log('PASS', bot.username, name);
  await delay(500);
}

async function preview(alice, bob) {
  await stage(alice, 'permissions');
  await stage(bob, 'permissions');
  const opening = event(alice, 'windowOpen');
  alice.chat('/structory preview');
  const window = await opening;
  assert(window && window.slots.length >= 45, 'preview did not open expected inventory');
  // Assert the real listener's cancellation in all editions. A native click
  // is additionally exercised when the protocol client can encode the lore.
  await stage(alice, 'preview-readonly');
  if (version !== '26.3') {
    await alice.clickWindow(10, 0, 0);
    await delay(800);
  }
  await stage(alice, 'preview-verify');
  await stage(alice, 'preview-next');
  await stage(alice, 'preview-next-check');
  await stage(alice, 'preview-prev-check');
  if (alice.currentWindow) alice.closeWindow(alice.currentWindow);
  let deniedOpened = false;
  const opened = () => { deniedOpened = true; };
  bob.on('windowOpen', opened);
  bob.chat('/structory preview');
  await delay(1800);
  bob.removeListener('windowOpen', opened);
  assert(!deniedOpened, 'unauthorized player opened preview');
  console.log('PASS preview GUI and non-OP denial');
}

async function disconnect(bot, closeTransport = false) {
  const end = event(bot, 'end', 15000);
  const socket = bot._client.socket;
  bot.quit('test reconnect');
  // Native TCP close, not just mineflayer's local end notification.
  if (closeTransport && socket && !socket.destroyed) socket.destroy();
  await end;
  active.delete(bot);
}

async function main() {
  let alice = await connect('E2EAlice');
  const bob = await connect('E2EBob');
  await stage(alice, 'boot');
  if (phase.startsWith('crash-') || phase.startsWith('recover-')) {
    const checkpoint = phase.slice(phase.indexOf('-')+1);
    await stage(alice, checkpoint.startsWith('craft-') ? 'go-virtual' : 'go-copper');
    if (phase.startsWith('recover-')) {
      await stage(alice,phase);
      return;
    }
    await new Promise((resolve,reject)=>{
      const timer=setTimeout(()=>reject(new Error('Expected forced exit at '+checkpoint)),45000);
      const ended=()=>{clearTimeout(timer);resolve();};
      alice.once('end',ended);alice.once('error',ended);
      alice.chat('/e2e '+phase);
    });
    return;
  }
  if (phase === 'crash') {
    await stage(alice, 'go-copper');
    await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error('Expected forced server exit')), 45000);
      const ended = () => { clearTimeout(timer); resolve(); };
      alice.once('end', ended);
      alice.once('error', ended);
      alice.chat('/e2e storage-crash');
    });
    return;
  }
  if (phase === 'recovery') {
    await stage(alice, 'go-copper');
    await delay(6500); // exceeds generator interval
    await stage(alice, 'storage-recovery');
    return;
  }
  await preview(alice, bob);
  if (phase === 'restart') {
    await stage(alice, 'restart');
    await stage(alice, 'saved-item-get');
    if (premium) {
      await stage(alice, 'go-copper');
      await delay(2000);
      await stage(alice, 'copper');
    }
    return;
  }
  await stage(alice, 'region');
  if (premium) {
    for (const name of ['admin-open','admin-grid','admin-grid-zero','admin-grid-one','admin-grid-two',
      'admin-grid-painted','admin-grid-erased','admin-grid-down','admin-options','admin-generator',
      'admin-output-list','admin-output-editor','admin-output-check']) await stage(alice,name);
  }
  await stage(alice, 'saved-item-save');
  await stage(alice, 'saved-item-get');
  await stage(alice, 'setup');
  if (premium) {
    await stage(alice,'outline-start');
    await delay(1000);
    await stage(alice,'outline-shared');
    await delay(500);
    await stage(alice,'outline-refresh');
    await delay(1000);
    await stage(alice,'outline-changed');
    await delay(500);
    await stage(alice,'outline-refresh');
    await delay(1000);
    await stage(alice,'outline-restored');
    await stage(alice, 'go-copper');
    await delay(5500);
    await stage(alice, 'fuel-empty');
    await stage(alice, 'fuel-deposit');
    // Real native protocol connections, no fake player counter or entitlement override.
    const extra = [];
    for (let first=0;first<18;first+=6) {
      const joined=await Promise.all(Array.from({length:6},(_,i)=>connect('E2ELicense'+String(first+i).padStart(2,'0'))));
      extra.push(...joined);
    }
    await stage(alice,'license-twenty');
    const last=await connect('E2ELicense18');
    await delay(5000); // settle asynchronous health probe and already-admitted generation
    await stage(alice,'license-paused');
    await delay(6500); // longer than normal generator interval
    await stage(alice,'license-still-paused');
    await disconnect(last, true);
    await stage(alice,'license-twenty');
    await delay(6500);
    await stage(alice,'license-resumed');
    await stage(alice,'license-fixture-offline');
    const offline = await connect('E2ELicense18');
    await delay(5000);
    await stage(alice,'license-offline-active');
    await stage(alice,'license-fixture-online');
    await delay(36000); // retry after the first unavailable response (30s backoff)
    await stage(alice,'license-online-restricted');
    await disconnect(offline, true);
    for(const bot of extra)await disconnect(bot);
  }
  // Bob must not accidentally pick up the first physical craft's world reward.
  await stage(bob, 'go-far');
  await stage(alice, 'go-physical');
  for (const name of ['deposit-apple', 'deposit-wrong', 'wrong-craft', 'wrong-result',
    'deposit-correct', 'physical-craft']) await stage(alice, name);
  // Consumption can include scheduled effects. Poll a generous fixed settle
  // window before the definitive assertions; the server must grant only one result.
  await delay(5000);
  await stage(alice, 'physical-result');
  await stage(alice, 'physical-replay');
  await delay(2000);
  await stage(alice, 'physical-result');
  await stage(bob, 'go-physical');
  await stage(alice, 'race-reset');
  await stage(bob, 'race-reset');
  await stage(alice, 'deposit-apple');
  await stage(alice, 'deposit-correct');
  await Promise.all([stage(alice, 'race-trigger'), stage(bob, 'race-trigger')]);
  await delay(5000);
  await stage(alice, 'race-result');
  if (premium) {
    await stage(alice, 'go-copper');
    await stage(alice, 'copper');
    await delay(5500);
    await stage(alice, 'copper-full');
    await stage(alice, 'go-private');
    await stage(alice, 'privacy-owner');
    await stage(bob, 'go-private');
    await stage(bob, 'privacy-denied');
    const browserOpening = event(alice, 'windowOpen');
    await stage(alice, 'browser-owner');
    const browser = await browserOpening;
    assert(browser.slots.length > 0, 'recipe browser is empty');
    alice.closeWindow(browser);
    let deniedBrowser = false;
    const onDeniedBrowser = () => { deniedBrowser = true; };
    bob.on('windowOpen', onDeniedBrowser);
    await stage(bob, 'browser-denied');
    await delay(1500);
    bob.removeListener('windowOpen', onDeniedBrowser);
    assert(!deniedBrowser, 'non-owner opened private recipe browser');
    await stage(alice, 'go-virtual');
    await stage(bob, 'go-virtual');
    await stage(alice, 'virtual-stage');
    await stage(alice, 'virtual-stage-second');
    await stage(bob, 'virtual-isolation');
    await stage(alice, 'virtual-commit');
    await stage(alice, 'auto-commit');
    await stage(alice, 'auto-full');
    await stage(alice, 'logout-stage');
    await disconnect(alice);
    await delay(1000);
    alice = await connect('E2EAlice');
    await stage(alice, 'go-virtual');
    await stage(alice, 'logout-result');
    await stage(alice, 'go-copper');
    await stage(alice, 'stress-start');
    await delay(25000);
    await stage(alice, 'stress-check');
  }
  // Two real players on independently owned regions (Folia); classical
  // schedulers exercise the same API on Paper/Spigot.
  await stage(bob, 'go-far');
  await Promise.all([stage(alice, 'region'), stage(bob, 'region')]);
  // Use the actual public reload command, then prove registrations survived.
  alice.chat('/structory reload');
  await delay(5000);
  await stage(alice, 'boot');
  await stage(alice, 'restart');
  await stage(alice, 'saved-item-get');
  if (premium) {
    await stage(alice, 'go-copper');
    await delay(1500);
    await stage(alice, 'copper');
  }
}

main().then(() => {
  console.log('CLIENT_SUITE PASS ' + phase);
  for (const bot of active) bot.quit('suite complete');
  setTimeout(() => process.exit(0), 300);
}).catch(error => {
  console.error(error);
  for (const bot of active) try { bot.quit('suite failed'); } catch (_) {}
  process.exit(1);
});
