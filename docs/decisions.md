# Design decisions

These are the decisions that mattered most in this project, why I took them and what I left out.

## Why do both services share one embedding model?

An article and a query can only be compared if their vectors come from the same model. With two different
models the similarities would mean nothing, and no error would warn about it. That is why the model is in
`news-common`, a small library used by both services. Copying that code into each service would also mean
making every change twice.

The other option was a separate service only for the embeddings. It adds network calls and one more thing
that can fail, which is too much for an ingestion that runs once a day. A mistake in `news-common` affects
both services, but I think that is acceptable here.

The model is `bge-small-en-v1.5`. It runs locally, so it needs no account and has no cost. Compared with
MiniLM, the other small model I considered, it reads texts twice as long (512 tokens against 256) and is
better at retrieval in public benchmarks (nDCG@10 of 53.5 against 42.4).

## How is a news API added without changing the code?

Each API is a block in `config/sources.yaml` with its url, its schedule, where the articles are in the
response and which field is the title, the content, the url and the date. Spaceflight News is there to prove
that it works: its fields have different names from the ones of NewsAPI, and it needs no key.

- Some APIs take the key in a header and others in the url, so both are allowed. The key of NewsAPI goes in
  a header, because urls often end up in logs.
- Not every API writes the dates in the same way. Without `dateFormat`, all the articles of an API could be
  rejected only because of the format of its dates.

This covers the APIs that return JSON to a GET request.

## What happens when something fails?

Only the errors that may disappear by themselves are retried, up to 3 attempts: connection errors, timeouts,
5xx and 429. Repeating a 401 or a 404 makes no sense, because it will fail again. A source that fails or has
no key does not stop the others.

I also wanted to know afterwards why something is missing. Every run keeps its status and the reason, and an
article without title, url or valid date is not just dropped: it is written in the metrics file with what was
wrong. The logs show how far each run got.

## Why are only new or changed articles stored?

The APIs return mostly the same articles every day. The simple option was to overwrite all of them, but I
preferred to process only what is new, as in a wiki where only the edited pages are indexed again.

The id of an article is the hash of its url, so it cannot be stored twice, and one request is enough to
compare the articles received with the stored ones. In a test with 131 articles, the first run took 5.7 s
and the second one 0.6 s.

## Why semantic search and not hybrid?

My first idea was a hybrid search: vectors in an HNSW index and BM25, combined with RRF. The assignment only
asks for semantic search, so I decided to compare both and keep only the best one in the code.

They were compared with 30 queries on 129 real articles. Adding BM25 was only worth it if it found at least
10 points more of the relevant articles, a rule set before running the test.

| First 5 results | Semantic | Hybrid |
|---|---|---|
| Returned articles that are relevant | 70.7% | 65.7% |
| Relevant articles found, out of those found by either search | 97.8% | 95.6% |
| Position of the first relevant article (MRR, 1 is the best) | 0.906 | 0.906 |
| Queries without related news that returned something | 2 of 14 | 4 of 14 |

The hybrid search was not better in any of them. It added articles that only share a word with the query,
such as a rocket launch for "launch a small business".

An LLM labelled which results were relevant, without knowing which search returned each one. I did not
consider a second review by a person necessary, because the result was clear enough to choose. It is a small
sample, so it is a conclusion for this project and not a general one.

## Why can a search return nothing?

k-NN always returns the closest articles, even if they have nothing to do with the query. In the first tests
a query without meaning got a score of 0.796, which looks like a good result. For that reason, the articles
with less than 0.81 are left out.

| 97 queries on 129 real articles | With results |
|---|---|
| With related news | 37 of 42 |
| Meaningful, without related news ("chocolate cake recipe") | 0 of 35 |
| Without meaning ("asdfgh qwerty") | 0 of 20 |

I prefer to lose some valid results than to show unrelated news. The price is that very general searches,
above all single words such as "sports", may return nothing.

The value was adjusted with these same queries, so the table is optimistic. In the 30 queries of the previous
comparison, which were not used to choose it, 15 of the 16 with related news had results, and also 2 of the
14 without them. With other sources or another model it has to be measured again. It can be changed with
`SEARCH_MIN_SCORE`.

## How is the sentiment decided?

I understand the sentiment as whether the news is good, bad or neither, and not as the tone of the text.
"Famine to hit several areas" is written in a neutral tone, but it is bad news.

The title is compared with 20 example headlines of each sentiment, using the same embedding model, and it
gets the sentiment whose 3 closest examples are the most similar. The examples are in
`config/sentiment-examples.yaml`, so they can be corrected without changing the code.

| 136 headlines not seen when the examples were written | Correct |
|---|---|
| Always neutral | 57% |
| One sentence per sentiment instead of examples | 60% |
| `twitter-roberta-base-sentiment` | 65% |
| `distilroberta-financial-news-sentiment` | 75% |
| 20 examples per sentiment | 82% |

The specialised models are at a disadvantage here, because they measure the tone. They would also be one more
model to download.

About 8 out of 10 can be expected, and positive news is the weak point. The headlines were labelled by an LLM
and the debatable ones were left out, so the real result will be somewhat lower.

## What do the metrics count?

The file has the five totals of the assignment and the history of every run, to see what was collected each
day and what failed.

The sentiment only counts new and changed articles, with the same idea as the storage. Otherwise, an article
returned for several days would be counted every day. That is why the three counts do not add up to
`total_fetched`.

I discarded a second index in OpenSearch for the history. It would repeat the same data, and if OpenSearch
were down, that failure could not be saved.

## Scope and known limitations

The assignment asks for Docker in a local setup, so I kept to that. There is no cloud deployment, replicas or
backups, and OpenSearch has no password because it is only reachable from the same computer.

`POST /ingestions` is only for testing. The normal use is the daily schedule, so nothing is collected when the
system starts.

- A run missed while the service was off is not recovered.
- Each run reads one page of up to 100 articles per source.
- It only works well in English, both to search and to classify the sentiment.
- The same story published under two different urls is stored twice.
- Changing the embedding model requires a new index.
- Changing the sentiment examples does not classify again the articles already stored.
- If the service is killed during a run, that run is missing in the metrics.
- The search returns articles, not a written answer: the assignment does not ask for the generation part.
