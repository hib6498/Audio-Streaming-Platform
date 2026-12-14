# Ripple frontend

React + TypeScript + Vite + Tailwind CSS (v4) + TanStack Query.

## Scripts

```bash
npm install
npm run dev         # dev server
npm run lint        # ESLint
npm run typecheck   # tsc -b
npm run build       # typecheck + production build
```

## Configuration

Copy `.env.example` to `.env`:

| Variable | Meaning |
|---|---|
| `VITE_AUTH_API_BASE_URL` | `auth_service` base, including `/api/v1` |
| `VITE_AUDIO_API_BASE_URL` | `audio_service` base, including `/api/v1` |

## API Contract v1

The client follows `API_CONTRACT.md`. Where things live:

| Folder / file | Job |
|---|---|
| `src/api/types.ts` | Types for every request and response (`Page<T>`, `Track`, `Playlist`, `UserRef`, ...) |
| `src/api/client.ts` | One axios factory for both services: bearer token, refresh-and-retry on `TOKEN_EXPIRED`, never for `/auth/*` |
| `src/api/session.ts` | Access token storage and the single shared refresh (the refresh token is single use) |
| `src/api/errors.ts` | `getProblem`, `messageFor`, `fieldErrors`: branch on the error `code`, never on `detail` |
| `src/api/urls.ts` | `resolveAuthUrl` / `resolveAudioUrl` for `avatarUrl` / `artworkUrl` (server-relative paths) |
| `src/hooks/usePagedQuery.ts` | Loads the page envelope with a "Load more" button |
| `src/services/*` | One function per endpoint |

Notes:

- Image URLs are used as the server gives them; only the origin is added.
- After an avatar upload a `?v=` query is added once, because v1 sends no cache headers.
- The search box is disabled: v1 has no search endpoint.
- Uploads: `POST /uploads`, then `PUT` straight to storage with exactly the returned headers, then `POST /uploads/{id}/complete`, then poll `GET /tracks/{id}` until `READY` or `FAILED`. The audio file is checked (type, 200 MB) before the draft is created.
