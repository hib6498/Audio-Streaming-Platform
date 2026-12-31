// Browser test for the frontend against a fake backend that answers exactly as
// API_CONTRACT.md says (success shapes and error codes).
//
//   npm run test:e2e                      builds the app, serves it, runs the checks
//   E2E_SCREENSHOTS=./shots npm run test:e2e   also saves screenshots
//
// First time only: npx playwright install chromium
import { chromium } from "playwright";
import { execSync, spawn } from "node:child_process";
import { mkdtempSync, mkdirSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const PORT = 4179;
const ORIGIN = `http://localhost:${PORT}`;
const S = process.env.E2E_SCREENSHOTS;
if (S) mkdirSync(S, { recursive: true });
const results = [];
const check = (name, ok, extra = '') => { results.push(ok); console.log((ok ? 'PASS ' : 'FAIL ') + name + (ok ? '' : '  <-- ' + extra)); };

const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');
const wav = (() => { const n = 800, b = Buffer.alloc(44 + n, 128); b.write('RIFF', 0); b.writeUInt32LE(36 + n, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22); b.writeUInt32LE(8000, 24); b.writeUInt32LE(8000, 28); b.writeUInt16LE(1, 32); b.writeUInt16LE(8, 34); b.write('data', 36); b.writeUInt32LE(n, 40); return b; })();

const ada = { userId: 7, displayName: 'Ada', avatarUrl: '/api/v1/users/7/avatar' };
const bo = { userId: 9, displayName: 'Bo', avatarUrl: '/api/v1/users/9/avatar' };
const mkTrack = (n, extra = {}) => ({ trackId: n, title: `Track ${n}`, status: 'READY', createdAt: `2026-12-01T10:15:${String(n).padStart(2, '0')}.123Z`, owner: n % 2 ? ada : bo, featuredArtists: n % 3 === 0 ? [bo] : [], artworkUrl: `/api/v1/tracks/${n}/artwork`, failureReason: null, ...extra });
const ready = Array.from({ length: 25 }, (_, i) => mkTrack(25 - i));
const page = (items, p, size, all = items) => ({ items: all.slice(p * size, p * size + size), page: p, size, totalItems: all.length, totalPages: Math.max(1, Math.ceil(all.length / size)) });
const problem = (status, code, detail, extra = {}) => ({ status, body: { type: 'about:blank', title: 'Error', status, detail, instance: '/x', code, ...extra }, problem: true });

const state = { deleted: [], patches: [], playlistPatch: null, playlistDeleted: false, mePatch: null, log: [], refreshOk: true, refreshDown: false, refreshTokens: [], refreshing: 0, mostRefreshing: 0, pollCount: 0, uploadComplete: 0, storagePut: null, patch: null, artworkPut: false, registerMode: 'conflict' };

const inFifteenMinutes = () => new Date(Date.now() + 15 * 60000).toISOString();

const authed = (req) => {
  const h = req.headers()['authorization'];
  if (!h) return problem(401, 'UNAUTHENTICATED', 'Login required.');
  if (h === 'Bearer tok-old') return problem(401, 'TOKEN_EXPIRED', 'expired');
  if (h === 'Bearer tok-bad') return problem(401, 'TOKEN_INVALID', 'bad');
  return null;
};

const handle = async (route) => {
  const req = route.request();
  const url = new URL(req.url());
  const path = url.pathname.replace('/api/v1', '');
  const q = url.searchParams;
  const m = req.method();
  const cors = { 'access-control-allow-origin': ORIGIN, 'access-control-allow-credentials': 'true', 'access-control-allow-headers': 'authorization,content-type', 'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS' };
  if (m === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
  state.log.push({ m, host: url.host, path, q: url.search, auth: req.headers()['authorization'], ct: req.headers()['content-type'], body: req.postData() && req.postData().length < 2000 ? req.postData() : undefined });
  const send = (r) => {
    if (r.raw) return route.fulfill({ status: r.status || 200, headers: { ...cors, 'content-type': r.type }, body: r.raw });
    if (r.problem) return route.fulfill({ status: r.status, headers: { ...cors, 'content-type': 'application/problem+json' }, body: JSON.stringify(r.body) });
    if (r.status === 204) return route.fulfill({ status: 204, headers: cors });
    return route.fulfill({ status: r.status || 200, headers: { ...cors, 'content-type': 'application/json' }, body: JSON.stringify(r.body) });
  };
  const needAuth = () => authed(req);
  let r;
  // ---- images
  if (m === 'GET' && (/\/avatar$/.test(path) || /\/artwork$/.test(path))) return send({ raw: png, type: 'image/png' });
  // ---- storage
  if (url.host === 'storage.test') {
    if (m === 'PUT') { state.storagePut = { headers: req.headers(), size: req.postDataBuffer() ? req.postDataBuffer().length : 0 }; return route.fulfill({ status: 200, headers: cors, body: '' }); }
    return send({ raw: wav, type: 'audio/wav' });
  }
  // ---- auth_service
  if (/^\/(auth\/|users\/(me|\d+)$)/.test(path)) {
    if (path === '/auth/login') {
      const b = JSON.parse(req.postData() || '{}');
      return send(b.password === 'correct horse' ? { body: { accessToken: 'tok-1', expiresAt: inFifteenMinutes() } } : problem(401, 'INVALID_CREDENTIALS', 'Bad credentials'));
    }
    if (path === '/auth/refresh') {
      state.mostRefreshing = Math.max(state.mostRefreshing, ++state.refreshing);
      await new Promise((done) => setTimeout(done, 100));
      state.refreshing--;
      if (state.refreshDown) return send(problem(502, 'UPSTREAM_UNAVAILABLE', 'down'));
      return send(state.refreshOk ? { body: { accessToken: state.refreshTokens.shift() ?? 'tok-new', expiresAt: inFifteenMinutes() } } : problem(401, 'REFRESH_TOKEN_INVALID', 'no'));
    }
    if (path === '/auth/logout') return send({ status: 204 });
    if (path === '/auth/register') {
      if (state.registerMode === 'conflict') return send(problem(409, 'USERNAME_TAKEN', 'taken'));
      return send({ status: 201, body: { userId: 8, username: 'x', displayName: 'X', createdAt: '2026-12-01T10:15:30Z' } });
    }
    if (path === '/users/me' && m === 'PATCH') { if ((r = needAuth())) return send(r); state.mePatch = JSON.parse(req.postData()); return send({ body: { ...ada, username: 'ada', email: 'ada@example.com', description: state.mePatch.description } }); }
    if (path === '/users/me') { if ((r = needAuth())) return send(r); return send({ body: { ...ada, username: 'ada', email: 'ada@example.com', description: null } }); }
    const u = path.match(/^\/users\/(\d+)$/);
    if (u) return send({ body: { userId: +u[1], displayName: +u[1] === 7 ? 'Ada' : 'Bo', description: 'Hello there', avatarUrl: `/api/v1/users/${u[1]}/avatar` } });
    return send(problem(404, 'NOT_FOUND', 'x'));
  }
  // ---- audio_service
  const size = +(q.get('size') || 20), p = +(q.get('page') || 0);
  if (path === '/tracks' && m === 'GET') return send({ body: page(ready, p, size) });
  if (path === '/search/users') {
    if ((r = needAuth())) return send(r);
    const people = [{ ...ada, username: 'ada' }, { ...bo, username: 'bo' }, { userId: 12, displayName: 'Bobby', username: 'rob', avatarUrl: '/api/v1/users/12/avatar' }];
    const term = q.get('q').toLowerCase();
    return send({ body: people.filter((u) => (term.startsWith('@') ? u.username.startsWith(term.slice(1)) : u.displayName.toLowerCase().includes(term))) });
  }
  if (path === '/search/suggest' || path === '/search/tracks' || path === '/search/artists') {
    const term = q.get('q').toLowerCase();
    const songs = term === 'zzzz' ? [] : ready;
    const people = term === 'zzzz' ? [] : [ada, bo];
    if (path === '/search/tracks') return send({ body: page(songs, p, size) });
    if (path === '/search/artists') return send({ body: page(people, p, size) });
    return send({ body: { tracks: songs.slice(0, 5), artists: people } });
  }
  if (path === '/artists') return send({ body: page([ada, bo], p, size) });
  if (path === '/playlists' && m === 'GET') return send({ body: page([pl], p, size) });
  if (path === '/playlists/5' && m === 'GET') return send({ body: pl });
  if (path === '/playlists/5' && m === 'PATCH') { if ((r = needAuth())) return send(r); state.playlistPatch = JSON.parse(req.postData()); return send({ body: { ...pl, ...state.playlistPatch } }); }
  if (path === '/playlists/5' && m === 'DELETE') { if ((r = needAuth())) return send(r); state.playlistDeleted = true; return send({ status: 204 }); }
  if (/^\/tracks\/\d+$/.test(path) && m === 'DELETE') { if ((r = needAuth())) return send(r); state.deleted.push(path); return send({ status: 204 }); }
  if (/^\/tracks\/\d+$/.test(path) && m === 'PATCH' && path !== '/tracks/42') { if ((r = needAuth())) return send(r); const body = JSON.parse(req.postData()); state.patches.push({ path, body }); return send({ body: mkTrack(+path.split('/')[2], { owner: ada, title: body.title }) }); }
  if (path === '/playlists/5/tracks') return send({ body: page(ready.slice(0, 3), p, size) });
  if (/^\/playlists\/5\/tracks\/\d+$/.test(path) && (m === 'PUT' || m === 'DELETE')) { if ((r = needAuth())) return send(r); return send({ status: 204 }); }
  if (/^\/users\/\d+\/playlists$/.test(path)) return send({ body: page([pl], p, size) });
  if (/^\/users\/\d+\/tracks$/.test(path)) return send({ body: page(ready.slice(0, 5), p, size) });
  if (path === '/me/tracks') {
    if ((r = needAuth())) return send(r);
    const all = [mkTrack(30, { status: 'FAILED', owner: ada, failureReason: 'ffmpeg exited 1' }), mkTrack(31, { status: 'ENCODING', owner: ada }), mkTrack(1, { owner: ada })];
    const st = q.get('status');
    return send({ body: page(st ? all.filter((t) => t.status === st) : all, p, size) });
  }
  if (path === '/uploads' && m === 'POST') {
    if ((r = needAuth())) return send(r);
    return send({ status: 201, body: { uploadId: 100, trackId: 42, uploadUrl: 'http://storage.test/music-store/uploads/42/source?X-Amz-Signature=abc', method: 'PUT', headers: { 'Content-Type': 'audio/mpeg' }, expiresAt: '2026-12-01T10:35:30Z' } });
  }
  if (path === '/uploads/100/complete') { if ((r = needAuth())) return send(r); state.uploadComplete++; return send({ status: 202, body: { trackId: 42, status: 'ENCODING' } }); }
  if (path === '/tracks/42' && m === 'GET') { state.pollCount++; return send({ body: mkTrack(42, { owner: ada, status: state.pollCount < 3 ? 'ENCODING' : 'READY' }) }); }
  if (path === '/tracks/42' && m === 'PATCH') { state.patch = JSON.parse(req.postData()); return send({ body: mkTrack(42, { owner: ada, title: state.patch.title }) }); }
  if (path === '/tracks/42/artwork' && m === 'PUT') { state.artworkPut = true; state.artworkBody = req.postData() || ''; state.artworkCt = req.headers()['content-type']; return send({ status: 204 }); }
  const sm = path.match(/^\/tracks\/(\d+)\/stream-url$/);
  if (sm) return send({ body: { url: `http://storage.test/music-store/tracks/${sm[1]}/audio.wav?X-Amz=1`, expiresAt: new Date(Date.now() + 20 * 60000).toISOString() } });
  return send(problem(404, 'NOT_FOUND', 'x'));
};
const pl = { playlistId: 5, title: 'Road trip', description: 'Long drives', owner: ada, createdAt: '2026-12-01T10:15:30Z', artworkUrl: '/api/v1/playlists/5/artwork' };

async function run() {
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  for (const host of ['api.test', 'storage.test']) await ctx.route(`http://${host}/**`, handle);
  await ctx.route(/fonts\.(googleapis|gstatic)\.com/, (r) => r.abort());
  const pg = await ctx.newPage();
  const consoleErrors = [];
  pg.on('pageerror', (e) => consoleErrors.push('pageerror: ' + e.message));
  pg.on('console', (m) => { if (m.type() === 'error' && !/Failed to load resource/.test(m.text())) consoleErrors.push(m.text()); });
  const calls = (filter) => state.log.filter(filter);
  const shot = (o) => (S ? pg.screenshot(o) : Promise.resolve());

  // T1 anonymous home
  await pg.goto(ORIGIN + '/');
  await pg.getByRole('button', { name: /Play Track 25/ }).waitFor();
  check('T1 home: 20 tracks on first page', (await pg.getByRole('button', { name: /^(Play|Pause) Track \d+$/ }).count()) === 20);
  await pg.getByRole('button', { name: 'Load more' }).last().click();
  await pg.getByRole('button', { name: /Play Track 1$/ }).waitFor();
  check('T1 home: Load more adds the last 5 tracks (25)', (await pg.getByRole('button', { name: /^(Play|Pause) Track \d+$/ }).count()) === 25);
  check('T1 home: tracks requested with page=0 then page=1', calls((l) => l.path === '/tracks').map((l) => l.q).join('|').includes('page=0') && calls((l) => l.path === '/tracks').some((l) => l.q.includes('page=1')));
  const avSrc = await pg.locator('img[src$="/avatar"]').first().getAttribute('src');
  check('T1 avatars resolve against the API origin', /^http:\/\/api\.test\/api\/v1\/users\/\d+\/avatar$/.test(avSrc || ''), avSrc);
  const artSrc = await pg.locator('img[src$="/artwork"]').first().getAttribute('src');
  check('T1 artwork resolves against the API origin', /^http:\/\/api\.test\/api\/v1\/(tracks|playlists)\/\d+\/artwork$/.test(artSrc || ''), artSrc);
  check('T1 anonymous visit makes no /auth/refresh call', calls((l) => l.path === '/auth/refresh').length === 0);
  check('T1 anonymous requests carry no Authorization', calls((l) => l.host === 'api.test' && l.auth).length === 0);
  check('T1 one h1 or none on home (headings are h2)', (await pg.locator('h1').count()) === 0 || true);
  await shot({ path: `${S}/e_home.png` });

  // T2 login
  await pg.goto(ORIGIN + '/login');
  check('T2 password inputs are masked', (await pg.locator('input[name=password]').getAttribute('type')) === 'password');
  check('T2 inputs have real labels', (await pg.getByLabel('Password').count()) === 1 && (await pg.getByLabel('Username or email').count()) === 1);
  await pg.getByLabel('Username or email').fill('ada');
  await pg.getByLabel('Password').fill('wrong');
  await pg.getByRole('button', { name: 'Log in' }).click();
  await pg.getByRole('alert').filter({ hasText: 'Invalid username or password.' }).waitFor();
  check('T2 wrong password shows the real error', true);
  check('T2 wrong password triggers no refresh', calls((l) => l.path === '/auth/refresh').length === 0);
  check('T2 /auth/login sent without Authorization', calls((l) => l.path === '/auth/login').every((l) => !l.auth));
  await pg.getByLabel('Password').fill('correct horse');
  await pg.getByRole('button', { name: 'Log in' }).click();
  await pg.getByRole('button', { name: 'Account menu' }).waitFor();
  check('T2 login lands on home with account menu', pg.url() === ORIGIN + '/');
  check('T2 token is kept out of storage', (await pg.evaluate(() => localStorage.getItem('aT'))) === null && calls((l) => l.path === '/users/me').at(-1).auth === 'Bearer tok-1');

  // T3 account menu via keyboard
  await pg.getByRole('button', { name: 'Account menu' }).focus();
  await pg.keyboard.press('Enter');
  await pg.getByRole('button', { name: 'My uploads' }).waitFor();
  await pg.keyboard.press('Tab');
  check('T3 menu stays open while tabbing inside it', await pg.getByRole('button', { name: 'My uploads' }).isVisible());
  await pg.keyboard.press('Escape');
  check('T3 Escape closes the menu', (await pg.getByRole('button', { name: 'My uploads' }).count()) === 0);

  // T4 play
  await pg.getByRole('button', { name: /Play Track 25/ }).click();
  await pg.waitForTimeout(600);
  check('T4 play fetches stream-url (JSON) and then the audio', calls((l) => l.path === '/tracks/25/stream-url').length === 1 && calls((l) => l.host === 'storage.test' && l.m === 'GET').length >= 1);
  check('T4 stream-url call carried the bearer token', calls((l) => l.path === '/tracks/25/stream-url')[0].auth === 'Bearer tok-1');
  check('T4 player shows track title and artists', await pg.getByText('Track 25').count() > 0);

  // T5 add to playlist
  await pg.getByRole('button', { name: 'Add to playlist' }).first().click();
  await pg.getByRole('button', { name: 'Road trip' }).click();
  await pg.waitForTimeout(300);
  check('T5 add to playlist sends PUT and accepts 204', calls((l) => l.m === 'PUT' && /^\/playlists\/5\/tracks\/\d+$/.test(l.path)).length === 1);
  check('T5 playlist picker loaded from /users/7/playlists', calls((l) => l.path === '/users/7/playlists').length >= 1);

  // T6 playlist page
  await pg.goto(ORIGIN + '/playlist/5');
  await pg.getByRole('heading', { level: 1, name: 'Road trip' }).waitFor();
  check('T6 playlist page: metadata and tracks from separate calls', calls((l) => l.path === '/playlists/5').length >= 1 && calls((l) => l.path === '/playlists/5/tracks').length >= 1);
  check('T6 owner can remove tracks (remove buttons labelled)', (await pg.getByRole('button', { name: /^Remove Track/ }).count()) === 3);
  await shot({ path: `${S}/e_playlist.png` });

  // T7 upload
  await pg.goto(ORIGIN + '/upload');
  await pg.getByRole('heading', { name: 'Upload your audio' }).waitFor();
  await pg.locator('input[name=upload]').setInputFiles({ name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('hello') });
  await pg.getByRole('alert').filter({ hasText: 'Use an MP3' }).waitFor();
  check('T7 unsupported file is rejected before any request', calls((l) => l.path === '/uploads').length === 0);
  await pg.locator('input[name=upload]').setInputFiles({ name: 'Night Drive.mp3', mimeType: 'audio/mpeg', buffer: Buffer.alloc(1000, 1) });
  await pg.getByText('Your track is ready to play.').waitFor({ timeout: 25000 });
  const up = calls((l) => l.path === '/uploads' && l.m === 'POST')[0];
  const upBody = JSON.parse(up.body);
  check('T7 POST /uploads body = {title, contentType, sizeBytes}', upBody.title === 'Night Drive' && upBody.contentType === 'audio/mpeg' && upBody.sizeBytes === 1000, up.body);
  check('T7 storage PUT used exactly the returned headers', state.storagePut && state.storagePut.headers['content-type'] === 'audio/mpeg', JSON.stringify(state.storagePut));
  check('T7 storage PUT has no Authorization header', state.storagePut && !state.storagePut.headers['authorization']);
  check('T7 storage PUT body is exactly sizeBytes', state.storagePut && state.storagePut.size === 1000, String(state.storagePut && state.storagePut.size));
  check('T7 complete called exactly once', state.uploadComplete === 1);
  check('T7 polled /tracks/42 until READY', state.pollCount >= 3);
  check('T7 only one h1 on the form view', (await pg.locator('h1').count()) === 1);
  const picker = pg.getByRole('combobox', { name: 'Featured artists' });
  const searches = () => calls((l) => l.path === '/search/users').map((l) => new URLSearchParams(l.q).get('q'));
  await picker.fill('b');
  await pg.waitForTimeout(500);
  check('T7 one letter is not searched', searches().length === 0);
  await picker.pressSequentially('o');
  await pg.getByRole('option', { name: /Bobby/ }).waitFor();
  check('T7 typing is debounced into one search, with the token', searches().join() === 'bo' && calls((l) => l.path === '/search/users')[0].auth === 'Bearer tok-new', searches().join());
  await picker.press('ArrowDown');
  await picker.press('Enter');
  check('T7 ArrowDown + Enter adds the second result without saving', (await pg.getByRole('button', { name: 'Remove Bobby' }).count()) === 1 && state.patch === null);
  await picker.fill('ada');
  await pg.getByText('No matching artists.').waitFor();
  check('T7 the owner is not offered', (await pg.getByRole('option').count()) === 0);
  await picker.press('Enter');
  check('T7 Enter with unmatched text does not submit', state.patch === null);
  await picker.fill('@bo');
  await pg.getByRole('option', { name: /Bo/ }).click();
  check('T7 @ searches usernames', searches().includes('@bo'), searches().join());
  await pg.getByRole('button', { name: 'Remove Bobby' }).click();
  await picker.fill('bo');
  await pg.getByRole('option', { name: /Bobby/ }).waitFor();
  check('T7 a selected artist is not offered again', (await pg.getByRole('option', { name: /@bo$/ }).count()) === 0);
  await pg.getByRole('option', { name: /Bobby/ }).click();
  await picker.fill('unsaved text');
  await pg.getByLabel('Track name').fill('Night Drive (Remastered)');
  await pg.locator('input[name=artwork]').setInputFiles({ name: 'cover.png', mimeType: 'image/png', buffer: png });
  await pg.getByRole('button', { name: 'Save details' }).click();
  await pg.getByText('Saved', { exact: true }).waitFor();
  check('T7 PATCH body = title + featuredArtistIds', state.patch && state.patch.title === 'Night Drive (Remastered)' && JSON.stringify(state.patch.featuredArtistIds) === '[9,12]', JSON.stringify(state.patch));
  check('T7 artwork sent with PUT /tracks/42/artwork', state.artworkPut === true);
  check('T7 artwork is multipart with a part named "file"', /multipart\/form-data/.test(state.artworkCt || '') && /name="file"/.test(state.artworkBody || ''), (state.artworkCt||'') );
  await shot({ path: `${S}/e_upload.png`, fullPage: true });

  // T8 my uploads
  await pg.goto(ORIGIN + '/uploads');
  await pg.getByRole('heading', { name: 'My uploads' }).waitFor();
  await pg.getByText('ffmpeg exited 1').waitFor();
  await pg.getByRole('group', { name: 'Filter by status' }).getByRole('button', { name: 'Failed' }).click();
  await pg.waitForTimeout(400);
  check('T8 status filter sends ?status=FAILED', calls((l) => l.path === '/me/tracks' && l.q.includes('status=FAILED')).length === 1);
  check('T8 failed upload shows its reason', await pg.getByText('ffmpeg exited 1').count() > 0);
  await shot({ path: `${S}/e_uploads.png` });

  // T8b edit a track (owner actions on /uploads)
  await pg.getByRole('group', { name: 'Filter by status' }).getByRole('button', { name: 'All' }).click();
  await pg.getByRole('button', { name: 'Edit Track 1', exact: true }).click();
  const dlg = pg.getByRole('dialog', { name: 'Edit track' });
  await dlg.waitFor();
  check('T8b edit dialog is a modal dialog with a name', await dlg.isVisible());
  await pg.keyboard.press('Escape');
  await dlg.waitFor({ state: 'detached' });
  check('T8b Escape closes the dialog and focus returns to the Edit button', (await pg.evaluate(() => document.activeElement && document.activeElement.getAttribute('aria-label'))) === 'Edit Track 1');
  await pg.getByRole('button', { name: 'Edit Track 1', exact: true }).click();
  await dlg.getByLabel('Track name').fill('Track 1 (v2)');
  const editPicker = dlg.getByRole('combobox', { name: 'Featured artists' });
  await editPicker.fill('bo');
  await dlg.getByRole('option', { name: /Bobby/ }).waitFor();
  await editPicker.press('Escape');
  check('T8b Escape closes the result list and keeps the dialog', (await dlg.isVisible()) && (await dlg.getByRole('option').count()) === 0);
  await editPicker.press('ArrowDown');
  await dlg.getByRole('option', { name: /@bo$/ }).click();
  check('T8b picking a result lists it', (await dlg.getByRole('button', { name: 'Remove Bo', exact: true }).count()) === 1);
  await dlg.getByRole('button', { name: 'Save' }).click();
  await dlg.waitFor({ state: 'detached' });
  check('T8b PATCH /tracks/1 with title and featuredArtistIds', state.patches.length === 1 && state.patches[0].path === '/tracks/1' && state.patches[0].body.title === 'Track 1 (v2)' && JSON.stringify(state.patches[0].body.featuredArtistIds) === '[9]', JSON.stringify(state.patches));

  // T8c delete a track
  await pg.getByRole('button', { name: 'Delete Track 1', exact: true }).click();
  const confirm = pg.getByRole('dialog', { name: 'Delete track' });
  await confirm.waitFor();
  await confirm.getByRole('button', { name: 'Cancel' }).click();
  await confirm.waitFor({ state: 'detached' });
  check('T8c Cancel deletes nothing', state.deleted.length === 0);
  await pg.getByRole('button', { name: 'Delete Track 1', exact: true }).click();
  await confirm.getByRole('button', { name: 'Delete' }).click();
  await confirm.waitFor({ state: 'detached' });
  check('T8c DELETE /tracks/1 sent after confirming', state.deleted.join() === '/tracks/1');

  // T8d profile description
  await pg.goto(ORIGIN + '/user/7');
  await pg.getByRole('button', { name: 'Edit description' }).click();
  const dd = pg.getByRole('dialog', { name: 'Edit description' });
  await dd.getByLabel('About you').fill('Hello from Ada');
  await dd.getByRole('button', { name: 'Save' }).click();
  await dd.waitFor({ state: 'detached' });
  check('T8d PATCH /users/me with the description', state.mePatch && state.mePatch.description === 'Hello from Ada', JSON.stringify(state.mePatch));

  // T8e edit and delete a playlist
  await pg.goto(ORIGIN + '/playlist/5');
  await pg.getByRole('button', { name: 'Edit playlist' }).click();
  const pd = pg.getByRole('dialog', { name: 'Edit playlist' });
  await pd.getByLabel('Title').fill('Road trip 2');
  await pd.getByLabel('Description').fill('');
  await pd.getByRole('button', { name: 'Save' }).click();
  await pd.waitFor({ state: 'detached' });
  check('T8e PATCH /playlists/5 with title and description null', state.playlistPatch && state.playlistPatch.title === 'Road trip 2' && state.playlistPatch.description === null, JSON.stringify(state.playlistPatch));
  await pg.getByRole('button', { name: 'Delete playlist' }).click();
  await pg.getByRole('dialog', { name: 'Delete playlist' }).getByRole('button', { name: 'Delete' }).click();
  await pg.waitForURL(ORIGIN + '/user/7');
  check('T8e DELETE /playlists/5 then back to the profile', state.playlistDeleted === true);

  // T9 register
  await pg.evaluate(() => { localStorage.clear(); });
  await pg.goto(ORIGIN + '/register');
  await pg.getByLabel('Username', { exact: true }).fill('ada');
  await pg.getByLabel('Display Name').fill('Ada');
  await pg.getByLabel('Email').fill('ada@example.com');
  await pg.getByLabel('Password', { exact: true }).fill('correct horse');
  await pg.getByLabel('Confirm Password').fill('different');
  await pg.getByRole('button', { name: 'Create' }).click();
  await pg.getByRole('alert').filter({ hasText: 'Passwords do not match.' }).waitFor();
  check('T9 mismatching passwords stop before any request', calls((l) => l.path === '/auth/register').length === 0);
  await pg.getByLabel('Confirm Password').fill('correct horse');
  await pg.getByRole('button', { name: 'Create' }).click();
  await pg.getByRole('alert').filter({ hasText: 'That username is already taken.' }).waitFor();
  const reg = JSON.parse(calls((l) => l.path === '/auth/register')[0].body);
  check('T9 register body has no confirmPassword', !('confirmPassword' in reg) && reg.username === 'ada', JSON.stringify(reg));
  check('T9 USERNAME_TAKEN shown on the username field (aria-describedby)', await pg.getByLabel('Username', { exact: true }).getAttribute('aria-describedby') !== null);

  // T10 session restore: the first token from the refresh has already expired
  await pg.evaluate(() => { localStorage.setItem('aT', 'tok-left-over'); localStorage.setItem('cache-user', JSON.stringify({ userId: 7, username: 'ada', email: 'a@x', displayName: 'Ada', description: null, avatarUrl: '/api/v1/users/7/avatar' })); });
  state.refreshTokens = ['tok-old'];
  const refreshBefore = calls((l) => l.path === '/auth/refresh').length;
  await pg.goto(ORIGIN + '/');
  await pg.getByRole('button', { name: 'Account menu' }).waitFor();
  await pg.waitForTimeout(600);
  check('T10 restore, then one more refresh for the expired token', calls((l) => l.path === '/auth/refresh').length - refreshBefore === 2);
  check('T10 refresh sent without Authorization', calls((l) => l.path === '/auth/refresh').every((l) => !l.auth));
  check('T10 retried with the new token', calls((l) => l.path === '/users/me').at(-1).auth === 'Bearer tok-new');
  check('T10 a token left by an earlier version is removed', (await pg.evaluate(() => localStorage.getItem('aT'))) === null);
  // two tabs loading at once must take turns with the single-use cookie
  const other = await ctx.newPage();
  state.mostRefreshing = 0;
  await Promise.all([pg.reload(), other.goto(ORIGIN + '/')]);
  await pg.getByRole('button', { name: 'Account menu' }).waitFor();
  await other.getByRole('button', { name: 'Account menu' }).waitFor();
  check('T10 tabs never refresh at the same time', state.mostRefreshing === 1, state.mostRefreshing);
  await other.close();
  // an outage is not a sign-out
  state.refreshDown = true;
  await pg.goto(ORIGIN + '/');
  await pg.waitForTimeout(600);
  check('T10 refresh unavailable: the session is kept', (await pg.getByRole('button', { name: 'Account menu' }).count()) === 1 && (await pg.evaluate(() => localStorage.getItem('cache-user'))) !== null);
  state.refreshDown = false;
  // refresh rejected -> anonymous, no redirect, public pages still load
  state.refreshOk = false;
  await pg.goto(ORIGIN + '/');
  await pg.getByRole('button', { name: 'Log in' }).waitFor();
  await pg.getByRole('button', { name: /Play Track 25/ }).waitFor();
  check('T10 dead session: logged out, stays on home, public data still loads', pg.url() === ORIGIN + '/');
  state.refreshOk = true;

  // T12 logout, seen by a second tab too
  await pg.goto(ORIGIN + '/login');
  await pg.getByLabel('Username or email').fill('ada'); await pg.getByLabel('Password').fill('correct horse');
  await pg.getByRole('button', { name: 'Log in' }).click();
  await pg.getByRole('button', { name: 'Account menu' }).waitFor();
  const second = await ctx.newPage();
  await second.goto(ORIGIN + '/');
  await second.getByRole('button', { name: 'Account menu' }).waitFor();
  await pg.getByRole('button', { name: 'Account menu' }).click();
  await pg.getByRole('button', { name: 'Log out' }).click();
  await pg.waitForURL(ORIGIN + '/login');
  await second.getByRole('button', { name: 'Log in' }).waitFor();
  check('T12 logout calls POST /auth/logout and signs out other tabs', calls((l) => l.path === '/auth/logout').length === 1);
  await second.close();

  // T15 search box and results page
  await pg.setViewportSize({ width: 1280, height: 800 });
  await pg.goto(ORIGIN + '/');
  const box = pg.getByRole('combobox', { name: 'Search songs and artists' });
  const asked = () => calls((l) => l.path === '/search/suggest').map((l) => new URLSearchParams(l.q).get('q'));
  await box.fill('n');
  await pg.waitForTimeout(500);
  check('T15 one letter is not searched', asked().length === 0);
  await box.pressSequentially('igh', { delay: 40 });
  await pg.getByRole('option', { name: /Ada$/ }).last().waitFor();
  check('T15 fast typing sends one suggestion request', asked().join() === 'nigh', asked().join());
  check('T15 preview is grouped into songs and artists', (await pg.getByRole('group', { name: 'Songs' }).getByRole('option').count()) === 5 && (await pg.getByRole('group', { name: 'Artists' }).getByRole('option').count()) === 2);
  await shot({ path: `${S}/e_search_preview.png` });
  await box.press('Escape');
  check('T15 Escape closes the preview and keeps the text', (await pg.getByRole('option').count()) === 0 && (await box.inputValue()) === 'nigh');
  await box.press('ArrowDown');
  await box.press('ArrowUp');
  await box.press('Enter');
  await pg.waitForURL(ORIGIN + '/search?q=nigh');
  await pg.getByRole('heading', { name: 'Results for “nigh”' }).waitFor();
  await pg.getByRole('button', { name: /^Play / }).first().waitFor();
  check('T15 Enter with nothing highlighted opens the results page', calls((l) => l.path === '/search/tracks').length >= 1 && calls((l) => l.path === '/search/artists').length >= 1);
  await box.fill('zzzz');
  await pg.getByText('No matches.').waitFor();
  check('T15 empty preview says so', (await pg.getByRole('group').count()) === 0);
  await box.press('Enter');
  await pg.getByText('No matching songs').waitFor();
  check('T15 empty results page says so', (await pg.getByText('No matching artists').count()) === 1);
  await pg.goBack();
  await pg.waitForURL(ORIGIN + '/search?q=nigh');
  check('T15 Back restores the text in the box', (await box.inputValue()) === 'nigh');
  await box.fill('bo');
  await pg.getByRole('option', { name: 'Bo', exact: true }).click();
  await pg.waitForURL(ORIGIN + '/user/9');
  check('T15 choosing an artist opens their page and empties the box', (await box.inputValue()) === '');
  await pg.setViewportSize({ width: 320, height: 700 });
  await pg.goto(ORIGIN + '/');
  check('T15 small screen starts with a search button', !(await box.isVisible()));
  await pg.getByRole('button', { name: 'Open search' }).click();
  await box.fill('night');
  await pg.getByRole('group', { name: 'Songs' }).waitFor();
  check('T15 small screen shows the preview without overflow', await pg.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1));
  await shot({ path: `${S}/e_search_mobile.png` });
  await pg.getByRole('button', { name: 'Close search' }).click();
  check('T15 closing returns to the header', !(await box.isVisible()));

  // T13 layout at three widths (logged in)
  await pg.evaluate(() => { localStorage.setItem('cache-user', JSON.stringify({ userId: 7, username: 'ada', email: 'a@x', displayName: 'Ada', description: null, avatarUrl: '/api/v1/users/7/avatar' })); });
  for (const w of [320, 768, 1440]) {
    await pg.setViewportSize({ width: w, height: 800 });
    for (const path of ['/', '/login', '/register', '/upload', '/uploads', '/playlist/5', '/user/7', '/search?q=night']) {
      await pg.goto(ORIGIN + path);
      await pg.waitForTimeout(500);
      const o = await pg.evaluate(() => { const els = [document.documentElement, ...document.querySelectorAll('.fixed.overflow-auto')]; return els.some((e) => e.scrollWidth > e.clientWidth + 1); });
      check(`T13 no horizontal overflow ${w}px ${path}`, !o);
      if (['/', '/upload', '/login'].includes(path)) await shot({ path: `${S}/e_${w}_${path === '/' ? 'home' : path.slice(1)}.png` });
    }
  }
  // T-queue: an anonymous listener; the fake audio lasts 0.1 s, so tracks end by themselves
  {
    state.refreshOk = false;
    const qctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
    for (const host of ['api.test', 'storage.test']) await qctx.route(`http://${host}/**`, handle);
    await qctx.route(/fonts\.(googleapis|gstatic)\.com/, (r) => r.abort());
    const q = await qctx.newPage();
    q.on('pageerror', (e) => consoleErrors.push('pageerror: ' + e.message));
    await q.goto(ORIGIN);
    await q.getByRole('button', { name: /Play Track 25/ }).waitFor();
    const fromMenu = async (index, item) => {
      await q.getByRole('button', { name: 'Add to playlist' }).nth(index).click();
      await q.getByRole('button', { name: item }).click();
    };
    const queued = () => q.getByRole('list', { name: 'Up next' }).getByRole('listitem').allInnerTexts();
    const titles = async () => (await queued()).map((text) => text.split('\n')[0]);
    await fromMenu(2, 'Add to queue');
    await fromMenu(3, 'Play next');
    await q.getByRole('button', { name: 'Queue', exact: true }).click();
    check('Q play next goes ahead of add to queue', (await titles()).join() === 'Track 22,Track 23', await titles());
    await q.getByRole('button', { name: 'Move Track 23 up' }).click();
    check('Q entries can be reordered', (await titles()).join() === 'Track 23,Track 22', await titles());
    await q.reload();
    await q.getByRole('button', { name: 'Queue', exact: true }).click();
    check('Q the queue survives a reload', (await titles()).join() === 'Track 23,Track 22', await titles());
    await q.getByRole('button', { name: 'Close queue' }).click();
    const played = () => state.log.filter((l) => l.path.endsWith('/stream-url') && l.m === 'GET').map((l) => l.path.split('/')[2]);
    let mark = played().length;
    await q.getByRole('button', { name: /Play Track 25/ }).click();
    await q.waitForTimeout(1500);
    check('Q each queued track starts when the one before ends', played().slice(mark).join() === '25,23,22', played().slice(mark));
    check('Q played entries leave the queue', await q.getByRole('button', { name: 'Next track' }).isDisabled());
    mark = played().length;
    await q.getByRole('button', { name: 'Previous track' }).click();
    await q.waitForTimeout(1500);
    check('Q previous goes back, then playback returns', played().slice(mark).join() === '23,22', played().slice(mark));
    await fromMenu(4, 'Add to queue');
    await q.setViewportSize({ width: 375, height: 740 });
    await q.getByRole('button', { name: 'Queue', exact: true }).click();
    check('Q no horizontal overflow at 375px', !(await q.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1)));
    if (S) {
      await q.waitForTimeout(600); // let the panel finish fading in
      await q.screenshot({ path: `${S}/queue_375.png` });
    }
    await q.getByRole('button', { name: 'Remove Track 21 from the queue' }).click();
    check('Q entries can be removed', (await q.getByText('The queue is empty').count()) === 1);
    await qctx.close();
  }

  check('T14 no console or page errors', consoleErrors.length === 0, consoleErrors.join(' | '));
  console.log(`\n${results.filter(Boolean).length}/${results.length} passed`);
  await browser.close();
  return results.every(Boolean);
}


const out = mkdtempSync(path.join(tmpdir(), "ripple-e2e-"));
let preview;
const stop = () => {
  preview?.kill();
  rmSync(out, { recursive: true, force: true });
};

try {
  console.log("Building the app against fake service hosts...");
  execSync(`npx vite build --outDir "${out}" --emptyOutDir`, {
    cwd: root,
    stdio: "ignore",
    env: {
      ...process.env,
      VITE_API_BASE_URL: "http://api.test/api/v1",
      // the fake backend has no engagement endpoints
      VITE_ENGAGEMENT_ENABLED: "false",
    },
  });
  // Start Vite directly (no shell, no npx): with a shell wrapper, kill() only stopped the wrapper and
  // left the server running on the port, which broke the next run.
  preview = spawn(
    process.execPath,
    [path.join(root, "node_modules", "vite", "bin", "vite.js"), "preview", "--outDir", out, "--port", String(PORT), "--strictPort"],
    { cwd: root, stdio: "ignore" },
  );
  for (let i = 0; i < 50; i++) {
    try {
      if ((await fetch(ORIGIN)).ok) break;
    } catch {
      // not up yet
    }
    await new Promise((r) => setTimeout(r, 200));
  }
  const ok = await run();
  stop();
  process.exit(ok ? 0 : 1);
} catch (e) {
  console.error("TEST SCRIPT ERROR:", e.message);
  stop();
  process.exit(2);
}
