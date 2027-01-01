# Ripple frontend

React + TypeScript + Vite + Tailwind CSS (v4) + TanStack Query.

## Scripts

```bash
npm install
npm run dev         # dev server
npm run lint        # ESLint
npm run typecheck   # tsc -b
npm run build       # typecheck + production build
npm test            # unit and component tests
npm run test:coverage # the same, with coverage; fails below the thresholds
npm run check:bundle  # after a build: fails if the first load exceeds its size budget
npm run test:e2e    # browser tests against a fake backend that follows the contract
```

## Configuration

Copy `.env.example` to `.env`:

| Variable | Meaning |
|---|---|
| `VITE_API_BASE_URL` | API gateway base, including `/api/v1`. The default, `/api/v1`, goes through the dev server's proxy to port 8000 |
| `VITE_ENGAGEMENT_ENABLED` | `false` hides likes, for when `engagement_service` is not running |

## API Contract v1

The client follows `API_CONTRACT.md`. Where things live:

| Folder / file | Job |
|---|---|
| `src/api/types.ts` | Types for every request and response (`Page<T>`, `Track`, `Playlist`, `UserRef`, ...) |
| `src/api/client.ts` | One axios factory for every service: bearer token, refresh-and-retry on `TOKEN_EXPIRED`, never for `/auth/*` |
| `src/api/session.ts` | Access token (in memory) and the refresh, shared between callers and tabs (the refresh token is single use) |
| `src/api/errors.ts` | `getProblem`, `messageFor`, `fieldErrors`: branch on the error `code`, never on `detail` |
| `src/api/urls.ts` | `resolveApiUrl` for `avatarUrl` / `artworkUrl` (server-relative paths) |
| `src/hooks/usePagedQuery.ts` | Loads the page envelope with a "Load more" button |
| `src/services/*` | One function per endpoint |

Notes:

- Image URLs are used as the server gives them; only the origin is added.
- After an avatar upload a `?v=` query is added once, because v1 sends no cache headers.
- The search box is disabled: v1 has no search endpoint.
- Uploads: `POST /uploads`, then `PUT` straight to storage with exactly the returned headers, then `POST /uploads/{id}/complete`, then poll `GET /tracks/{id}` until `READY` or `FAILED`. The audio file is checked (type, 200 MB) before the draft is created.

## Browser tests

`npm run test:e2e` builds the app, serves it and runs the Playwright tests in
`e2e/` against a fake backend (`e2e/support/backend.ts`) that answers as
`API_CONTRACT.md` describes. Each test starts with fresh backend state.
First time only: `npx playwright install chromium`.

A failed test keeps a trace and a screenshot; `npx playwright show-report` opens them.

## Smoke test against the real backend

`npm run test:smoke` needs Docker and Git. It generates throwaway secrets and a config repository,
starts the services from the repository's Compose files, then registers, logs in, uploads, plays and
likes a track in the browser. Everything it created is removed afterwards.

Stop your development stack first, because both use the same ports. Its data is not touched: the
test runs as a separate Compose project. `KEEP_STACK=1 npm run test:smoke` leaves the containers up.

## What the UI covers

Register, login, refresh and logout; browse tracks, artists and playlists (paged);
play; create playlists and add or remove tracks; edit or delete a playlist you own;
upload a track, watch it process, edit its details and artwork, delete it; "My
uploads" with a status filter; change your avatar and your description.
