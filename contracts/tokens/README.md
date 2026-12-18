# Token contract

The access tokens that auth_service signs and audio_service checks. They are **a contract, not an
internal class**: two programs each have their own `JWTUtils`, and neither may change the rules
alone. `access-tokens.v1.json` holds a public key and one golden token per case. **The tests of both
services read this same file**, so a change to the issuer, the subject, the id claim or the
algorithm in one program that the other does not follow fails a test, not production. (The same
idea as `contracts/events/`; there is no shared library on purpose.)

## The rules

| | User access token | Service token |
|---|---|---|
| Signed by | auth_service, RS256, its private key | the same |
| Checked with | the public key (`rsa.public-key` in both services) | the same |
| `iss` | `a-ms` | `a-ms` |
| `sub` | `User` | `service` |
| `id` | the user id, as a **string** of digits (`"7"`) | the client id (`"audio-service"`) |
| `iat`, `exp` | both set; `exp` is `iat` plus `ACCESS_TOKEN_EXPIRATION` minutes | the same |
| Accepted by | auth_service (users), audio_service (users) | auth_service (`/internal`) only |

A token is refused (401) when the signature is wrong, the algorithm is not RS256, the issuer or
subject differ, or it has expired. audio_service also refuses a user token whose `id` is not a
number. **A user token never opens `/internal` and a service token never opens a user endpoint**:
the subject decides.

## The golden file

`access-tokens.v1.json`: `publicKeyPem` plus `tokens`, each with `acceptedAs` (`User`, `service` or
null), the `id` it carries, and `rejection` (`expired`, `invalid` or null) for the ones that must be
refused. `validUser` and `validService` must be accepted as their subject and refused as the other;
every other token must be refused as both.

The private key is not stored. To change a rule, edit the README and `generate.py`, run
`python3 generate.py` (needs `pip install pyjwt cryptography`; it makes a new throwaway key pair and
rewrites the file), then fix both services until their tests pass.

## Key ids and changing the key

Every token auth_service signs carries a `kid` in its header: the first 16 bytes of the SHA-256 of
the public key's encoded form, base64url without padding. It is computed from the key, so the signer
and every checker agree on it with nothing to configure. A program accepts tokens from the key in
`rsa.public-key` and from any keys listed in `rsa.additional-public-keys`; it finds the key by the
`kid`, and a token that names a key it does not have is refused (401). A token **without** a `kid`
(signed before ids existed) is checked against `rsa.public-key`.

To replace the key without logging anyone out, in this order:

1. Make the new pair. Add the **new public key** to `rsa.additional-public-keys` of audio_service and
   restart it (one instance at a time).
2. Switch auth_service: `rsa.private-key` and `rsa.public-key` become the new pair, and the **old
   public key** goes into its `rsa.additional-public-keys` (it still has to check the tokens it signed
   a moment ago). Restart it. New tokens now carry the new `kid`.
3. Wait for `ACCESS_TOKEN_EXPIRATION` minutes (refresh tokens are not JWTs, so they are not
   affected).
4. In audio_service, make the new public key `rsa.public-key` and empty `rsa.additional-public-keys`;
   in auth_service, empty `rsa.additional-public-keys`. Restart both.

The golden file has no `kid` on purpose: it checks that older tokens still work.
