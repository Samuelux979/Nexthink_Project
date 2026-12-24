package com.ragnews.common;

import java.io.IOException;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.mapping.TypeMapping;

/**
 * The index keeps the name of the model that created its vectors. Different models can have the same
 * dimension, so without this check they could be mixed and the results would be wrong without any error.
 */
public final class EmbeddingModelCheck {

    /** Field of the index metadata that holds the name of the model. */
    public static final String MODEL_KEY = "embedding_model";

    private EmbeddingModelCheck() {
    }

    /** The index must exist. */
    public static void requireCurrentModel(OpenSearchClient client, String indexName) throws IOException {
        TypeMapping mapping = client.indices().getMapping(request -> request.index(indexName))
                .result().values().iterator().next().mappings();
        JsonData model = mapping.meta().get(MODEL_KEY);
        String modelName = model == null ? "unknown" : model.to(String.class);
        if (!NewsEmbedder.MODEL_NAME.equals(modelName)) {
            throw new IncompatibleIndexException("Index " + indexName + " was created with the embedding model "
                    + modelName + " but the current one is " + NewsEmbedder.MODEL_NAME
                    + ". Use a new index or delete this one");
        }
    }
}
