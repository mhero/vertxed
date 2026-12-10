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

- GET /api/movies
- GET /api/movies/:id
- POST /api/movies
- PUT /api/movies/:id
- DELETE /api/movies/:id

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
```

## GET Response Example

```json
[
  {
    "id": "5ca4f682358fa940d6ddcb3a",
    "name": "The Shawshank Redemption",
    "rate": "9.3"
  },
  {
    "id": "5ca4f682358fa940d6ddcb3b",
    "name": "The Godfather",
    "rate": "9.2"
  },
  {
    "id": "5ca51fc975b271782980e1f8",
    "name": "The",
    "rate": "9.332"
  }
]
```