# Token contract

The access tokens that auth_service signs and audio_service checks. They are **a contract, not an
internal class**: two programs each have their own `JWTUtils`, and neither may change the rules
alone. `access-tokens.v1.json` holds a public key and one golden token per case. **The tests of both
services read this same file**, so a change to the issuer, the subject, the id claim or the
algorithm in one program that the other does not follow fails a test, not production. (The same
idea as `contracts/events/`; there is no shared library on purpose, D-033.)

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

Not covered yet: key rotation. There is one key pair and no `kid`; see the plan's backlog.
