# vertxed

small REST api using [vertx](https://vertx.io) tool-kit

## Bootstrap (first time only)

Everything runs in Docker and is configured through `.env`. Copy the template and edit it:

```
cp .env.example .env
```

Then start it:

```
docker compose up
```

On start the app hashes `AUTH_USER_PASSWORD` in memory and creates the JWT keystore (`keystore.jceks`) if it is missing or does not open with `KEYSTORE_PASSWORD`. Delete the file to rotate the key. `.env` is gitignored, keep it that way.

Required variables: `MONGO_CONNECTION_STRING`, `AUTH_USER_NAME`, `AUTH_USER_PASSWORD`, `KEYSTORE_PASSWORD`.
Optional: `MONGO_DB` (vertxd), `HTTP_PORT` (8080), `KEYSTORE_TYPE` (jceks), `KEYSTORE_PATH` (keystore.jceks).

## Endpoints

- GET /api/movies?limit=50&after=:id&name=prefix (paged, see below)
- GET /api/movies/export (streams every movie as NDJSON)
- POST /api/movies/import (streams an NDJSON body into the database)
- GET /api/movies/:id
- POST /api/movies
- PUT /api/movies/:id
- DELETE /api/movies/:id

## Paging, export and import

`GET /api/movies` is paged by `_id` (keyset pagination, fast however deep you go). `limit` defaults to 50 and is capped at 500, `after` is the `nextCursor` of the previous page, `name` filters by name prefix. The last page has `nextCursor: null`.

```json
{"items": [{"id": "...", "name": "...", "rate": "..."}], "nextCursor": "5ca4f682358fa940d6ddcb3b"}
```

`GET /api/movies/export` sends one JSON movie per line as the Mongo cursor is read, honouring backpressure, so memory stays flat for any collection size.

`POST /api/movies/import` takes one JSON movie per line (`name` is required). The body is read as it arrives and written in batches of 1000, so memory stays flat for any upload size (limits: 64 KB per line, 256 MB per upload). The answer says how many were imported and rejected, with the first reasons.

All other request bodies are limited to 1 MB (413 above that).

## Runable by

```
docker-compose up
```

## Example requests

```
token=$(curl --request POST --data '{"user_name":"marco","user_password":"change-me"}' http://localhost:8080/login)
curl --request GET  -H "Authorization: Bearer $token" http://localhost:8080/protected/api/movies
curl --request GET  -H "Authorization: Bearer $token" http://localhost:8080/protected/api/movies/626b0ab4bcee077d94958c59
curl --request POST -H "Authorization: Bearer $token"  --data '{"name":"xyz","rate":"7.1"}' http://localhost:8080/protected/api/movies
curl --request PUT  -H "Authorization: Bearer $token"  --data '{"name":"wxyz","rate":"7.2"}' http://localhost:8080/protected/api/movies/626b0ab4bcee077d94958c59
curl --request DELETE -H "Authorization: Bearer $token" http://localhost:8080/protected/api/movies/626b0ab4bcee077d94958c59
curl --request GET  -H "Authorization: Bearer $token" "http://localhost:8080/protected/api/movies?limit=2&after=626b0ab4bcee077d94958c59"
curl --request GET  -H "Authorization: Bearer $token" http://localhost:8080/protected/api/movies/export > movies.ndjson
curl --request POST -H "Authorization: Bearer $token" --data-binary @movies.ndjson http://localhost:8080/protected/api/movies/import
```

## GET Response Example

```json
{
  "items": [
    {
      "id": "5ca4f682358fa940d6ddcb3a",
      "name": "The Shawshank Redemption",
      "rate": "9.3"
    },
    {
      "id": "5ca4f682358fa940d6ddcb3b",
      "name": "The Godfather",
      "rate": "9.2"
    }
  ],
  "nextCursor": "5ca4f682358fa940d6ddcb3b"
}
```
