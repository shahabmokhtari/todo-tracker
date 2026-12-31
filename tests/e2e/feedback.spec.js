// Send feedback: the sheet in the web app (and in the Windows and Linux apps, which open it with /?feedback=button).
// One Thing passes the note to the issues relay; here that's a stand-in on this computer (playwright.config.js points
// the server at it), so nothing ever reaches issues.awesomehq.app.
import { test, expect } from '@playwright/test';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';

const token = 'e2e-token-0123456789abcdefghijklmnop';
const auth = { Authorization: `Bearer ${token}` };
const relayPort = Number(process.env.E2E_RELAY_PORT || 5397);

test.describe.configure({ mode: 'serial' });

let relay;
/** What the stand-in relay got, and what it answers next (202 when nothing is queued). */
const received = [];
const answers = [];

test.beforeAll(async () => {
  relay = http.createServer((req, res) => {
    let body = '';
    req.on('data', (chunk) => { body += chunk; });
    req.on('end', () => {
      received.push({ method: req.method, url: req.url, headers: req.headers, body: JSON.parse(body) });
      const status = answers.shift() ?? 202;
      res.writeHead(status, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(status < 300 ? { ref: 'IS-E2E00001', status: 'queued' } : { error: 'stand-in' }));
    });
  });
  await new Promise((resolve) => relay.listen(relayPort, '127.0.0.1', resolve));
});

test.afterAll(async () => {
  await new Promise((resolve) => relay.close(resolve));
});

/** The app as the person at this computer opens it (the Windows app and the tray do the same with the owner key). */
async function openAsOwner(page, request, where) {
  const ownerKey = fs.readFileSync(path.join(process.env.ONETHING_E2E_DATA, 'owner-key'), 'utf8').trim();
  const launch = await (await request.post('/api/launch', { headers: { ...auth, 'X-OneThing-Owner-Key': ownerKey }, data: { return: where } })).json();
  await page.goto(launch.url);
}

test('Send feedback: a note that couldn’t go keeps its words and goes on the next try, once', async ({ page, request }) => {
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  received.length = 0;
  await openAsOwner(page, request, '/?feedback=button');

  const sheet = page.locator('#drawer');
  await expect(sheet.locator('.drawer-head')).toContainText('Send feedback');
  await expect(sheet).toContainText('Your note will be public, and so will your email if you add one: they’re posted on GitHub, where anyone can read them');
  await expect(sheet).toContainText('Those aren’t posted on GitHub.');
  const send = sheet.getByRole('button', { name: 'Send' });
  await expect(send).toBeDisabled();
  // Opened once: a reload doesn't open it again.
  expect(new URL(page.url()).searchParams.has('feedback')).toBe(false);

  await sheet.getByRole('button', { name: 'Idea' }).click();
  await expect(sheet.getByRole('button', { name: 'Idea' })).toHaveAttribute('aria-pressed', 'true');
  await sheet.getByLabel('Your note').fill('A dark widget, please');
  await expect(sheet.getByText('You don’t need to add one. Only if you’d like a reply: anyone will be able to see it on GitHub.')).toBeVisible();
  await sheet.getByLabel('Email (optional)').fill('me@example.com');

  answers.push(503);
  await send.click();
  await expect(sheet.locator('.feedback-status')).toHaveText('Couldn’t send — check your connection and try again.');
  await expect(sheet.getByLabel('Your note')).toHaveValue('A dark widget, please');

  await send.click();
  await expect(page.locator('#toast')).toContainText('Thanks — we read every note.');
  await expect(sheet).toBeHidden();

  expect(received).toHaveLength(2);
  const [first, second] = received;
  expect(first.url).toBe('/v1/issues');
  expect(first.headers.authorization).toBe('Bearer pk_gGPPMjRSsuHaXRdgdXvUevvL');
  expect(first.headers.origin).toBeUndefined();
  expect(second.body.clientID).toBe(first.body.clientID);
  expect(first.body.message).toBe('A dark widget, please');
  // The email is public, as the sheet says; the device facts are only in the part the relay never posts.
  expect(first.body.private.contact).toBeUndefined();
  expect(first.body.contact).toBe('me@example.com');
  expect(Object.keys(first.body.private.metadata)).toEqual(['OS', 'Device', 'Language', 'Screen']);
  expect(first.body.title).toMatch(/^Idea · (Windows|macOS|Linux): A dark widget, please$/);
  expect(first.body.labels).toEqual(['kind:idea', `platform:${first.body.metadata.Platform}`, 'source:button']);
  expect(Object.keys(first.body.metadata)).toEqual(['Platform', 'App version', 'Source']);
  expect(errors).toEqual([]);
});

test('Send feedback: an email that isn’t one is asked about before anything is sent, and none at all is fine', async ({ page, request }) => {
  received.length = 0;
  await openAsOwner(page, request, '/?feedback=button');
  const sheet = page.locator('#drawer');
  const email = sheet.getByLabel('Email (optional)');
  await sheet.getByLabel('Your note').fill('Bigger buttons, please');
  await email.fill('nobody at example');
  await sheet.getByRole('button', { name: 'Send' }).click();
  await expect(sheet.locator('.feedback-status')).toHaveText('That email doesn’t look right. Fix it, or leave it empty: you don’t need one.');
  await expect(email).toBeFocused();
  await expect(sheet.getByLabel('Your note')).toHaveValue('Bigger buttons, please');
  expect(received).toHaveLength(0);

  await email.fill('');
  await expect(sheet.locator('.feedback-status')).toBeEmpty();
  await expect(email).not.toHaveAttribute('aria-invalid');
  await sheet.getByRole('button', { name: 'Send' }).click();
  await expect(page.locator('#toast')).toContainText('Thanks — we read every note.');
  expect(received).toHaveLength(1);
  expect(received[0].body.contact).toBeUndefined();
});

test('Send feedback: edited after a try whose answer was lost, it goes as a new note; and an id already taken gets a new one', async ({ page, request }) => {
  received.length = 0;
  await openAsOwner(page, request, '/?feedback=button');
  const sheet = page.locator('#drawer');
  const status = sheet.locator('.feedback-status');
  const send = sheet.getByRole('button', { name: 'Send' });
  await sheet.getByLabel('Your note').fill('The list jumps');
  await sheet.getByLabel('Email (optional)').fill('a-side@example.com');
  answers.push(503);
  await send.click();
  await expect(status).toHaveText('Couldn’t send — check your connection and try again.');

  await sheet.getByLabel('Email (optional)').fill('b-side@example.com');
  answers.push(409);
  await send.click();
  await expect(status).toHaveText('Your note wasn’t sent: an earlier try of it was already taken. Press Send again to send this one as a new note.');
  await expect(sheet.getByLabel('Your note')).toHaveValue('The list jumps');

  await send.click();
  await expect(page.locator('#toast')).toContainText('Thanks — we read every note.');
  expect(received.map((r) => r.body.contact)).toEqual(['a-side@example.com', 'b-side@example.com', 'b-side@example.com']);
  expect(new Set(received.map((r) => r.body.clientID)).size).toBe(3);
});

test('Send feedback: an answer that doesn’t name the note never closes the sheet, and the same note goes again', async ({ page, request }) => {
  received.length = 0;
  await openAsOwner(page, request, '/?feedback=button');
  const sheet = page.locator('#drawer');
  await sheet.getByLabel('Your note').fill('The clock is late');
  const ids = [];
  const odd = [
    { status: 200, body: '' }, { status: 200, contentType: 'text/html', body: '<html>Sign in to the Wi-Fi</html>' }, { status: 204 },
    { status: 202, contentType: 'application/json', body: '{"ref":' }, { status: 202, contentType: 'application/json', body: '{"status":"queued"}' },
  ];
  for (const answer of odd) {
    await page.route('**/api/plugins/feedback', async (route) => {
      ids.push(route.request().postDataJSON().clientID);
      await route.fulfill(answer);
    }, { times: 1 });
    await sheet.getByRole('button', { name: 'Send' }).click();
    await expect.poll(() => ids.length).toBe(odd.indexOf(answer) + 1);
    await expect(sheet.locator('.feedback-status')).toHaveText('Couldn’t send — check your connection and try again.');
    await expect(sheet.getByLabel('Your note')).toHaveValue('The clock is late');
  }
  await sheet.getByRole('button', { name: 'Send' }).click();
  await expect(page.locator('#toast')).toContainText('Thanks — we read every note.');
  expect(received).toHaveLength(1);
  expect(new Set([...ids, received[0].body.clientID]).size).toBe(1);
});

test('Send feedback: from Settings, and a refused note says something went wrong', async ({ page, request }) => {
  received.length = 0;
  await openAsOwner(page, request, '/#/settings');
  await page.locator('#settings-feedback').getByRole('button', { name: 'Send feedback…' }).click();

  const sheet = page.locator('#drawer');
  await sheet.getByLabel('Your note').fill('The timer stops when I lock the screen.');
  answers.push(400);
  await sheet.getByRole('button', { name: 'Send' }).click();
  await expect(sheet.locator('.feedback-status')).toHaveText('Couldn’t send your note: something went wrong on our side. Please try again later.');
  expect(received).toHaveLength(1);
  expect(received[0].body.labels[0]).toBe('kind:bug');
});
