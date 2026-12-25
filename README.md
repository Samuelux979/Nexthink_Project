# RAG news system

Collects news from external APIs every day, classifies their sentiment and stores them in OpenSearch
as vectors, so that they can be searched by meaning and not only by exact words.

```mermaid
flowchart LR
    apis[News APIs] -->|every day| ingestion[news-ingestion-service]
    ingestion -->|articles, sentiment and vectors| opensearch[(OpenSearch)]
    ingestion --> metrics[data/metrics.json]
    user[User] -->|GET /search| search[search-service]
    search -->|k-NN query| opensearch
```

The reasons behind each decision, with the alternatives and the measurements, are in
[docs/decisions.md](docs/decisions.md).

## Getting started

You need Docker with Compose 2.24 or later and about 4 GB of free memory. Java is not needed.

1. Copy `.env.example` to `.env` and write your [NewsAPI](https://newsapi.org/) key. Without a key, that
   source is skipped and the other one, Spaceflight News, still works.
2. Start everything. The first time takes several minutes because of the downloads:

   ```
   docker compose up --build -d --wait
   ```

The news are collected every day at 8:00 (Madrid time), so there is nothing to search until the first run.
To try the system without waiting, launch one run by hand. This is only meant for testing, since the
daily use relies on the schedule:

```
curl -X POST http://localhost:8081/ingestions
```

In Windows PowerShell, write `curl.exe` instead of `curl`.

`docker compose down` stops everything and keeps the data. `docker compose logs -f` shows the logs.

## Searching

```
curl "http://localhost:8080/search?q=rocket%20launch&page=0&size=5"
```

| Parameter | Meaning |
|---|---|
| `q` | What to search, in English, up to 200 characters |
| `page` | Page number, starting at 0 (default: 0) |
| `size` | Results per page, up to 20 (default: 5) |

```json
{
  "results": [
    {
      "title": "...",
      "content": "...",
      "url": "https://...",
      "source": "SpaceflightNews",
      "timestamp": "2026-12-22T08:00:00Z",
      "sentiment": "neutral",
      "score": 0.87
    }
  ],
  "page": 0,
  "size": 5,
  "total": 1
}
```

Articles that are not similar enough are left out, so a query unrelated to the stored news returns an empty list.

## Adding a news API

Any API that returns JSON to a GET request can be added without changing the code:

1. Add a block to [config/sources.yaml](config/sources.yaml), which explains every field:

   ```yaml
   - name: MyApi
     url: https://api.example.com/news
     headers:
       Authorization: ${MY_API_KEY}
     schedule: "0 30 7 * * ?"
     itemsPath: $.data.items
     responseMapping:
       title: $.headline
       content: $.summary
       url: $.link
       timestamp: $.date
   ```

2. If it needs a key, add it to `.env`, such as `MY_API_KEY=...`.
3. Apply the changes: `docker compose up -d --force-recreate news-ingestion-service`

## Metrics

`data/metrics.json` is updated after each run of each source. It has the totals and the history:

```json
{
  "total_fetched": 30,
  "positive_count": 2,
  "negative_count": 3,
  "neutral_count": 7,
  "failed_requests": 1,
  "runs": [
    {
      "started_at": "2026-12-24T07:00:00Z",
      "source": "NewsAPI",
      "status": "OK",
      "reason": null,
      "total_fetched": 30,
      "positive_count": 2,
      "negative_count": 3,
      "neutral_count": 7,
      "failed_requests": 1,
      "created": 11,
      "updated": 1,
      "unchanged": 18,
      "rejected": []
    }
  ]
}
```

The sentiment only counts new and updated articles. Otherwise, an article returned by the API for several
days would be counted every day.

## Configuration

These variables are optional and go in `.env`:

| Variable | Default | Meaning |
|---|---|---|
| `NEWS_API_KEY` | | Key of NewsAPI |
| `LOG_LEVEL` | `INFO` | `DEBUG` shows every step |
| `INGESTION_TIME_ZONE` | `Europe/Madrid` | Time zone of the schedules |
| `SEARCH_MIN_SCORE` | `0.81` | Minimum similarity of the results, from 0 to 1 |

The examples used to classify the sentiment are in
[config/sentiment-examples.yaml](config/sentiment-examples.yaml).

On Linux, the ingestion service writes in `data/` as the user 1000. If yours is another one (`id -u`),
run `chmod a+w data` once.

## Development

With JDK 21 or later:

```
docker compose up -d --wait opensearch
./mvnw verify
```

The integration tests use that OpenSearch, with their own temporary indexes. To run a service outside
Docker, stop its container and use:

```
./mvnw -pl search-service -am install -DskipTests
./mvnw -pl search-service spring-boot:run
```

| Folder | Content |
|---|---|
| `news-ingestion-service` | Fetching, parsing, sentiment, storage and metrics |
| `search-service` | Search API |
| `news-common` | Embedding model and OpenSearch client, shared by both |
| `config` | News sources and examples for the sentiment |

## Limitations

- It is designed to run locally: OpenSearch and `POST /ingestions` have no password, and with Docker the ports are
  only reachable from the same computer.
- It only works well with news and queries in English.
- The sentiment is wrong in about 2 out of 10 articles.

The complete list is in [docs/decisions.md](docs/decisions.md#out-of-scope-and-known-limitations).
