# API baseline

`baseline.py` calls both services and records status codes, headers and the shape of every response, so that an upgrade which changes any of them is noticed. It needs Python 3 and no packages.

Start the whole stack (infrastructure, config server, both services and the transcoding worker) on a development database, then:

```sh
python3 scripts/baseline/baseline.py record    # writes baseline.json; commit it
python3 scripts/baseline/baseline.py compare   # exits 1 and lists differences
```

Run `compare` straight after `record` once: it should report no differences.

It covers the public API, not the internal service-to-service calls beyond their refusal of anonymous callers. Event messages and tokens have their own golden files in `contracts/`.
