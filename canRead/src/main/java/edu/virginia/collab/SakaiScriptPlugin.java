package edu.virginia.collab;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.security.AccessController;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.util.Map;
import java.util.function.BiFunction;
import org.apache.commons.httpclient.Cookie;
import org.apache.commons.httpclient.HttpClient;
import org.apache.commons.httpclient.HttpState;
import org.apache.commons.httpclient.HttpStatus;
import org.apache.commons.httpclient.methods.GetMethod;
import org.apache.lucene.index.LeafReaderContext;
import org.elasticsearch.SpecialPermission;
import org.elasticsearch.common.Nullable;
import org.elasticsearch.common.settings.Settings;
import org.elasticsearch.plugins.Plugin;
import org.elasticsearch.plugins.ScriptPlugin;
import org.elasticsearch.script.CompiledScript;
import org.elasticsearch.script.ExecutableScript;
import org.elasticsearch.script.LeafSearchScript;
import org.elasticsearch.script.ScriptEngineService;
import org.elasticsearch.script.SearchScript;
import org.elasticsearch.search.lookup.FieldLookup;
import org.elasticsearch.search.lookup.LeafFieldsLookup;
import org.elasticsearch.search.lookup.LeafSearchLookup;
import org.elasticsearch.search.lookup.SearchLookup;

/** A script plugin that adds a {@link ScriptEngineService} implementing Sakai API interaction. */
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
    public BiFunction<Map<String, Object>, SearchLookup, SearchScript> compile(
        String scriptName, String scriptSource, Map<String, String> params) {

      if ("checkStatus".equals(scriptSource)) {
        return (p, l) ->
            new SearchScript() {

              final String queryName;
              final String queryField;
              final String sessionId;
              final String serverId;
              final String apiPath;
              final String apiPort;
              final String apiProtocol;

              {
                if (p.containsKey("queryName") == false) {
                  throw new IllegalArgumentException("Missing parameter [queryName]");
                }
                if (p.containsKey("queryField") == false) {
                  throw new IllegalArgumentException("Missing parameter [queryField]");
                }
                if (p.containsKey("sessionId") == false) {
                  throw new IllegalArgumentException("Missing parameter [sessionId]");
                }
                if (p.containsKey("serverId") == false) {
                  throw new IllegalArgumentException("Missing parameter [serverId]");
                }
                if (p.containsKey("api") == false) {
                  throw new IllegalArgumentException("Missing parameter [api]");
                }
                if (p.containsKey("port") == false) {
                  throw new IllegalArgumentException("Missing parameter [port]");
                }
                if (p.containsKey("protocol") == false) {
                  throw new IllegalArgumentException("Missing parameter [protocol]");
                }
                queryName = p.get("queryName").toString();
                queryField = p.get("queryField").toString();
                sessionId = p.get("sessionId").toString();
                serverId = p.get("serverId").toString();
                String apiPathT = p.get("api").toString();
                apiPathT = apiPathT.startsWith("/") ? apiPathT : "/" + apiPathT;
                apiPath =
                    apiPathT.endsWith("/")
                        ? apiPathT.substring(0, apiPathT.length() - 1)
                        : apiPathT;
                apiPort = p.get("port").toString();
                apiProtocol = p.get("protocol").toString();
              }

              @Override
              public LeafSearchScript getLeafSearchScript(LeafReaderContext context)
                  throws IOException {

                return new LeafSearchScript() {
                  final LeafSearchLookup leafLookup = l.getLeafSearchLookup(context);

                  HttpClient client = new HttpClient();
                  SecurityManager sm = System.getSecurityManager();

                  private boolean checkAPI(String reference) {
                    HttpState httpState = client.getState();
                    Cookie jsessionId = new Cookie();
                    jsessionId.setDomain(serverId);
                    jsessionId.setPath("/");
                    jsessionId.setName("JSESSIONID");
                    jsessionId.setValue(sessionId + "." + serverId);
                    httpState.addCookie(jsessionId);
                    client.setState(httpState);
                    String encodedReference = "";
                    try {
                      encodedReference = URLEncoder.encode(reference, "UTF-8");
                    } catch (UnsupportedEncodingException e) {
                      System.err.println("UTF-8 encoding not supported: " + e.getMessage());
                    }

                    String targetUrl =
                        apiProtocol
                            + "://"
                            + serverId
                            + ":"
                            + apiPort
                            + apiPath
                            + "?"
                            + queryName
                            + "="
                            + encodedReference;

                    GetMethod method = new GetMethod(targetUrl);

                    try {
                      if (sm != null) sm.checkPermission(new SpecialPermission());
                      int statusCode =
                          AccessController.doPrivileged(
                              (PrivilegedExceptionAction<Integer>)
                                  () -> {
                                    try {
                                      return client.executeMethod(method);

                                    } catch (IOException e) {
                                      System.err.println(
                                          "Fatal transport error: " + e.getMessage());
                                      return 0;
                                    }
                                  });
                      if (statusCode == HttpStatus.SC_OK) {
                        return true;
                      } else {
                        return false;
                      }
                    } catch (PrivilegedActionException e) {
                      System.err.println("Fatal security error: " + e.getMessage());
                      return false;
                    }
                  }

                  @Override
                  public Object run() {
                    return runAsBoolean();
                  }

                  @Override
                  public void setDocument(int docid) {
                    leafLookup.setDocument(docid);
                  }

                  public Boolean runAsBoolean() {
                    LeafFieldsLookup lfl = leafLookup.fields();
                    String docRef = (String) ((FieldLookup) lfl.get(queryField)).getValue();
                    return checkAPI(docRef);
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
    public SearchScript search(
        CompiledScript compiledScript, SearchLookup lookup, @Nullable Map<String, Object> params) {
      BiFunction<Map<String, Object>, SearchLookup, SearchScript> scriptFactory =
          (BiFunction<Map<String, Object>, SearchLookup, SearchScript>) compiledScript.compiled();
      return scriptFactory.apply(params, lookup);
    }

    @Override
    public ExecutableScript executable(
        CompiledScript compiledScript, @Nullable Map<String, Object> params) {
      throw new UnsupportedOperationException();
    }

    @Override
    public boolean isInlineScriptEnabled() {
      return true;
    }

    @Override
    public void close() {}
  }
  // end::Sakai_engine
}
