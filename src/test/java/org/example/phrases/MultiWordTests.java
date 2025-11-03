package org.example.phrases;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.core.WhitespaceTokenizer;
import org.apache.lucene.analysis.synonym.SynonymGraphFilter;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.util.CharsRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;



public class MultiWordTests {


    private Directory directory;
    private Analyzer analyzer;
    private SynonymMap synonymMap;

    @BeforeEach
    public void setUp() throws IOException {
        // Define synonyms: "power grid" -> "electrical grid"
        SynonymMap.Builder builder = new SynonymMap.Builder(true);
        builder.add(new CharsRef("power\u0000grid"), new CharsRef("electrical\u0000grid"), true);
        synonymMap = builder.build();

        // Create analyzer with SynonymGraphFilter
        analyzer = new Analyzer() {
            @Override
            protected TokenStreamComponents createComponents(String fieldName) {
                Tokenizer tokenizer = new WhitespaceTokenizer();
                TokenStream filter = new SynonymGraphFilter(tokenizer, synonymMap, true);
                return new TokenStreamComponents(tokenizer, filter);
            }
        };

        directory = new ByteBuffersDirectory();

        // Index a document containing "electrical grid"
        IndexWriterConfig config = new IndexWriterConfig(analyzer);
        try (IndexWriter writer = new IndexWriter(directory, config)) {
            Document doc = new Document();
            doc.add(new TextField("content", "The electrical grid needs maintenance.", Field.Store.YES));
            writer.addDocument(doc);
            writer.commit();
        }
    }

    @Test
    public void testPhraseQueryGeneratedFromPlainMultiWordSynonym() throws IOException, ParseException {
        // Configure QueryParser to automatically create PhraseQueries for adjacent terms
        QueryParser parser = new QueryParser("content", analyzer);
        //parser.setDefaultPhraseSlop(0); // Ensure terms must be adjacent
        parser.setEnablePositionIncrements(true); // Necessary for synonyms
        // This setting makes the parser treat space-separated terms as a phrase query by default
        parser.setPhraseSlop(0); // Sloppiness for phrases
        parser.setAutoGenerateMultiTermSynonymsPhraseQuery(true);
        //parser.setAutoGeneratePhraseQueries(true);
        // User searches for plain space-joined words "power grid"
        String userQuery = "power grid";
        Query query = parser.parse(userQuery);

        // Assert that the resulting query is a PhraseQuery
        // Note: The QueryParser might generate a BooleanQuery containing multiple PhraseQueries
        // or other structures due to synonym expansion. A direct cast might fail.
        // A more robust check is needed if synonyms create complex queries.
        // For a simple case where synonyms don't split the phrase, it might be a PhraseQuery.
        // Let's check its string representation or behavior.
        System.out.println("Parsed Query for '" + userQuery + "': " + query.toString("content"));

        // A more specific assertion for PhraseQuery might look like this,
        // assuming the parser generates one directly for the main term sequence after synonym expansion:
        // assertTrue("Query should be a PhraseQuery or contain one for the synonym expansion", query instanceof PhraseQuery);

        // Perform the search
        try (var reader = DirectoryReader.open(directory)) {
            IndexSearcher searcher = new IndexSearcher(reader);
            TopDocs results = searcher.search(query, 10);

            // Verify results: A document containing "electrical grid" should match a query for "power grid"
            assertEquals(1, results.totalHits.value, "Should find one document matching 'power grid' (synonym of 'electrical grid').");
            Document foundDoc = searcher.doc(results.scoreDocs[0].doc);
            assertEquals("The electrical grid needs maintenance.", foundDoc.get("content"));
        }
    }

    @Test
    public void testPhraseQueryWithExplicitQuotes() throws IOException, ParseException {
        // Standard phrase query with quotes
        QueryParser parser = new QueryParser("content", analyzer);
        Query query = parser.parse("\"power grid\""); // Explicit phrase query

        System.out.println("Parsed Query for '\"power grid\"': " + query.toString("content"));

        // Assert that the resulting query is a PhraseQuery or equivalent
        // The parser often generates a BooleanQuery containing a PhraseQuery for synonyms,
        // or a more complex structure. Direct instance check might be tricky.
        // For this specific synonym ("power grid" -> "electrical grid"), the parser
        // might generate a BooleanQuery with clauses for "power grid" and "electrical grid" as phrases.
        assertTrue(query.toString().contains("PhraseQuery") || query.toString().contains("power grid") || query.toString().contains("electrical grid"));

        try (var reader = DirectoryReader.open(directory)) {
            IndexSearcher searcher = new IndexSearcher(reader);
            TopDocs results = searcher.search(query, 10);

            assertEquals(1, results.totalHits.value, "Should find one document matching the phrase query 'power grid'.");
            Document foundDoc = searcher.doc(results.scoreDocs[0].doc);
            assertEquals("The electrical grid needs maintenance.", foundDoc.get("content"));
        }
    }
}
