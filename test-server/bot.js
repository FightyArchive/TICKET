// Joins a real server as a normal player and goes through the menus like a player would.
const mineflayer = require('mineflayer');
const fs = require('fs');
const wait = ms => new Promise(r => setTimeout(r, ms));
const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: 'TicketBot', auth: 'offline', version: process.argv[2] });
const die = e => { console.error('FAILED:', e); process.exit(1); };
bot.on('error', die);
bot.on('kicked', r => die('kicked ' + JSON.stringify(r)));
setTimeout(() => die('timeout'), 90000);

async function opens(action) {
  const next = new Promise((ok, no) => { bot.once('windowOpen', ok); setTimeout(() => no(new Error('no menu opened')), 8000); });
  await action();
  const w = await next;
  await wait(600);
  return bot.currentWindow || w;
}
const names = w => w.slots.slice(0, w.inventoryStart).map((s, i) => s && i + ':' + s.name).filter(Boolean);
const expect = (w, slot, item) => {
  console.log(names(w).join(' '));
  if (w.slots[slot]?.name !== item) throw new Error(`slot ${slot}: wanted ${item}, got ${w.slots[slot]?.name}`);
};

bot.once('spawn', async () => {
  try {
    await wait(3000);
    let w = await opens(() => bot.chat('/ticket'));
    expect(w, 11, 'writable_book');
    if (w.slots[26]) throw new Error('a normal player can see the settings');
    w = await opens(() => bot.clickWindow(11, 0, 0));
    expect(w, 11, 'spider_eye');
    await bot.clickWindow(11, 0, 0);
    await wait(1500);
    w = await opens(() => bot.chat('My chest shop does not work anymore'));
    expect(w, 0, 'paper');
    expect(w, 48, 'writable_book');
    await bot.clickWindow(48, 0, 0);
    await wait(1500);
    w = await opens(() => bot.chat('It is at spawn'));
    expect(w, 1, 'paper');
    w = await opens(() => bot.clickWindow(50, 0, 0));
    expect(w, 15, 'lime_stained_glass_pane');
    w = await opens(() => bot.clickWindow(15, 0, 0));
    expect(w, 48, 'nether_star');
    w = await opens(() => bot.clickWindow(48, 0, 0));
    w = await opens(() => bot.clickWindow(15, 0, 0));
    expect(w, 0, 'paper');
    if (bot.inventory.items().length) throw new Error('a menu item ended up in the inventory');
    await wait(1000);
    console.log('MENUS OK');
    process.exit(0);
  } catch (e) { die(e); }
});
