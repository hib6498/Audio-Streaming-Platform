# Event contracts

Messages that cross a service boundary through RabbitMQ. They are **contracts**, not internal
classes: three programs (auth_service, audio_service and the Python transcoding worker) read and
write them, and none of them may change a message alone. The `*.v1.json` files in this directory
are the golden examples. **The tests of every program that touches a message read these same
files**, so a change in one program that the others do not follow fails a test, not production.

## The messages

| Message | Queue | Written by | Read by | Example |
|---|---|---|---|---|
| Transcode requested | `track.transcode` | audio_service (`TrackProcessEvent`) | transcoding worker | `track-transcode-requested.v1.json` |
| Transcode succeeded | `track.transcode.complete` | transcoding worker | audio_service (`TrackProcessingCompleteEvent`) | `track-transcode-succeeded.v1.json` |
| Transcode failed | `track.transcode.complete` | transcoding worker | audio_service (`TrackProcessingCompleteEvent`) | `track-transcode-failed.v1.json` |
| User profile changed | `user` (exchange `user.exchange`, key `user.info`) | auth_service (`UserProfileChanged`) | audio_service (`UserProfileChanged`) | `user-profile-changed.v1.json` |
| User profile changed | `engagement.users` (same exchange and key) | auth_service | engagement_service | `user-profile-changed.v1.json` |
| Catalog changed | `engagement.catalog` (exchange `catalog.exchange`, key = `type`) | audio_service (`CatalogChanged`) | engagement_service (`CatalogChanged`) | `catalog-changed.v1.json` |

Bodies are JSON (`content_type: application/json`).

### Transcode requested

| Field | Type | Meaning |
|---|---|---|
| `schemaVersion` | integer | `1` |
| `trackId` | integer | The track the file belongs to |
| `s3Key` | string | Where the uploaded original is (read it, delete it when done) |
| `outputKey` | string | Where to write the result. The worker never chooses a key. Must differ from `s3Key` |

### Transcode succeeded / failed

| Field | Type | Meaning |
|---|---|---|
| `schemaVersion` | integer | `1` (an older worker may leave it out: that means `1`) |
| `trackId` | integer | The track from the request |
| `status` | string | `SUCCESS` or `FAILED` |
| `s3Key` | string | Only with `SUCCESS`: the key of the result (the request's `outputKey`) |
| `error` | string | Only with `FAILED`: why. Free text, shown to the track's owner only, cut to 500 characters |

### User profile changed

A snapshot of what the other services need to show a user. Sent after registration commits.

| Field | Type | Meaning |
|---|---|---|
| `schemaVersion` | integer | `1` (missing means `1`) |
| `userId` | integer | The user |
| `username` | string | Login name. Never shown publicly |
| `displayName` | string | The name shown next to the user's tracks and playlists |

### Catalog changed

| Field | Type | Meaning |
|---|---|---|
| `schemaVersion` | integer | `1` |
| `type` | string | `track.published`, `track.deleted`, `playlist.created`, `playlist.deleted` or `artist.upserted` |
| `id` | integer | The track, playlist or user, as named by `type` |

Messages can arrive twice or out of order. Ids are never reused, so a deletion is final.

## Rules

1. **Unknown fields are ignored.** A reader never fails because a message has more fields than it
   knows.
2. **Adding an optional field does not change `schemaVersion`.** Removing a field, renaming it,
   or changing what it means does: the version goes up by one, and the old and new version are
   both documented here until no producer sends the old one.
3. **A reader rejects a version newer than it knows** (a rejected message goes to the dead-letter
   queue). It never guesses.
4. **A message without `schemaVersion` is version 1.**
5. **The type of a message is decided by its queue, not by a header.** Readers do not look at the
   `__TypeId__` header; writers need not send one. Java class names are not part of the contract.
6. Messages never carry a database entity, a password, an email address or a token.
