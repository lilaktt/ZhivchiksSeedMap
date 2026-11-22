# Sync server (optional)

Gives players a shared list of **visited** and **looted** structures. Everyone who has the mod and this server's
address configured sees on the map where someone has already been, and auto-advance skips those structures.
The mod works fully without it — each player then only sees their own marks. A free Firebase Realtime Database
does the same job without hosting anything (see the in-game guide under "Shared…").

Python 3 (standard library only) + SQLite. Listens on `127.0.0.1:8790` and is meant to sit behind a reverse proxy.

## Run with Docker

```sh
echo "SYNC_TOKEN=$(openssl rand -hex 24)" > sync.env      # the secret, give it to your players
docker build -t seedmap-sync .
docker run -d --name seedmap-sync --restart unless-stopped \
  -p 127.0.0.1:8790:8790 -v seedmap-sync-data:/data --env-file sync.env \
  --read-only --tmpfs /tmp:size=8m --memory 128m --cpus 0.5 seedmap-sync
```

Then put a reverse proxy in front of it (see `nginx.example.conf`), preferably with HTTPS.

## Mod setup

In game: Map → World → **Shared…** → paste the server address. Put the token into `config/zhivchiks_seedmap.json`:

```json
"syncUrl": "https://example.com/seedmap-sync",
"syncToken": "the same SYNC_TOKEN"
```

## API

Every request needs the `X-Zhivchik-Token` header.

* `GET /health`
* `GET /api/visited?world=<server|seed|world type>&since=<ms>` → `{"now": ms, "items": [{dim, x, z, cat, by, t}]}`
* `POST /api/visited` `{"world": ..., "items": [{dim, x, z, cat, by}]}` — up to 500 items; a `cat` starting with
  `looted:` marks a looted structure and overrides a plain "visited".

Limits: 120 requests per minute per IP, body up to 64 KB, up to 100,000 rows per world.
