package com.ragnews.ingestion.embedding;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.IndexedArticle;
import org.springframework.stereotype.Component;

@Component
public class ArticleEmbedder {

    private final NewsEmbedder newsEmbedder;

    public ArticleEmbedder(NewsEmbedder newsEmbedder) {
        this.newsEmbedder = newsEmbedder;
    }

    public IndexedArticle embed(Article article) {
        String text = article.title() + "\n" + article.content();
        return new IndexedArticle(article, newsEmbedder.embed(text));
    }
}
