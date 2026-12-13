#!/usr/bin/env python3
"""Regenerates access-tokens.v1.json with a NEW throwaway key pair.

Needs: pip install pyjwt cryptography

The private key exists only while this script runs and is never written down, so nobody can mint
tokens that look like the golden ones. Run it only when the token rules in README.md change; then
run the tests of audio_service and auth_service, which both read the file this writes.
"""
import base64
import json
import pathlib

import jwt
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa

ISSUED_AT = 1577836800  # 2020-01-01: long in the past, so "not yet valid" never fires
LONG_AFTER = 4102444800  # 2100-01-01: the "valid" tokens do not run out
LONG_BEFORE = 978307200  # 2001-01-01: the expired token

key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
other = rsa.generate_private_key(public_exponent=65537, key_size=2048)
public_pem = key.public_key().public_bytes(
    serialization.Encoding.PEM, serialization.PublicFormat.SubjectPublicKeyInfo
).decode()


def token(signer=key, subject="User", issuer="a-ms", user_id="7", exp=LONG_AFTER):
    claims = {"sub": subject, "iss": issuer, "id": user_id, "iat": ISSUED_AT, "exp": exp}
    return jwt.encode(claims, signer, algorithm="RS256")


def b64(data):
    return base64.urlsafe_b64encode(json.dumps(data, separators=(",", ":")).encode()).rstrip(b"=").decode()


def unsigned():
    header = b64({"alg": "none", "typ": "JWT"})
    payload = b64({"sub": "User", "iss": "a-ms", "id": "7", "iat": ISSUED_AT, "exp": LONG_AFTER})
    return f"{header}.{payload}."


def tampered():
    head, _, signature = token().split(".")
    payload = b64({"sub": "User", "iss": "a-ms", "id": "8", "iat": ISSUED_AT, "exp": LONG_AFTER})
    return f"{head}.{payload}.{signature}"


def entry(description, value, accepted_as=None, user_id=None, rejection=None):
    return {
        "description": description,
        "token": value,
        "acceptedAs": accepted_as,
        "id": user_id,
        "rejection": rejection,
    }


golden = {
    "schemaVersion": 1,
    "algorithm": "RS256",
    "issuer": "a-ms",
    "userSubject": "User",
    "serviceSubject": "service",
    "idClaim": "id",
    "publicKeyPem": public_pem,
    "tokens": {
        "validUser": entry("A user's access token", token(), "User", "7"),
        "validService": entry(
            "A service token", token(subject="service", user_id="audio-service"), "service", "audio-service"
        ),
        "expiredUser": entry("A user token that ran out", token(exp=LONG_BEFORE), rejection="expired"),
        "wrongIssuer": entry("Signed by the right key, issued by someone else", token(issuer="evil"), rejection="invalid"),
        "wrongSubject": entry("Neither a user nor a service token", token(subject="Admin"), rejection="invalid"),
        "wrongKey": entry("Signed with another key", token(signer=other), rejection="invalid"),
        "unsigned": entry("alg none, no signature", unsigned(), rejection="invalid"),
        "tamperedPayload": entry("A user token whose id was changed after signing", tampered(), rejection="invalid"),
    },
}

out = pathlib.Path(__file__).with_name("access-tokens.v1.json")
out.write_text(json.dumps(golden, indent=2) + "\n")
print("wrote", out)
