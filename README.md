# Ripple (Audio Streaming Platform)

Ripple is an audio streaming platform. Artists sign up, upload tracks, and organise them into playlists; listeners browse artists and stream tracks.

**What you can do with it**

- Register and log in (JWT authentication)
- Upload audio files directly to object storage using presigned URLs
- Have uploads converted to Opus/OGG in the background
- Edit track metadata, cover art and featured artists
- Browse artists and their discographies, build playlists, and stream tracks

## What's in the repo

| Part | Folder | What it is | Port |
|---|---|---|---|
| Auth service | `auth_service/` | Spring Boot. Registration, login, JWT issuing, profile pictures | 8080 |
| Audio service | `audio_service/` | Spring Boot. Tracks, playlists, artists, uploads, streaming | 8090 |
| Engagement service | `engagement_service/` | Spring Boot. Listener activity such as likes and plays | 8100 |
| Common library | `common/` | Infrastructure shared by the Spring services: security, outbox, rate limiting | none |
| Transcoding worker | `transcoding/` | Python. Converts uploaded audio in the background | none |
| Config server | `config/` | Spring Cloud Config. Serves configuration to the Spring services | 8888 |
| API gateway | `gateway/` | Single entry point that routes `/api/v1` to the services | 8000 |
| Frontend | `frontend/` | React + Vite web app | 5173 |

It also needs four pieces of infrastructure, which `docker-compose.yml` provides: **PostgreSQL** (host port 5433), **RabbitMQ** (5672, management UI on 15672), **Garage**, an S3-compatible object store (3900), and **Redis** (6379).

Clients call every API through the gateway at `http://localhost:8000/api/v1`.

---

## Prerequisites

- Docker and Docker Compose
- Java 17
- Node.js 20.19+ (or 22.12+) and npm, for the frontend
- [uv](https://docs.astral.sh/uv/), only if you run the worker outside Docker (it then also needs `ffmpeg` installed)
- `openssl` and `git`, for the one-time setup below

---

## Setup (once)

### 1. Root `.env`

Create a file named `.env` in the repository root. Docker Compose reads it automatically, and git ignores it.

```bash
ENCRYPT_KEY=<any long random string>            # decrypts {cipher} values in the config repo
CONFIG_REPO_PATH=/absolute/path/to/config-repo  # see step 2
GARAGE_DEFAULT_ACCESS_KEY=GK<24 hex characters>
GARAGE_DEFAULT_SECRET_KEY=<64 hex characters>
# optional, both default to guest
# POSTGRES_USER=guest
# POSTGRES_PASSWORD=guest
```

Generate the values with:

```bash
openssl rand -hex 32            # ENCRYPT_KEY and GARAGE_DEFAULT_SECRET_KEY
echo "GK$(openssl rand -hex 12)"  # GARAGE_DEFAULT_ACCESS_KEY
```

`ENCRYPT_KEY` must be the same key that was used to encrypt the `{cipher}` values in the config repo. If you create a new key, re-encrypt those values (step 2).

### 2. Config repo

Both Spring services read their configuration from the config server, which serves it from a **git repository** on the `main` branch. Create one anywhere and point `CONFIG_REPO_PATH` at it:

```bash
mkdir config-repo && cd config-repo
git init -b main
# create the three files below, then:
git add . && git commit -m "config"
```

The config server only serves **committed** files, so commit after every change.

### Rate limits

Counts are kept in Redis. Each limit can be changed with `rate-limit.<name>.capacity` and `rate-limit.<name>.period` in the config repo, and `rate-limit.enabled=false` switches them all off.

| Name | Applies to | Default | If Redis is down |
|---|---|---|---|
| `login-ip` | logins from one address | 20 per minute | limits per instance |
| `login-account` | logins to one account from one address | 5 per minute | limits per instance |
| `register` | registrations from one address | 20 per hour | limits per instance |
| `refresh` | token refreshes from one address | 30 per minute | allows |
| `search` | searches by one user or address | 120 per minute | allows |
| `stream-url` | stream URLs for one user or address | 60 per minute | allows |
| `upload` | new uploads by one user | 20 per hour | allows |
| `image-upload` | artwork or avatar changes by one user | 10 per hour | allows |

Behind a proxy, set `server.request.header.forwarded.strategy` and have the proxy overwrite incoming forwarded headers. Otherwise every caller shares the proxy's address, or can fake their own.

### Response cache

The audio service caches its public lists and search results in Redis: search suggestions for 30 seconds, the rest for 60. Publishing, editing or deleting a track or playlist invalidates the affected responses at once. A corrected display name can take up to a minute to appear. Only the first five pages of a list are cached, and `cache.enabled=false` switches caching off.

Redis needs no entry for local development: both services default to `localhost:6379`. Elsewhere, set `spring.data.redis.host` and `spring.data.redis.port`. If you define `management.endpoint.health.group.dependencies.include`, add `redis` to it.

| File | Keys it must contain |
|---|---|
| `application.yml` (shared) | `spring.datasource.username`, `spring.datasource.password`, `spring.datasource.driver-class-name`, `spring.rabbitmq.host/port/username/password`, `rsa.public-key` |
| `audio-microservice.yml` | `server.servlet.context-path` (`/api/v1`), `spring.datasource.url` (database `audio_service`), `spring.jpa.hibernate.ddl-auto` (`validate`), `spring.cloud.aws.credentials.access-key` / `secret-key`, `spring.cloud.aws.s3.endpoint` (`http://localhost:3900`), `spring.cloud.aws.s3.path-style-access-enabled` (`true`), `spring.cloud.aws.region.static` (`garage`), `s3.track-bucket` (`music-store`), `s3.assets-bucket` (`music-store-assets`), `AUTH_SERVICE_BASE_URL` (`http://localhost:8080/api/v1`), `CLIENT_ID`, `CLIENT_SECRET`, plus the multipart size limits |
| `auth-microservice.yml` | `spring.datasource.url` (database `auth_service`), `rsa.private-key`, `STORAGE_LOCATION`, `REFRESH_KEY`, `ACCESS_TOKEN_EXPIRATION` (minutes), `REFRESH_TOKEN_EXPIRATION` (days) |
| `engagement-microservice.yml` | `spring.datasource.url` (database `engagement_service`); see `config-samples/` |

Notes:

- The Garage access and secret keys in `audio-microservice.yml` are the same pair as `GARAGE_DEFAULT_ACCESS_KEY` / `GARAGE_DEFAULT_SECRET_KEY` in the root `.env`.
- `CLIENT_ID` and `CLIENT_SECRET` are how the audio service logs in to the auth service. They must match the client the auth service registers on startup (`auth_service/.../audio_client/CredentialsSeed.java`).
- Generate the JWT signing key pair (3072-bit RSA). The public key goes in `application.yml`, the private key in `auth-microservice.yml`:

  ```bash
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out private.pem
  openssl pkey -in private.pem -pubout -out public.pem
  ```

- To store the private key (or any secret) encrypted, start the config server (step 5), then:

  ```bash
  curl -s http://localhost:8888/encrypt --data-binary @private.pem
  ```

  Put the output in the YAML as `"{cipher}<output>"`.

### 3. Local `application.properties` for each Spring service

Each service has a small, git-ignored `application.properties` in its own folder. It tells the service who it is and where the config server is.

`auth_service/application.properties`:

```properties
spring.application.name=auth-microservice
spring.config.import=configserver:http://localhost:8888
spring.jpa.hibernate.ddl-auto=update
```

`audio_service/application.properties`:

```properties
spring.application.name=audio-microservice
spring.config.import=configserver:http://localhost:8888
server.port=8090
ARTWORK_STORAGE_LOCATION=/absolute/path/to/an/existing/directory
```

The directory for `ARTWORK_STORAGE_LOCATION` (audio) and `STORAGE_LOCATION` (auth, set in the config repo) must exist and be writable.

### 4. Worker and frontend settings

```bash
cp transcoding/.env.example transcoding/.env
cp frontend/.env.example frontend/.env
```

In `transcoding/.env`, set `S3_ACCESS_KEY` and `S3_SECRET_KEY` to the Garage pair from step 1. The other defaults work with Docker Compose. If you run the worker outside Docker, change `RABBITMQ_URL` to `amqp://guest:guest@localhost:5672` and `S3_ENDPOINT` to `http://localhost:3900`.

The frontend sends every API call to `/api/v1`, which its dev server forwards to the API gateway on port 8000.

### 5. Start the infrastructure and create the databases and buckets

```bash
docker compose up -d postgres rabbit-mq garage redis config-server
```

Create the databases (PostgreSQL only creates a default one):

```bash
docker exec postgres psql -U guest -c "CREATE DATABASE audio_service;"
docker exec postgres psql -U guest -c "CREATE DATABASE auth_service;"
docker exec postgres psql -U guest -c "CREATE DATABASE engagement_service;"
```

Create the two buckets and give the access key permission on them:

```bash
docker exec garage /garage bucket create music-store
docker exec garage /garage bucket create music-store-assets
docker exec garage /garage bucket allow --read --write --owner music-store --key <ACCESS_KEY>
docker exec garage /garage bucket allow --read --write --owner music-store-assets --key <ACCESS_KEY>
```

Replace `<ACCESS_KEY>` with your `GARAGE_DEFAULT_ACCESS_KEY`. (Compose also creates an unused bucket called `my-bucket`; ignore it.)

---

## Run it

Start things in this order. The audio service must be up before the worker, because the audio service creates the RabbitMQ queues and the worker only attaches to them. It should also be up before you register users, so it is already listening for user events.

```bash
# 1. audio service (from the repository root)
./gradlew :audio_service:bootRun

# 2. transcoding worker, in Docker
docker compose up -d transcoder
#    or without Docker:
#    cd transcoding && uv sync && uv run worker.py

# 3. auth service
./gradlew :auth_service:bootRun

# 4. engagement service (likes and play counts)
./gradlew :engagement_service:bootRun

# 5. API gateway
./gradlew :gateway:bootRun
#    or in Docker:
#    docker compose up -d --build gateway

# 6. frontend
cd frontend && npm install && npm run dev
```

Open <http://localhost:5173>.

The audio service creates its own database tables on startup (Flyway migrations, in `audio_service/src/main/resources/db/migration`). The auth service creates its tables through Hibernate (`ddl-auto=update`).

### Try it

1. Register and log in from the web app.
2. Upload a track. The track first shows as not ready, then becomes playable once the worker has converted it.

To call the APIs directly, import `Audio Streaming.postman_collection.json` into Postman. It has requests for registering, logging in, uploading, playlists and more, and uses `auth_base_url` and `audio_base_url` variables.

### Public search

These need no login. All take `q` (2 to 50 characters) and match track titles and artist display names, never usernames.

- `GET /api/v1/search/suggest?q=` returns up to 5 tracks and 5 artists.
- `GET /api/v1/search/tracks?q=&page=&size=` and `GET /api/v1/search/artists?q=&page=&size=` are paged. Direct matches come first, then related ones. Very common words are cut off at a few hundred results.

Anonymous callers share one limit per IP address. Behind a proxy, set `server.request.header.forwarded.strategy` so that the address is the caller's.

### Artist picker search

`GET /api/v1/search/users?q=` on the audio service returns up to 8 users and needs a login. `q` is 2 to 50 characters and matches display names, allowing for typos. Start it with `@` to match the beginning of a username. Each user may make 120 search requests a minute (`search.rate-limit-per-minute`).

---

## Running the services in Docker

Instead of starting the services and the gateway yourself, Compose can run them all. Do the infrastructure and storage setup above first, and stop anything running from the IDE.

```bash
docker compose -f docker-compose.yml -f docker-compose.services.yml up -d --build
```

The frontend still runs with `npm run dev`.

---

## Deploying behind the gateway

- Make only port 8000 public. The services trust forwarding headers from private network addresses, so a client that reaches one directly can get around the rate limits. Keep the management ports private too.
- If the browser loads the frontend from another origin, set `CORS_ALLOWED_ORIGINS` (comma-separated) on the three services.
- The gateway takes the client address from the connection itself. With a load balancer in front of it, change `spring.cloud.gateway.server.webmvc.trusted-proxies`, or every client will appear to be the load balancer.

---

## Useful commands

| Task | Command |
|---|---|
| Stop everything in Docker | `docker compose down` |
| Wipe all data (databases, buckets, queues) | `docker compose down -v`, then redo "Start the infrastructure" |
| RabbitMQ management UI | <http://localhost:15672> (`guest` / `guest`) |
| Build a service image (from the repository root) | `docker build -f audio_service/Dockerfile .` |
| Run the common module tests | `./gradlew :common:test` |
| Hide likes and plays in the UI | set `VITE_ENGAGEMENT_ENABLED=false` in `frontend/.env` |
| Run the gateway tests | `./gradlew :gateway:test` |
| Run the engagement service | `./gradlew :engagement_service:bootRun` (API on 8100, health and metrics on 8101) |
| Send the existing catalog to the engagement service | start engagement_service once, then start audio_service with `catalog.backfill.on-startup=true` |
| Run the audio service tests | `./gradlew :audio_service:test` (needs Docker for the container-based tests) |
| Run the worker tests | `cd transcoding && python -m unittest discover -s tests -v` |
| Run several workers | `docker compose up -d --scale transcoder=3` |

## Troubleshooting

- **The config server won't start**: `ENCRYPT_KEY` or `CONFIG_REPO_PATH` is missing from the root `.env`, or the config repo has no commit on the `main` branch.
- **A service can't find its configuration**: you changed a file in the config repo but didn't commit it, or `spring.application.name` doesn't match the file name (`audio-microservice`, `auth-microservice`).
- **The worker logs "Queue not found"**: the audio service hasn't started yet. The worker keeps retrying and connects once it does.
- **"Port already in use"**: something else is using 8080, 8090, 5433, 5672, 3900 or 6379.
- **Uploads fail with an S3 error**: check that both buckets exist and that the access key has been allowed on them (step 5).