# Design decisions

What was decided, why, and which alternatives were left out. The goal is a professional
solution for the scope of the assignment: a system that runs locally with Docker.

## Foundations

| Decision | Why | Alternatives |
|---|---|---|
| **Java 21, Spring Boot 4.1.4, OpenSearch 3.10.1** | Java 21 is a widely used LTS version and Spring Boot 4.1 still receives free support | Java 25, Spring Boot 3.5 (its free support has ended) |
| **Two services plus a shared library, `news-common`** | Articles and queries must be embedded with the same model. If each service had its own copy of that code, they could end up with different models and the search would return bad results without any error | Duplicating the code; a third embedding service, which adds network calls and one more thing that can fail |
| **Local embedding model, `bge-small-en-v1.5`** | No account, cost or network needed. It clearly beats MiniLM in public retrieval benchmarks (nDCG@10 of 53.5 against 42.4 on average over 13 tasks) and reads up to 512 tokens instead of 256 | MiniLM, multilingual e5-small, OpenAI |
| **No interface over the embedding model** | There is only one implementation, and LangChain4j already provides an abstraction | A custom `EmbeddingProvider` |
| **ONNX Runtime pinned to 1.20.0** | The default version does not load on Windows with JDKs that bundle an old Visual C++ runtime | Asking every user to change their JDK |

## Ingestion

| Decision | Why | Alternatives |
|---|---|---|
| **Sources described in `config/sources.yaml`** | Adding an API that returns JSON to a GET request needs no code. `itemsPath` and the `url` and `timestamp` mappings extend the example of the assignment, because an API returns its articles inside a list | One client class per API |
| **Spaceflight News as second source** | It needs no key, so the project can be tried without registering, and its field names differ from NewsAPI, which proves that the mapping works | Another API with a key |
| **Headers and params are both supported** | Each API authenticates in its own way. The NewsAPI key travels in a header because URLs often end up in logs | Only params, as in the example |
| **Secrets only in `.env` or environment variables** | They never reach the repository, the logs or the API responses | Keys in the YAML file |
| **An invalid configuration stops the startup; a missing key only skips its source** | The first is a mistake in the project and should be seen at once. The second depends on each computer, and the other sources can still work | Treating both the same way |
| **3 attempts, waiting 1 s and 2 s, only for temporary errors** | Connection errors, timeouts, 5xx and 429 may be solved by waiting. A 401 or a 404 will not | Retrying everything |
| **Optional `dateFormat` per source: a date pattern or `unix`** | Otherwise every article of an API that does not use ISO-8601 would be rejected. A Unix date is a number, so no pattern can describe it. Seconds and milliseconds are told apart by their digits | Changing the code for each format |
| **Articles without title, url or valid date are rejected; empty content is allowed** | Without those fields an article cannot be identified, shown or sorted. A title without letters or numbers counts as missing. Some real articles have no description but are still useful | Rejecting them too |
| **Rejected articles are kept in a separate type, with the reason** | They can be audited, and the compiler guarantees that an incomplete article never reaches the index | Discarding them silently; a `valid` flag that every later step would have to check |
| **Every result has a status and a reason** | It explains why a source was skipped or failed. If all its articles are rejected it counts as failed | Only logging it |
| **One page of up to 100 articles per source** | It covers a daily run of both sources and saves requests: the free plan of NewsAPI allows 100 a day | Following every page |
| **One cron per source plus `POST /ingestions`** | The schedule is required and is the normal way to work. The endpoint is only a tool to launch a run by hand, for example to try the system | Only the schedule |
| **Logs at `INFO` for each run and `DEBUG` for each step** | They show how far a run got before failing, without filling the log in normal use | A single level |

## Vector storage

| Decision | Why | Alternatives |
|---|---|---|
| **Title and content are embedded together** | The title gives the topic and the content adds context. They fit in the 512 tokens of the model, so no chunking is needed | Only the title |
| **The id is the SHA-256 of the url** | The same article always gets the same id, so it cannot be stored twice. The url itself could exceed the 512 bytes allowed for an id | Random ids, which would need a search for duplicates |
| **Only new or changed articles are embedded and written** | The APIs return mostly the same articles every day. Checking them takes a single request, while each embedding takes about 18 ms. In a test with 131 real articles, the first run took 5.7 s and the second 0.6 s | Overwriting everything: simpler, but it repeats the expensive work |
| **Data is compared directly** | The APIs provide no version number. The texts are short, so storing a hash of the content would add a field without a benefit | A version or a content hash |
| **If two sources publish the same url, the first one keeps it** | Otherwise they would overwrite each other in every run, which happened with real data | The last one wins |
| **HNSW index with cosine similarity, Lucene engine** | HNSW finds close vectors without comparing all of them, and cosine compares meaning regardless of the length of the vector. Lucene is enough for this volume | Faiss, better suited to millions of vectors |
| **The name of the model is stored in the index** | bge-small and other models have the same 384 dimensions, so OpenSearch would accept a mix of vectors that cannot be compared. The ingestion stops with a clear message instead and deletes nothing | Trusting the configuration |
| **OpenSearch is checked before calling the API** | If the articles cannot be stored, no API request is wasted. The service itself keeps running and tries again in the next run | Refusing to start without OpenSearch |
| **Bulk indexing; a rejected document does not affect the rest** | One request for all the articles. The ones that OpenSearch rejects are reported with their reason | One request per article |
| **Runs never overlap** | A manual run could coincide with a scheduled one | Accepting duplicated work and errors when the index is created |

## Search

| Decision | Why | Alternatives |
|---|---|---|
| **Semantic search only (k-NN)** | It is what the assignment asks for, and adding BM25 did not improve it. See the comparison below | Hybrid search: BM25 and k-NN combined with RRF |
| **Minimum score of 0.81, configurable** | k-NN always returns the closest articles, even for a query without meaning. The score is `(1 + cosine) / 2` and this model gives high values to almost everything, so 0.80 does not mean 80% similar. See the measurements below | No minimum; BM25 as a filter; a cross-encoder that scores the results again |
| **Some valid queries are lost on purpose** | An empty answer is better than unrelated news presented as relevant | A lower minimum |
| **5 results per page, 20 at most, and up to 50 per query** | The assignment only asks for the Top-K. With the minimum score, 9 out of 10 valid queries had 10 results or fewer | Larger pages |
| **Pagination with `page`, `size` and `total`** | The minimum score is applied in OpenSearch, so the total is the real number of results, up to 50 | Adding it later, which would change the response |
| **Every field is returned except the vector** | The 384 numbers are of no use to the person who searches | Only title, score and sentiment |
| **Nothing found is a `200` with an empty list** | The search worked. The same applies before the first ingestion, with a warning in the log | `404` |
| **`400` explains the mistake; `503` hides the cause** | A query without letters or numbers is also a `400`. The user can correct the request, but can do nothing about an OpenSearch that is down. The cause is in the log | The same error for everything |
| **The model of the index is checked in every search** | The index can be replaced while the service is running, and vectors of another model would give wrong results without any error. It takes one small request | Checking only at startup |
| **5 s limit for OpenSearch, against 30 s in the ingestion** | Somebody is waiting for the search, while the ingestion runs in the background and sends larger requests | The default of 30 s for both |
| **A minimum score outside 0-1 stops the startup** | Writing `81` instead of `0.81` would leave every search empty without any error | Accepting any number |
| **No instruction before the query** | The authors of bge suggest starting the queries with a fixed sentence, but consider it optional in version 1.5. With a cutoff chosen on 24 queries and checked on 27 others, both options lost 1 of 12 valid queries, and the sentence let through 2 of 15 wrong ones instead of 0 | Adding the sentence |

### How the minimum score was chosen

97 queries were tried on 129 real articles from December 2026:

| Queries | With results |
|---|---|
| With related news | 37 of 42 |
| Meaningful, without related news ("chocolate cake recipe") | 0 of 35 |
| Without meaning ("asdfgh qwerty") | 0 of 20 |

- The five lost queries were "video games", "war in eastern Europe", "supreme court judges",
  "presidential candidate popularity" and "immigration arrest at airport".
- The value was adjusted with these same queries, so the table is optimistic. An almost equal cutoff
  (0.808), chosen only with the first 24, was right in 30 of the 32 new valid queries and let
  through 1 of the 41 new wrong ones.
- The margin is narrow: the best score of a wrong query was 0.809. With other sources or another
  model the value has to be measured again (`SEARCH_MIN_SCORE`).
- Single words are harder, because they say little about what is wanted. On the articles of another day,
  26 of 36 words with related news had results and none of 30 without them. "sports" and "health" were
  among the lost ones, with their best article at 0.807 and 0.802. Lowering the minimum to 0.80 was
  tried with these 66 words and the 97 queries: it recovered 4 valid ones, but let through 8 wrong ones,
  so it stays at 0.81. An LLM decided which words had related news by reading the titles.
- Other options on the same articles: MiniLM separated the queries about as well (39 of 42 valid,
  1 of 55 wrong), so changing the model was not worth it. On the first 51 queries, BM25 as a filter
  lost 5 of 22 valid ones and let through 3 of 29 wrong ones, and the cross-encoder
  `ms-marco-MiniLM-L-6-v2` separated them worse.

### Semantic or hybrid search

Both were compared on 129 real articles and 30 new queries, written before running any search. The
hybrid search was the same semantic one, with its minimum score, combined with BM25 through the RRF
of OpenSearch. BM25 had to match 75% of the words of the query: matching a single word answered 29 of
the 55 wrong queries used to choose the minimum score.

The rule was set beforehand: the hybrid search would only be chosen if it found at least 10 points
more of the relevant articles, without losing precision or answering more wrong queries.

| First 5 results | Semantic | Hybrid |
|---|---|---|
| Precision: returned articles that are relevant | **70.7%** | 65.7% |
| Recall: relevant articles found, out of those found by either search | **97.8%** | 95.6% |
| MRR: how high the first relevant article appears (1 is the best) | 0.906 | 0.906 |
| Queries without related news that returned something | **2 of 14** | 4 of 14 |

**The semantic search stays.** BM25 did not find any relevant article for a query that the semantic
search left empty, and it added results that only share a word, such as a rocket launch for "launch a
small business". The hybrid code was only used for this study and is not in the project.

- The first three rows are averages over the 16 queries with related news (precision, over the 15
  that returned something). Four of the 20 queries expected to have news had none among the articles
  of that day, so they were counted with the 10 wrong ones.
- The 70 results were labelled by an LLM (LLM-as-a-judge), mixed and without showing which search
  returned each one. Ten were debatable, but no combination of labels for them brought the hybrid
  search near the 10 points: the best one gave it 1.4.
- The labels were not checked by a person. It was not considered necessary, because the result was
  clear enough to choose: the hybrid search was far from the 10 points even with the most favourable
  labels for the debatable results.
- It is a small sample, and one configuration of the hybrid search. It supports not adding
  complexity here, not a general conclusion.
- It is also an independent check of the minimum score: 15 of 16 valid queries were answered (all but
  "politics in the United States"), and 2 of 14 wrong ones returned something ("star signs horoscope"
  and "mission statement examples"). It filters most of the noise, but not all of it.

## Sentiment

| Decision | Why | Alternatives |
|---|---|---|
| **It means whether the news is good, bad or neither** | "Famine to hit several areas" is written in a neutral tone, but it is not neutral news. This is more useful to somebody who searches news | The tone of the text, the other way to read the assignment |
| **`bge-small-en-v1.5` with 20 example headlines per sentiment** | A title gets the sentiment whose 3 closest examples are the most similar on average. It gave the best results, and it adds no other model, download or licence | Specialised models, `bart-large-mnli` and an LLM API, which needs a key and has a cost |
| **Only the title is classified** | It worked better than title and content (82% against 74% correct in the comparison below). The content is often cut or repeats the same text in every article | Title and content |
| **The examples are in `config/sentiment-examples.yaml`** | They can be corrected without changing the code. The service does not start if a sentiment has fewer than 3 | Examples in the code |
| **Every stored article has a sentiment** | The sentiment and the vector come from the same model, so if it fails there is no vector to store either. The article is tried again in the next run | Storing it without sentiment and completing it later |

### Comparison

The examples were written after seeing a first set of 106 articles, where this option was right in
89%. To measure it fairly, headlines of six other NewsAPI categories were used. They were chosen at
random and labelled before looking at any prediction. These are the results on 136 of them: 77
neutral, 38 negative and 21 positive.

| Option | Correct | Macro F1 | Negative news detected |
|---|---|---|---|
| Always neutral | 57% | 0.24 | 0% |
| bge with one sentence per sentiment | 60% | 0.56 | 53% |
| `twitter-roberta-base-sentiment` (126 MB) | 65% | 0.56 | 32% |
| `distilroberta-financial-news-sentiment` (83 MB) | 75% | 0.71 | 50% |
| **bge with 20 examples per sentiment** | **82%** | **0.78** | **79%** |

`bart-large-mnli` (1.6 GB) was only tried on the first set, where it was right in 62%.

- **About 8 out of 10 can be expected.** It was right in 78% of another 63 unseen headlines, which makes
  161 of 199 (81%). In 10 of the 199 it confused positive and negative.
- Positive news is its weak point: 6 out of 10 titles that it calls positive are so. It also fails with
  good news about bad things, such as "Utah declares measles outbreak over".
- Adding 10 more examples per sentiment was tried. It was right in 73% of those 63 headlines instead
  of 78%, so it was discarded.
- The labels were assigned by an LLM and were not checked by a person. Debatable headlines were left
  out: 23 of the first 129, 64 of 200 and 37 of 100. The real result will be somewhat lower with them.
- The specialised models measure the tone of the text, so the meaning chosen for the labels puts them
  at a disadvantage.

## Metrics

| Decision | Why | Alternatives |
|---|---|---|
| **One JSON file with the totals and the history of every run** | The totals are the five metrics of the assignment. The history shows what happened each day and is the base for a dashboard. The totals are calculated from the runs, so they cannot disagree | CSV, or only the last run |
| **A run is one ingestion of one source** | Each source has its own schedule, and this shows which one failed | One entry per day |
| **The sentiment only counts new and updated articles** | The APIs return mostly the same articles every day, and each one would be counted again. Therefore the three counts do not add up to `total_fetched`: the rest are in `unchanged` and `rejected` | Counting everything received |
| **`failed_requests` counts every failed request, including retries** | It is what the assignment asks for, and it shows that an API is unstable even if the ingestion finishes well | One failure per run |
| **The reasons of the failures are in the same file, not in an OpenSearch index** | If OpenSearch is down, that failure could not be stored in it. The file also avoids having the same data twice | An `ingestion-runs` index |
| **A problem with the file never stops the ingestion** | The articles matter more than their metrics. A run that cannot be written is kept in memory and saved with the next one, which happened on Windows when another program was reading the file | Failing the run |
| **A damaged file is kept with another name** | Nothing is lost, and the metrics continue in a new file | Overwriting it |
| **It is written to a temporary file that replaces the old one** | The file is never left half written, even if the service stops | Writing over it |
| **No limit for the history** | Two sources a day for 10 years are 2.5 MB, and adding a run still takes less than a second | Deleting old runs |

## Dashboard

| Decision | Why | Alternatives |
|---|---|---|
| **A page served by the ingestion service, with `GET /metrics`** | That service already owns the metrics file, so no other container is needed | Grafana, which needs a plugin to read the JSON; OpenSearch Dashboards, because the metrics are not in OpenSearch |
| **Totals, articles per day by sentiment and latest runs** | They answer how much was collected, how it changes each day and what failed. The other details stay in `metrics.json` | Showing every field |
| **HTML, CSS and JavaScript without libraries** | A few bars do not justify a dependency, and the page works without internet | Chart.js |
| **Each bar has its numbers next to it** | The exact values are visible without moving the mouse, and the page does not depend on telling colors apart | Tooltips |
| **It is updated when the page is reloaded** | The data changes once a day | Refreshing it automatically |
| **No news search in the page** | The assignment asks for a dashboard for the metrics, and the search belongs to the other service | A single page for both |

## Docker

| Decision | Why | Alternatives |
|---|---|---|
| **Both services also run in Docker** | The whole system starts with one command and without installing Java | Only OpenSearch in Docker |
| **They are compiled inside Docker, with one `Dockerfile`** | Both are built in the same way, and the result does not depend on the computer | Compiling before; one `Dockerfile` per service |
| **`config/` and `data/` are folders shared with the container** | A source is added without building again, and the metrics file can be opened directly | Copying the configuration into the image; a Docker volume for the metrics |
| **Spring Boot Actuator for the health check** | It is the standard way and only exposes `/actuator/health`. It does not check OpenSearch, because restarting a service would not repair it | A custom endpoint |
| **No run when the service starts** | Each restart would spend API requests. The system works with its daily schedule, and `POST /ingestions` is only a tool to try it | Running at every start |
| **1 GB for each service, 512 MB of them for Java** | By default Java only takes a quarter, and the embedding model does not fit: the service did not start with 900 MB. The rest is used by ONNX Runtime | No limit |
| **The services run without administrator permissions, and the configuration is read-only** | A problem in a service has less impact | The default user, `root` |
| **Only the ingestion service receives the API keys** | The search does not need them | Sharing `.env` with both |

## Out of scope and known limitations

- The assignment asks for Docker in a local setup, so there is no cloud deployment, replicas,
  alerts or backups. OpenSearch has no password and is only reachable from the local machine.
- A run missed while the service was off is not recovered automatically, but it can be launched by hand.
- `POST /ingestions` has no authentication.
- The embedding model only works well in English, both to search and to classify the sentiment.
- The sentiment is wrong in about 2 out of 10 articles.
- If the service is killed during a run, that run is missing in the metrics. A normal stop waits for it.
- A run whose metrics could not be written is lost if the service stops before the next one.
- Very general queries, above all single words such as "sports", may return nothing because of the minimum score.
- The same story published under two different urls is stored twice.
- Changing the embedding model requires a new index.
- Changing the sentiment examples does not classify again the articles already stored.
- "Generation" is not part of the assignment: the search returns articles, not a written answer.
