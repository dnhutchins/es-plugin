package edu.virginia.collab;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.function.BiFunction;
import org.apache.lucene.index.LeafReaderContext;
import org.elasticsearch.search.lookup.LeafSearchLookup;
import org.elasticsearch.search.lookup.LeafFieldsLookup;
import org.elasticsearch.search.lookup.FieldLookup;
import org.apache.lucene.index.PostingsEnum;
import org.apache.lucene.index.Fields;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.index.Term;
import org.apache.lucene.util.BytesRef;
import org.elasticsearch.common.Nullable;
import org.elasticsearch.common.settings.Settings;
import org.elasticsearch.plugins.Plugin;
import org.elasticsearch.plugins.ScriptPlugin;
import org.elasticsearch.script.CompiledScript;
import org.elasticsearch.script.ExecutableScript;
import org.elasticsearch.script.LeafSearchScript;
import org.elasticsearch.script.ScriptEngineService;
import org.elasticsearch.script.SearchScript;
import org.elasticsearch.search.lookup.SearchLookup;

/**
 * A script plugin that adds a {@link ScriptEngineService} implementing Sakai API interaction.
 */
public class SakaiScriptPlugin extends Plugin implements ScriptPlugin {

    @Override
    public ScriptEngineService getScriptEngineService(Settings settings) {
        return new MySakaiScriptEngine();
    }

    private static class MySakaiScriptEngine implements ScriptEngineService {
        @Override
        public String getType() {
            return "sakai_scripts";
        }

        @Override
        public BiFunction<Map<String, Object>, SearchLookup, SearchScript> compile(String scriptName,
                String scriptSource, Map<String, String> params) {
            if ("canRead".equals(scriptSource)) {
                return (p,l) -> new SearchScript() {
                    final String userId;
                    final String endpoint;
                    int documentInt = 99999;
                    {
                        if (p.containsKey("userId") == false) {
                            throw new IllegalArgumentException("Missing parameter [userId]");
                        }
                        if (p.containsKey("endpoint") == false) {
                            throw new IllegalArgumentException("Missing parameter [endpoint]");
                        }
                        userId = p.get("userId").toString();
                        endpoint = p.get("endpoint").toString();
                    }

                    @Override
                    public LeafSearchScript getLeafSearchScript(LeafReaderContext context)
                            throws IOException {
                        

                        return new LeafSearchScript() {
                            final LeafSearchLookup leafLookup = l.getLeafSearchLookup(context);

                            @Override
                            public Object run() {
                                return runAsBoolean();
                            }

                            @Override
                            public void setDocument(int docid) {
                                leafLookup.setDocument(docid);
                                documentInt = docid;
                            }

                            public Boolean runAsBoolean() {
                                LeafFieldsLookup lfl = leafLookup.fields();
                                FieldLookup docRefRaw = (FieldLookup) lfl.get("reference");
                                String docRef = (String) docRefRaw.getValue();
                                 System.out.println(docRef.contains(endpoint)
                                        + " <> " + docRef);
                                return docRef.contains(endpoint);
                            }

                            public String runAsString() {
                                return "User: " + userId + ", Reference: " + endpoint;
                            }

                            @Override
                            public double runAsDouble() {
                                return 0d;
                            }
                        };
                    }

                    @Override
                    public boolean needsScores() {
                        return false;
                    }
                };
            }
            throw new IllegalArgumentException("Unknown script name " + scriptSource);
        }

        @Override
        @SuppressWarnings("unchecked")
        public SearchScript search(CompiledScript compiledScript, SearchLookup lookup,
                @Nullable Map<String, Object> params) {
            BiFunction<Map<String, Object>, SearchLookup, SearchScript> scriptFactory =
                    (BiFunction<Map<String, Object>, SearchLookup, SearchScript>) compiledScript.compiled();
            return scriptFactory.apply(params, lookup);
        }

        @Override
        public ExecutableScript executable(CompiledScript compiledScript,
                @Nullable Map<String, Object> params) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isInlineScriptEnabled() {
            return true;
        }

        @Override
        public void close() {
        }
    }
    // end::Sakai_engine
}
